// ============================================================================
// SELLORA EDGE FUNCTION: calculate-risk
// POST /functions/v1/calculate-risk
// Body: { user_id }
// Recomputes all risk scores from violation history and activity
// ============================================================================

import { serve } from "https://deno.land/std@0.168.0/http/server.ts"
import { createClient } from "https://esm.sh/@supabase/supabase-js@2"

const corsHeaders = {
  "Access-Control-Allow-Origin": "*",
  "Access-Control-Allow-Headers": "authorization, x-client-info, apikey, content-type",
}

serve(async (req) => {
  if (req.method === "OPTIONS") return new Response("ok", { headers: corsHeaders })
  try {
    const supabase = createClient(Deno.env.get("SUPABASE_URL")!, Deno.env.get("SUPABASE_SERVICE_ROLE_KEY")!)
    const { user_id } = await req.json()
    if (!user_id) return err(400, "user_id required")

    const [violationsRes, profileRes, performanceRes, suspensionsRes] = await Promise.all([
      supabase.from("violation_history").select("violation_category,severity,is_severe,created_at").eq("user_id", user_id),
      supabase.from("profiles").select("created_at,is_email_verified").eq("id", user_id).single(),
      supabase.from("seller_performance").select("*").eq("seller_id", user_id).single(),
      supabase.from("user_suspensions").select("id").eq("user_id", user_id).eq("is_active", true),
    ])

    const violations = violationsRes.data ?? []
    const profile = profileRes.data
    const perf = performanceRes.data
    const isSuspended = (suspensionsRes.data?.length ?? 0) > 0

    // ── Category breakdowns ──────────────────────────────────────────────────
    const spamViolations      = violations.filter(v => v.violation_category === "spam")
    const fraudViolations     = violations.filter(v => ["scam","fraud","phishing"].includes(v.violation_category))
    const abuseViolations     = violations.filter(v => ["harassment","hate_speech"].includes(v.violation_category))
    const offPlatformViolations = violations.filter(v => v.violation_category === "off_platform")

    // ── Score computation ────────────────────────────────────────────────────
    // Score = cumulative severity contribution, capped at 100, decaying over time
    function computeScore(vList: typeof violations): number {
      if (vList.length === 0) return 0
      const now = Date.now()
      const total = vList.reduce((sum, v) => {
        const ageMs = now - new Date(v.created_at).getTime()
        const ageDays = ageMs / 86400_000
        const decay = Math.max(0.2, 1 - ageDays / 90) // decay over 90 days
        return sum + v.severity * decay * 0.5
      }, 0)
      return Math.min(100, Math.round(total))
    }

    const spamScore    = computeScore(spamViolations)
    const fraudScore   = computeScore(fraudViolations)
    const abuseScore   = computeScore(abuseViolations)
    const sellerRiskScore = computeScore(offPlatformViolations)

    // ── Trust score ──────────────────────────────────────────────────────────
    const severe    = violations.filter(v => v.is_severe).length
    const totalV    = violations.length
    const accountAgeDays = profile?.created_at
      ? Math.floor((Date.now() - new Date(profile.created_at).getTime()) / 86400_000)
      : 0
    const ageBonusCap    = Math.min(10, Math.floor(accountAgeDays / 30))
    const ratingBonus    = perf?.avg_rating ? Math.min(10, Math.round((perf.avg_rating - 1) / 4 * 10)) : 0
    const txBonus        = Math.min(10, Math.floor((perf?.successful_transactions ?? 0) / 5))

    const trustScore = Math.max(0, Math.min(100,
      100
      - (spamScore * 0.2)
      - (fraudScore * 0.4)
      - (abuseScore * 0.3)
      - (severe * 5)
      + ageBonusCap
      + ratingBonus
      + txBonus
    ))

    const riskLevel =
      fraudScore >= 81 || abuseScore >= 81 || spamScore >= 81 ? "critical"
      : fraudScore >= 61 || abuseScore >= 61 || spamScore >= 61 ? "high"
      : fraudScore >= 31 || abuseScore >= 31 || spamScore >= 31 ? "medium"
      : "low"

    const scores = {
      user_id,
      spam_score:         spamScore,
      fraud_score:        fraudScore,
      abuse_score:        abuseScore,
      trust_score:        Math.round(trustScore),
      seller_risk_score:  sellerRiskScore,
      total_violations:   totalV,
      severe_violations:  severe,
      off_platform_attempts: offPlatformViolations.length,
      spam_count:         spamViolations.length,
      harassment_count:   abuseViolations.length,
      scam_count:         fraudViolations.length,
      risk_level:         riskLevel,
      is_suspended:       isSuspended,
      last_calculated_at: new Date().toISOString(),
      updated_at:         new Date().toISOString(),
    }

    await supabase.from("user_risk_scores").upsert(scores, { onConflict: "user_id" })

    return ok({ ...scores, message: "Risk scores recalculated" })
  } catch (e) {
    return err(500, String(e))
  }
})

function ok(d: unknown) { return new Response(JSON.stringify(d), { status: 200, headers: { ...corsHeaders, "Content-Type": "application/json" } }) }
function err(s: number, m: string) { return new Response(JSON.stringify({ error: m }), { status: s, headers: { ...corsHeaders, "Content-Type": "application/json" } }) }
