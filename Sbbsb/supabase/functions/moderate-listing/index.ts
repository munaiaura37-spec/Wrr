// ============================================================================
// SELLORA EDGE FUNCTION: moderate-listing
// POST /functions/v1/moderate-listing
// Body: { listing_id, seller_id, title, description, price, category }
// ============================================================================

import { serve } from "https://deno.land/std@0.168.0/http/server.ts"
import { createClient } from "https://esm.sh/@supabase/supabase-js@2"

const corsHeaders = {
  "Access-Control-Allow-Origin": "*",
  "Access-Control-Allow-Headers": "authorization, x-client-info, apikey, content-type",
}

function normalise(text: string): string {
  return text.toLowerCase()
    .replace(/[\u200b\u200c\u200d\u00ad\u2060\ufeff]/g, "")
    .replace(/[\u{1F300}-\u{1FFFF}]/gu, " ")
    .replace(/[@＠]/g, "a").replace(/[3€]/g, "e").replace(/[1!|]/g, "i")
    .replace(/[0]/g, "o").replace(/[5$]/g, "s").replace(/[4]/g, "a")
    .replace(/([a-z])[^a-z0-9]+(?=[a-z])/g, "$1")
    .replace(/\s+/g, " ").trim()
}

const LISTING_RULES = [
  { key: "contact_in_listing",    category: "off_platform", pattern: /[a-z0-9._%+\-]+@[a-z0-9.\-]+\.[a-z]{2,}|(\+?[\d][\d\s.\-]{8,})/i,   severity: 75 },
  { key: "external_url",          category: "off_platform", pattern: /https?:\/\/(?!sellora\.app)[^\s]{5,}/i,                                 severity: 70 },
  { key: "off_platform_mention",  category: "off_platform", pattern: /whatsapp|telegram|instagram|facebook|discord|snapchat/i,                severity: 65 },
  { key: "pay_outside",           category: "scam",         pattern: /pay\s*(outside|off|away\s*from)\s*(app|platform|sellora)/i,             severity: 80 },
  { key: "advance_payment",       category: "scam",         pattern: /advance\s*pay|send\s*deposit|upfront\s*payment/i,                       severity: 75 },
  { key: "crypto_payment",        category: "scam",         pattern: /pay\s*(with\s*)?(bitcoin|btc|eth|crypto)/i,                             severity: 80 },
  { key: "gift_card",             category: "scam",         pattern: /gift\s*card|itunes\s*card|amazon\s*card/i,                             severity: 85 },
  { key: "investment_scam",       category: "fraud",        pattern: /guaranteed\s*profit|investment\s*opportunit|double\s*your\s*money/i,    severity: 85 },
  { key: "counterfeit_signal",    category: "illegal_content", pattern: /replica|counterfeit|fake\s*(brand|product|item)/i,                   severity: 70 },
  { key: "prohibited_drugs",      category: "illegal_content", pattern: /cannabis|cocaine|heroin|meth|mdma|xanax\s*without/i,                 severity: 95 },
  { key: "weapons",               category: "illegal_content", pattern: /illegal\s*weapon|unregistered\s*gun|ghost\s*gun/i,                   severity: 95 },
  { key: "spam_keywords",         category: "spam",         pattern: /\b(click\s*here|limited\s*time\s*offer|act\s*now|don.t\s*miss)\b/i,    severity: 35 },
  { key: "excessive_caps",        category: "spam",         pattern: /[A-Z]{20,}/,                                                            severity: 25 },
]

serve(async (req) => {
  if (req.method === "OPTIONS") return new Response("ok", { headers: corsHeaders })

  try {
    const supabase = createClient(Deno.env.get("SUPABASE_URL")!, Deno.env.get("SUPABASE_SERVICE_ROLE_KEY")!)
    const body = await req.json()
    const { listing_id, seller_id, title = "", description = "", price } = body

    if (!listing_id || !seller_id) return err(400, "listing_id and seller_id required")

    const combined = `${title} ${description}`
    const normalised = normalise(combined)
    const violations: { rule: string; category: string; severity: number }[] = []

    for (const rule of LISTING_RULES) {
      if (rule.pattern.test(combined) || rule.pattern.test(normalised)) {
        violations.push({ rule: rule.key, category: rule.category, severity: rule.severity })
      }
    }

    // Price anomaly check
    if (price !== undefined && (price < 0 || price > 999999)) {
      violations.push({ rule: "price_anomaly", category: "fraud", severity: 40 })
    }

    const overallScore = violations.length === 0 ? 0
      : Math.min(100, violations.reduce((m, v) => Math.max(m, v.severity), 0) + violations.length * 3)

    let decision = "allowed"
    if (overallScore >= 80) decision = "removed"
    else if (overallScore >= 50) decision = "flagged"

    // Log
    await supabase.from("moderation_logs").insert({
      content_type: "listing",
      content_id: listing_id,
      user_id: seller_id,
      raw_content: combined.slice(0, 2000),
      overall_score: overallScore,
      decision,
      violations,
      rules_matched: violations.map(v => v.rule),
    })

    if (decision !== "allowed") {
      // Hide listing if severe
      if (decision === "removed") {
        await supabase.from("products")
          .update({ status: "hidden" })
          .eq("id", listing_id)
      }

      for (const v of violations) {
        await supabase.from("violation_history").insert({
          user_id: seller_id,
          violation_category: v.category,
          severity: v.severity,
          content_type: "listing",
          content_id: listing_id,
          action_taken: decision,
          is_severe: v.severity >= 61,
        })
      }
    }

    return ok({ listing_id, decision, overall_score: overallScore, violations_count: violations.length })
  } catch (e) {
    return err(500, String(e))
  }
})

function ok(d: unknown) { return new Response(JSON.stringify(d), { status: 200, headers: { ...corsHeaders, "Content-Type": "application/json" } }) }
function err(s: number, m: string) { return new Response(JSON.stringify({ error: m }), { status: s, headers: { ...corsHeaders, "Content-Type": "application/json" } }) }
