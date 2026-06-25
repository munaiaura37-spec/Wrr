// ============================================================================
// SELLORA EDGE FUNCTION: moderate-profile
// POST /functions/v1/moderate-profile
// Body: { user_id, bio, display_name, shop_name, shop_description, website }
// ============================================================================

import { serve } from "https://deno.land/std@0.168.0/http/server.ts"
import { createClient } from "https://esm.sh/@supabase/supabase-js@2"

const corsHeaders = {
  "Access-Control-Allow-Origin": "*",
  "Access-Control-Allow-Headers": "authorization, x-client-info, apikey, content-type",
}

const PROFILE_RULES = [
  { key: "email_in_bio",     category: "email",        pattern: /[a-z0-9._%+\-]+@[a-z0-9.\-]+\.[a-z]{2,}/i,                severity: 65 },
  { key: "phone_in_bio",     category: "phone",        pattern: /(\+?[1-9]\d{0,2}[\s.\-]?)?(\(?\d{2,4}\)?[\s.\-]?){2,}\d{4}/, severity: 65 },
  { key: "external_url",     category: "off_platform", pattern: /https?:\/\/(?!sellora\.app)[^\s]{5,}/i,                    severity: 60 },
  { key: "social_mention",   category: "off_platform", pattern: /whatsapp|telegram|instagram|facebook|discord|snapchat/i,   severity: 55 },
  { key: "scam_signals",     category: "scam",         pattern: /guaranteed\s*profit|investment\s*opportunit/i,             severity: 75 },
  { key: "hate_speech",      category: "harassment",   pattern: /hate\s*speech_placeholder/i,                              severity: 90 },
  { key: "prohibited_items", category: "illegal_content", pattern: /cannabis|drugs|weapons\s*dealer/i,                     severity: 90 },
]

serve(async (req) => {
  if (req.method === "OPTIONS") return new Response("ok", { headers: corsHeaders })
  try {
    const supabase = createClient(Deno.env.get("SUPABASE_URL")!, Deno.env.get("SUPABASE_SERVICE_ROLE_KEY")!)
    const body = await req.json()
    const { user_id, bio = "", display_name = "", shop_description = "" } = body
    if (!user_id) return err(400, "user_id required")

    const combined = `${display_name} ${bio} ${shop_description}`
    const violations: { rule: string; category: string; severity: number }[] = []

    for (const rule of PROFILE_RULES) {
      if (rule.pattern.test(combined)) {
        violations.push({ rule: rule.key, category: rule.category, severity: rule.severity })
      }
    }

    const overallScore = violations.length === 0 ? 0
      : Math.min(100, violations.reduce((m, v) => Math.max(m, v.severity), 0) + violations.length * 3)

    let decision = "allowed"
    if (overallScore >= 80) decision = "removed"
    else if (overallScore >= 50) decision = "flagged"

    await supabase.from("moderation_logs").insert({
      content_type: "profile", content_id: user_id, user_id,
      raw_content: combined.slice(0, 1000), overall_score: overallScore,
      decision, violations, rules_matched: violations.map(v => v.rule),
    })

    if (decision !== "allowed") {
      for (const v of violations) {
        await supabase.from("violation_history").insert({
          user_id, violation_category: v.category, severity: v.severity,
          content_type: "profile", content_id: user_id,
          action_taken: decision, is_severe: v.severity >= 61,
        })
      }
    }

    return ok({ user_id, decision, overall_score: overallScore, violations_count: violations.length })
  } catch (e) {
    return err(500, String(e))
  }
})

function ok(d: unknown) { return new Response(JSON.stringify(d), { status: 200, headers: { ...corsHeaders, "Content-Type": "application/json" } }) }
function err(s: number, m: string) { return new Response(JSON.stringify({ error: m }), { status: s, headers: { ...corsHeaders, "Content-Type": "application/json" } }) }
