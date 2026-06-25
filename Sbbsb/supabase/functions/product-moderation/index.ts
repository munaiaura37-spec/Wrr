import { serve } from "https://deno.land/std@0.168.0/http/server.ts";
import { createClient } from "https://esm.sh/@supabase/supabase-js@2";

// =============================================================================
// PRODUCT MODERATION EDGE FUNCTION
// Full pipeline: rule scan → AI scan → decision → notify seller.
// Target processing time: 30-60 seconds.
// =============================================================================

const corsHeaders = {
  "Access-Control-Allow-Origin": "*",
  "Access-Control-Allow-Headers": "authorization, x-client-info, apikey, content-type",
};

const PROHIBITED_KEYWORDS = [
  "gun","weapon","firearm","pistol","rifle","ammunition","ammo",
  "cocaine","heroin","meth","methamphetamine","marijuana","fentanyl",
  "counterfeit","fake passport","stolen","human trafficking",
  "malware","hack tool","stolen card","cvv dump"
];

const SCAM_KEYWORDS = [
  "pay outside","pay via whatsapp","pay via telegram","western union",
  "moneygram","gift card payment","bitcoin only","advance fee",
  "pay upfront","guaranteed 100%","double your money"
];

const OFF_PLATFORM = [
  "whatsapp","telegram","instagram dm","@gmail","@yahoo","call me on",
  "text me on","my number is","contact me directly"
];

serve(async (req) => {
  if (req.method === "OPTIONS") return new Response("ok", { headers: corsHeaders });

  const startMs = Date.now();

  try {
    const supabase = createClient(
      Deno.env.get("SUPABASE_URL")!,
      Deno.env.get("SUPABASE_SERVICE_ROLE_KEY")!
    );

    const { listing_id, seller_id, title, description, category, price } = await req.json();

    if (!listing_id || !seller_id || !title) {
      return new Response(JSON.stringify({ error: "listing_id, seller_id, title required" }), {
        status: 400, headers: { ...corsHeaders, "Content-Type": "application/json" }
      });
    }

    // Get seller trust level
    const { data: sellerLevel } = await supabase
      .from("seller_trust_levels")
      .select("*")
      .eq("seller_id", seller_id)
      .single();

    const trustLevel = sellerLevel?.trust_level ?? 1;
    const violationCount = sellerLevel?.violation_count ?? 0;

    // ── Step 1: Rule-based scan ────────────────────────────────────────────────
    const combined = `${title} ${description ?? ""}`.toLowerCase();
    const violations: string[] = [];
    let ruleScore = 0;

    PROHIBITED_KEYWORDS.forEach(kw => {
      if (combined.includes(kw)) { violations.push(`PROHIBITED:${kw}`); ruleScore += 50; }
    });
    SCAM_KEYWORDS.forEach(kw => {
      if (combined.includes(kw)) { violations.push(`SCAM:${kw}`); ruleScore += 40; }
    });
    OFF_PLATFORM.forEach(kw => {
      if (combined.includes(kw)) { violations.push(`OFF_PLATFORM:${kw}`); ruleScore += 30; }
    });

    // Phone number detection
    if (/(\+?[1-9]\d{8,14})/.test(combined)) {
      violations.push("PHONE_DETECTED"); ruleScore += 25;
    }
    // Email detection
    if (/[a-zA-Z0-9._%+\-]+@[a-zA-Z0-9.\-]+\.[a-zA-Z]{2,}/.test(combined)) {
      violations.push("EMAIL_DETECTED"); ruleScore += 25;
    }
    // External URL
    if (/https?:\/\/(?!sellora\.app)/.test(combined)) {
      violations.push("EXTERNAL_URL"); ruleScore += 30;
    }

    // Obfuscation (spaced characters)
    if (/[a-z](\s|\.|\-|_)[a-z](\s|\.|\-|_)[a-z](\s|\.|\-|_)[a-z]/.test(combined)) {
      violations.push("OBFUSCATION_DETECTED"); ruleScore += 20;
    }

    // Seller history penalty
    ruleScore += Math.min(30, violationCount * 10);
    if (trustLevel === 1) ruleScore += 5;
    ruleScore = Math.min(100, ruleScore);

    // ── Step 2: AI moderation (Groq) ─────────────────────────────────────────
    let aiScore = 0;
    let aiReason = null;
    let aiAction = "approve";

    try {
      const groqResponse = await callGroq(title, description ?? "", category ?? "", trustLevel, violationCount);
      aiScore = groqResponse.risk_score ?? 0;
      aiReason = groqResponse.moderation_reason;
      aiAction = groqResponse.recommended_action ?? "approve";
    } catch (_) {
      // AI unavailable — fall back to rule score only
    }

    // ── Step 3: Final score ───────────────────────────────────────────────────
    const finalScore = Math.round(ruleScore * 0.6 + aiScore * 0.4);

    // ── Step 4: Decision ──────────────────────────────────────────────────────
    let decision: string;
    let rejectionReason: string | null = null;

    if (violations.some(v => v.startsWith("PROHIBITED:"))) {
      decision = "rejected";
      rejectionReason = "This listing contains prohibited items that cannot be sold on Sellora.";
    } else if (aiAction === "reject" && finalScore >= 50) {
      decision = "rejected";
      rejectionReason = aiReason ?? "AI moderation flagged this listing for policy violations.";
    } else if (finalScore >= 75) {
      decision = "rejected";
      rejectionReason = "This listing shows patterns of policy violations.";
    } else if (finalScore >= 50) {
      decision = "held_for_review";
    } else if (finalScore >= 25 && trustLevel <= 2) {
      decision = "reduced_visibility";
    } else {
      decision = "approved";
    }

    const processingMs = Date.now() - startMs;

    // ── Step 5: Save log ──────────────────────────────────────────────────────
    await supabase.from("listing_risk_logs").insert({
      listing_id,
      seller_id,
      title,
      description,
      category,
      price,
      keyword_violations: violations,
      obfuscation_detected: violations.includes("OBFUSCATION_DETECTED"),
      ai_risk_score: aiScore,
      ai_confidence: 0.8,
      ai_reason: aiReason,
      rule_risk_score: ruleScore,
      final_risk_score: finalScore,
      decision,
      rejection_reason: rejectionReason,
      processing_ms: processingMs
    });

    // Update product status in products table
    const productStatus = decision === "approved" ? "active"
      : decision === "reduced_visibility" ? "active"
      : decision === "held_for_review" ? "pending_review"
      : "rejected";

    await supabase.from("products").update({ status: productStatus }).eq("id", listing_id);

    // Enqueue for admin review if held
    if (decision === "held_for_review" || decision === "rejected") {
      await supabase.from("moderation_queue").insert({
        content_type: "listing",
        content_id: listing_id,
        submitter_id: seller_id,
        priority: finalScore >= 70 ? 1 : 5,
        status: decision === "rejected" ? "completed" : "pending",
        risk_score: finalScore,
        auto_decision: decision
      });
    }

    // Update seller trust level stats
    await supabase.from("seller_trust_levels").upsert({
      seller_id,
      total_listings: (sellerLevel?.total_listings ?? 0) + 1,
      approved_listings: (sellerLevel?.approved_listings ?? 0) + (decision === "approved" ? 1 : 0),
      rejected_listings: (sellerLevel?.rejected_listings ?? 0) + (decision === "rejected" ? 1 : 0),
      violation_count: decision === "rejected" ? (sellerLevel?.violation_count ?? 0) + 1 : (sellerLevel?.violation_count ?? 0),
      updated_at: new Date().toISOString()
    }, { onConflict: "seller_id" });

    const result = {
      listing_id,
      decision,
      risk_score: finalScore,
      rule_violations: violations,
      ai_score: aiScore,
      ai_reason: aiReason,
      rejection_reason: rejectionReason,
      processing_ms: processingMs,
      // Seller feedback
      feedback: buildFeedback(decision, violations, rejectionReason)
    };

    return new Response(JSON.stringify(result), {
      headers: { ...corsHeaders, "Content-Type": "application/json" }
    });

  } catch (error) {
    return new Response(JSON.stringify({ error: error.message }), {
      status: 500, headers: { ...corsHeaders, "Content-Type": "application/json" }
    });
  }
});

async function callGroq(
  title: string, description: string, category: string,
  trustLevel: number, violations: number
): Promise<any> {
  const groqApiKey = Deno.env.get("GROQ_API_KEY");
  if (!groqApiKey) return { risk_score: 0, recommended_action: "approve" };

  const prompt = `Analyze this marketplace listing for policy violations.
Title: ${title}
Description: ${description.slice(0, 500)}
Category: ${category}
Seller trust level: ${trustLevel}/4
Seller violations: ${violations}

Check for: scams, fraud, prohibited items, off-platform contact, misleading info.
Return JSON only: {"risk_score": 0-100, "confidence_score": 0.0-1.0, "moderation_reason": "brief reason", "recommended_action": "approve|reduce_visibility|hold|reject"}`;

  const response = await fetch("https://api.groq.com/openai/v1/chat/completions", {
    method: "POST",
    headers: {
      "Authorization": `Bearer ${groqApiKey}`,
      "Content-Type": "application/json"
    },
    body: JSON.stringify({
      model: "llama-3.1-8b-instant",
      messages: [
        { role: "system", content: "You are a marketplace content moderation AI. Return ONLY valid JSON." },
        { role: "user", content: prompt }
      ],
      max_tokens: 200,
      temperature: 0.1,
      response_format: { type: "json_object" }
    })
  });

  const data = await response.json();
  const content = data.choices?.[0]?.message?.content ?? "{}";
  return JSON.parse(content);
}

function buildFeedback(decision: string, violations: string[], rejectionReason: string | null) {
  const fixes: string[] = [];
  violations.forEach(v => {
    if (v.startsWith("OFF_PLATFORM")) fixes.push("Remove any contact information or external platform mentions.");
    if (v.startsWith("SCAM"))         fixes.push("Remove payment instructions from the listing description.");
    if (v.startsWith("PROHIBITED"))   fixes.push("This type of item cannot be listed on Sellora.");
    if (v.startsWith("PHONE"))        fixes.push("Remove phone numbers — buyers can contact you through Sellora chat.");
    if (v.startsWith("EMAIL"))        fixes.push("Remove email addresses — use Sellora's messaging system.");
    if (v.startsWith("OBFUSCATION"))  fixes.push("Remove obfuscated or hidden text from your listing.");
  });

  return {
    message: decision === "approved"
      ? "Your product is now live on the marketplace."
      : "Your product could not be published because it may violate marketplace policies.",
    rejection_reason: rejectionReason,
    suggested_fixes: [...new Set(fixes)],
    can_appeal: decision === "rejected" || decision === "held_for_review"
  };
}
