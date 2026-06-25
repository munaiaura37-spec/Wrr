import { serve } from "https://deno.land/std@0.168.0/http/server.ts";

// =============================================================================
// GROQ MODERATION EDGE FUNCTION
// Proxy — keeps GROQ_API_KEY server-side, never exposed to client.
// Mobile app calls this instead of Groq directly.
// =============================================================================

const corsHeaders = {
  "Access-Control-Allow-Origin": "*",
  "Access-Control-Allow-Headers": "authorization, x-client-info, apikey, content-type",
};

serve(async (req) => {
  if (req.method === "OPTIONS") return new Response("ok", { headers: corsHeaders });

  try {
    const groqApiKey = Deno.env.get("GROQ_API_KEY");
    if (!groqApiKey) {
      return new Response(JSON.stringify({ error: "Groq not configured" }), {
        status: 503, headers: { ...corsHeaders, "Content-Type": "application/json" }
      });
    }

    const { title, description, category, seller_trust_level, seller_violations, tags, type } = await req.json();

    const systemPrompt = "You are a marketplace content moderation AI. Analyze content for policy violations. Return ONLY valid JSON.";

    let userPrompt: string;

    if (type === "review") {
      // Review moderation prompt
      const { content, rating, reviewer_trust_score, previous_violations } = await req.json();
      userPrompt = `Analyze this marketplace review:
Content: ${content}
Rating: ${rating}/5
Reviewer trust score: ${reviewer_trust_score}/100
Previous violations: ${previous_violations}

Check for: fake reviews, spam, harassment, threats, manipulation.
Return JSON: {"risk_score": 0-100, "confidence_score": 0.0-1.0, "moderation_reason": "brief reason", "recommended_action": "approve|reduce_visibility|hold|reject", "categories_flagged": []}`;
    } else {
      // Listing moderation prompt
      userPrompt = `Analyze this marketplace listing for policy violations:
Title: ${title}
Description: ${description?.slice(0, 600) ?? ""}
Category: ${category ?? "Unknown"}
Tags: ${(tags ?? []).join(", ")}
Seller trust level: ${seller_trust_level ?? 1}/4
Seller previous violations: ${seller_violations ?? 0}

Check for: scams, fraud, prohibited items, off-platform contact attempts, misleading listings, dangerous products, counterfeit goods.

Return JSON: {"risk_score": 0-100, "confidence_score": 0.0-1.0, "moderation_reason": "brief reason", "recommended_action": "approve|reduce_visibility|hold|reject", "categories_flagged": ["scam","fraud","prohibited","misleading"]}`;
    }

    const response = await fetch("https://api.groq.com/openai/v1/chat/completions", {
      method: "POST",
      headers: {
        "Authorization": `Bearer ${groqApiKey}`,
        "Content-Type": "application/json"
      },
      body: JSON.stringify({
        model: "llama-3.1-8b-instant",
        messages: [
          { role: "system", content: systemPrompt },
          { role: "user", content: userPrompt }
        ],
        max_tokens: 300,
        temperature: 0.1,
        response_format: { type: "json_object" }
      })
    });

    if (!response.ok) {
      const err = await response.text();
      return new Response(JSON.stringify({ error: "Groq API error", detail: err }), {
        status: 502, headers: { ...corsHeaders, "Content-Type": "application/json" }
      });
    }

    const groqData = await response.json();
    const content = groqData.choices?.[0]?.message?.content ?? "{}";

    // Parse and validate
    let result: any;
    try {
      result = JSON.parse(content);
    } catch (_) {
      result = { risk_score: 0, confidence_score: 0.5, moderation_reason: "Parse error", recommended_action: "approve" };
    }

    // Clamp risk_score
    result.risk_score = Math.max(0, Math.min(100, result.risk_score ?? 0));

    return new Response(JSON.stringify(result), {
      headers: { ...corsHeaders, "Content-Type": "application/json" }
    });

  } catch (error) {
    return new Response(JSON.stringify({ error: error.message }), {
      status: 500, headers: { ...corsHeaders, "Content-Type": "application/json" }
    });
  }
});
