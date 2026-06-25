// ============================================================================
// SELLORA EDGE FUNCTION: moderate-review
// POST /functions/v1/moderate-review
// Body: { review_id, reviewer_id, seller_id, content, rating }
// ============================================================================

import { serve } from "https://deno.land/std@0.168.0/http/server.ts"
import { createClient } from "https://esm.sh/@supabase/supabase-js@2"

const corsHeaders = {
  "Access-Control-Allow-Origin": "*",
  "Access-Control-Allow-Headers": "authorization, x-client-info, apikey, content-type",
}

const REVIEW_RULES = [
  { key: "threat",           category: "harassment",   pattern: /i\s*will\s*(kill|hurt|destroy|find)\s*you/i,               severity: 95 },
  { key: "bully",            category: "harassment",   pattern: /(you\s*are\s*(stupid|idiot|moron|trash|garbage|worthless))/i, severity: 70 },
  { key: "hate_speech",      category: "harassment",   pattern: /hate\s*speech_placeholder/i,                               severity: 90 },
  { key: "email_in_review",  category: "email",        pattern: /[a-z0-9._%+\-]+@[a-z0-9.\-]+\.[a-z]{2,}/i,               severity: 60 },
  { key: "phone_in_review",  category: "phone",        pattern: /(\+?[1-9]\d{0,2}[\s.\-]?)?(\(?\d{2,4}\)?[\s.\-]?){2,}\d{4}/, severity: 60 },
  { key: "fake_review_sig",  category: "fraud",        pattern: /(paid\s*(review|post)|sponsored|got\s*paid\s*to\s*(write|post))/i, severity: 80 },
  { key: "external_url",     category: "off_platform", pattern: /https?:\/\/(?!sellora\.app)[^\s]{5,}/i,                    severity: 65 },
  { key: "spam_review",      category: "spam",         pattern: /(.)\1{10,}/,                                               severity: 20 },
  { key: "rating_bomb",      category: "fraud",        pattern: /(worst\s*ever|do\s*not\s*buy|scammer|fraud|fake)/i,        severity: 55 },
]

serve(async (req) => {
  if (req.method === "OPTIONS") return new Response("ok", { headers: corsHeaders })
  try {
    const supabase = createClient(Deno.env.get("SUPABASE_URL")!, Deno.env.get("SUPABASE_SERVICE_ROLE_KEY")!)
    const { review_id, reviewer_id, seller_id, content = "", rating } = await req.json()
    if (!review_id || !reviewer_id) return err(400, "review_id and reviewer_id required")

    const violations: { rule: string; category: string; severity: number }[] = []
    for (const rule of REVIEW_RULES) {
      if (rule.pattern.test(content)) {
        violations.push({ rule: rule.key, category: rule.category, severity: rule.severity })
      }
    }

    // Rating anomaly: 1-star with no content is suspicious
    if (rating === 1 && content.trim().length < 10) {
      violations.push({ rule: "empty_low_rating", category: "spam", severity: 30 })
    }

    const overallScore = violations.length === 0 ? 0
      : Math.min(100, violations.reduce((m, v) => Math.max(m, v.severity), 0) + violations.length * 3)

    const decision = overallScore >= 70 ? "removed" : overallScore >= 40 ? "flagged" : "allowed"

    await supabase.from("moderation_logs").insert({
      content_type: "review", content_id: review_id, user_id: reviewer_id,
      raw_content: content.slice(0, 2000), overall_score: overallScore,
      decision, violations, rules_matched: violations.map(v => v.rule),
    })

    if (decision !== "allowed") {
      await supabase.from("reviews")
        .update({ status: decision === "removed" ? "moderated" : "active" })
        .eq("id", review_id)

      for (const v of violations) {
        await supabase.from("violation_history").insert({
          user_id: reviewer_id, violation_category: v.category, severity: v.severity,
          content_type: "review", content_id: review_id,
          action_taken: decision, is_severe: v.severity >= 61,
        })
      }
    }

    return ok({ review_id, decision, overall_score: overallScore, violations_count: violations.length })
  } catch (e) {
    return err(500, String(e))
  }
})

function ok(d: unknown) { return new Response(JSON.stringify(d), { status: 200, headers: { ...corsHeaders, "Content-Type": "application/json" } }) }
function err(s: number, m: string) { return new Response(JSON.stringify({ error: m }), { status: s, headers: { ...corsHeaders, "Content-Type": "application/json" } }) }
