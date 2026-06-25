import { serve } from "https://deno.land/std@0.168.0/http/server.ts";
import { createClient } from "https://esm.sh/@supabase/supabase-js@2";

// =============================================================================
// REVIEW MODERATION EDGE FUNCTION
// Scans reviews before publishing. Detects fake reviews, spam, harassment.
// Computes reviewer_score and review_authenticity_score.
// =============================================================================

const corsHeaders = {
  "Access-Control-Allow-Origin": "*",
  "Access-Control-Allow-Headers": "authorization, x-client-info, apikey, content-type",
};

const SPAM_PATTERNS = [
  /buy.*(here|now|cheap|discount)/i,
  /visit.*website|check.*my.*profile/i,
  /https?:\/\//i,
];

const HARASSMENT_PATTERNS = [
  /(kill|hurt|destroy|beat|attack).*(you|him|her|them)/i,
  /you.*(stupid|idiot|moron|garbage|worthless|trash|scammer)/i,
  /going.to.sue|will.report.you/i,
];

const FAKE_SIGNALS = [
  /perfect.*10\/10|best.*ever|absolutely.*amazing/i,
  /worst.*ever.*avoid|total.*scam.*fraud|do.*not.*buy/i,
  /paid.*for.*review|compensated.*review/i,
];

serve(async (req) => {
  if (req.method === "OPTIONS") return new Response("ok", { headers: corsHeaders });

  try {
    const supabase = createClient(
      Deno.env.get("SUPABASE_URL")!,
      Deno.env.get("SUPABASE_SERVICE_ROLE_KEY")!
    );

    const {
      review_id, reviewer_id, reviewed_entity_id, reviewed_entity_type,
      content, rating, has_verified_purchase
    } = await req.json();

    if (!review_id || !reviewer_id || !content) {
      return new Response(JSON.stringify({ error: "review_id, reviewer_id, content required" }), {
        status: 400, headers: { ...corsHeaders, "Content-Type": "application/json" }
      });
    }

    // Get reviewer trust score and history
    const { data: trustData } = await supabase
      .from("trust_scores")
      .select("trust_score,review_risk_score")
      .eq("user_id", reviewer_id)
      .single();

    const reviewerTrustScore = trustData?.trust_score ?? 50;

    // Get reviewer account age
    const { data: userData } = await supabase.auth.admin.getUserById(reviewer_id);
    const accountAgeDays = userData?.user?.created_at
      ? Math.floor((Date.now() - new Date(userData.user.created_at).getTime()) / 86_400_000)
      : 0;

    // Reviews in last 24h
    const { count: recentReviewCount } = await supabase
      .from("review_risk_logs")
      .select("id", { count: "exact" })
      .eq("reviewer_id", reviewer_id)
      .gte("created_at", new Date(Date.now() - 86_400_000).toISOString());

    // Previous violations
    const { count: violationCount } = await supabase
      .from("listing_risk_logs")
      .select("id", { count: "exact" })
      .eq("seller_id", reviewer_id)
      .eq("decision", "rejected");

    // ── Scan content ──────────────────────────────────────────────────────────
    let riskScore = 0;
    const violations: string[] = [];

    let spamDetected = false;
    SPAM_PATTERNS.forEach(p => {
      if (p.test(content)) { riskScore += 30; violations.push("SPAM"); spamDetected = true; }
    });

    let harassmentDetected = false;
    HARASSMENT_PATTERNS.forEach(p => {
      if (p.test(content)) { riskScore += 45; violations.push("HARASSMENT"); harassmentDetected = true; }
    });

    let fakeDetected = false;
    FAKE_SIGNALS.forEach(p => {
      if (p.test(content)) { riskScore += 25; violations.push("FAKE_REVIEW_SIGNAL"); fakeDetected = true; }
    });

    const wordCount = content.trim().split(/\s+/).length;
    if (wordCount < 3 && (rating === 1 || rating === 5)) {
      riskScore += 15; violations.push("GENERIC_REVIEW");
    }

    if (accountAgeDays < 7 && (rating === 1 || rating === 5)) {
      riskScore += 20; violations.push("NEW_ACCOUNT_EXTREME_REVIEW");
    }

    if (!has_verified_purchase) { riskScore += 10; violations.push("NO_VERIFIED_PURCHASE"); }
    if (reviewerTrustScore < 40) { riskScore += 15; violations.push("LOW_TRUST_REVIEWER"); }
    if ((recentReviewCount ?? 0) >= 5) { riskScore += 30; violations.push("REVIEW_SPAM_BURST"); }

    riskScore = Math.min(100, riskScore);

    // Authenticity and reviewer scores
    const authenticityScore = Math.max(0, 100
      - (fakeDetected ? 30 : 0)
      - (!has_verified_purchase ? 15 : 0)
      - (accountAgeDays < 7 ? 20 : 0)
      - (reviewerTrustScore < 50 ? 15 : 0)
      - ((recentReviewCount ?? 0) >= 5 ? 20 : 0)
    );

    const reviewerScore = Math.max(0, Math.min(100,
      reviewerTrustScore
      - (violationCount ?? 0) * 10
      + (has_verified_purchase ? 10 : 0)
      + Math.min(10, Math.floor(accountAgeDays / 30))
    ));

    // Decision
    let decision: string;
    if (harassmentDetected || riskScore >= 70) decision = "rejected";
    else if (riskScore >= 40 || spamDetected) decision = "held_for_review";
    else decision = "approved";

    // Save log
    await supabase.from("review_risk_logs").insert({
      review_id, reviewer_id, reviewed_entity_id,
      reviewed_entity_type: reviewed_entity_type ?? "product",
      rating, content,
      reviewer_score: reviewerScore,
      authenticity_score: authenticityScore,
      spam_detected: spamDetected,
      fake_review_detected: fakeDetected,
      abuse_detected: harassmentDetected,
      manipulation_detected: false,
      risk_score: riskScore,
      decision
    });

    // Update review status
    if (decision !== "approved") {
      await supabase.from("product_reviews").update({
        status: decision === "rejected" ? "removed" : "pending_review"
      }).eq("id", review_id);
    }

    return new Response(JSON.stringify({
      decision,
      risk_score: riskScore,
      reviewer_score: reviewerScore,
      authenticity_score: authenticityScore,
      violations,
      is_published: decision === "approved"
    }), {
      headers: { ...corsHeaders, "Content-Type": "application/json" }
    });

  } catch (error) {
    return new Response(JSON.stringify({ error: error.message }), {
      status: 500, headers: { ...corsHeaders, "Content-Type": "application/json" }
    });
  }
});
