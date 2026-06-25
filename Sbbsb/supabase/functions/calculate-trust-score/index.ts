// ============================================================================
// SELLORA EDGE FUNCTION: calculate-trust-score
// POST /functions/v1/calculate-trust-score
// Body: { seller_id }
//
// Trust Score (0-100) breakdown:
//   Identity Verification Score  → 25 pts  (email, phone, ID doc, address: 5+5+10+5)
//   Review Score                 → 30 pts  (avg rating mapped to 0-30)
//   Activity Score               → 20 pts  (response rate + completion rate)
//   Completion Score             → 25 pts  (successful transactions, years, repeat buyers)
//
// Also calculates:
//   - repeat_buyer_count
//   - customer_satisfaction_pct  (% of reviews rated 4 or 5 stars)
//   - days_on_platform + joined_date_badge
//   - identity_verification_score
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
    const supabase = createClient(
      Deno.env.get("SUPABASE_URL")!,
      Deno.env.get("SUPABASE_SERVICE_ROLE_KEY")!
    )

    const { seller_id } = await req.json()
    if (!seller_id) return err(400, "seller_id is required")

    // ── Load all data needed for calculation ─────────────────────────────────
    const [profileRes, shopRes, performanceRes, existingMetricsRes] = await Promise.all([
      supabase.from("profiles").select("*").eq("id", seller_id).single(),
      supabase.from("shops").select("*").eq("owner_id", seller_id).single(),
      supabase.from("seller_performance").select("*").eq("seller_id", seller_id).single(),
      supabase.from("seller_trust_metrics").select("*").eq("seller_id", seller_id).single(),
    ])

    const profile = profileRes.data
    const shop = shopRes.data
    const perf = performanceRes.data
    const existing = existingMetricsRes.data

    if (!profile) return err(404, "Seller not found")

    // ── 1. Identity Verification Score (max 25) ───────────────────────────────
    const emailVerified = profile.is_email_verified ?? false
    const phoneVerified = existing?.phone_verified ?? false
    const idDocVerified = existing?.id_document_verified ?? false
    const addressVerified = existing?.address_verified ?? false

    const identityScore = Math.min(25,
      (emailVerified ? 5 : 0) +
      (phoneVerified ? 5 : 0) +
      (idDocVerified ? 10 : 0) +
      (addressVerified ? 5 : 0)
    )

    // ── 2. Review Score (max 30) ──────────────────────────────────────────────
    const avgRating = perf?.avg_rating ?? 0
    const totalReviews = perf?.total_reviews ?? 0
    // Scale: 5.0 stars = 30 pts, 1.0 = 0 pts; bonus for volume
    const ratingPoints = totalReviews > 0
      ? Math.min(25, ((avgRating - 1) / 4) * 25)
      : 0
    const volumeBonus = Math.min(5, Math.floor(totalReviews / 10)) // +1 per 10 reviews, max 5
    const reviewScore = Math.round(ratingPoints + volumeBonus)

    // Customer satisfaction % = reviews with 4+ stars / total
    const rating4 = perf?.rating_4_count ?? 0
    const rating5 = perf?.rating_5_count ?? 0
    const satisfactionPct = totalReviews > 0
      ? Math.round(((rating4 + rating5) / totalReviews) * 100 * 100) / 100
      : 0

    // ── 3. Activity Score (max 20) ────────────────────────────────────────────
    const responseRate = perf?.response_rate_percent ?? 0
    const completionRate = perf?.order_completion_percent ?? 100
    const activityScore = Math.round(
      (responseRate / 100) * 10 +
      (completionRate / 100) * 10
    )

    // ── 4. Completion / Tenure Score (max 25) ─────────────────────────────────
    const successfulTx = shop?.successful_transactions ?? 0
    const txPoints = Math.min(10, Math.floor(successfulTx / 5)) // +1 per 5 sales, max 10

    // Days on platform
    let daysOnPlatform = 0
    if (profile.created_at) {
      const joined = new Date(profile.created_at)
      daysOnPlatform = Math.floor((Date.now() - joined.getTime()) / 86400000)
    }
    const tenurePoints = Math.min(10,
      daysOnPlatform >= 1095 ? 10 : // 3+ years
      daysOnPlatform >= 365  ? 7  : // 1+ year
      daysOnPlatform >= 180  ? 4  : // 6+ months
      daysOnPlatform >= 30   ? 2  : // 1+ month
      0
    )

    // Repeat buyer count (buyers who made 2+ purchases from same seller)
    const { data: repeatData } = await supabase
      .from("recently_sold_items")
      .select("seller_id")
      .eq("seller_id", seller_id)
    // Approximate: unique buyer count from product saves for now
    const repeatBuyerCount = existing?.repeat_buyer_count ?? 0
    const repeatBonus = Math.min(5, Math.floor(repeatBuyerCount / 2)) // +1 per 2 repeat buyers, max 5

    const completionScore = Math.min(25, txPoints + tenurePoints + repeatBonus)

    // ── Composite Trust Score ─────────────────────────────────────────────────
    const trustScore = Math.min(100,
      identityScore + reviewScore + activityScore + completionScore
    )

    // ── Joined Date Badge ─────────────────────────────────────────────────────
    const joinedDateBadge =
      daysOnPlatform >= 1825 ? "legend"      // 5+ years
      : daysOnPlatform >= 1095 ? "veteran"   // 3+ years
      : daysOnPlatform >= 365  ? "established" // 1+ year
      : daysOnPlatform >= 90   ? "rising"    // 3+ months
      : "new"

    // ── Upsert trust metrics ──────────────────────────────────────────────────
    const metrics = {
      seller_id,
      trust_score:                Math.round(trustScore),
      identity_verification_score: identityScore,
      review_score:               reviewScore,
      activity_score:             activityScore,
      completion_score:           completionScore,
      repeat_buyer_count:         repeatBuyerCount,
      customer_satisfaction_pct:  satisfactionPct,
      total_unique_buyers:        existing?.total_unique_buyers ?? 0,
      total_completed_sales:      successfulTx,
      email_verified:             emailVerified,
      phone_verified:             phoneVerified,
      id_document_verified:       idDocVerified,
      address_verified:           addressVerified,
      days_on_platform:           daysOnPlatform,
      joined_date_badge:          joinedDateBadge,
      last_calculated_at:         new Date().toISOString(),
      updated_at:                 new Date().toISOString(),
    }

    const { data: saved, error: saveErr } = await supabase
      .from("seller_trust_metrics")
      .upsert(metrics, { onConflict: "seller_id" })
      .select()
      .single()
    if (saveErr) return err(500, saveErr.message)

    // ── Trigger achievement check ─────────────────────────────────────────────
    await supabase.functions.invoke("seller-achievements", {
      body: { seller_id, trust_score: trustScore, days_on_platform: daysOnPlatform }
    })

    return ok({
      seller_id,
      trust_score: Math.round(trustScore),
      breakdown: {
        identity_score:    identityScore,
        review_score:      reviewScore,
        activity_score:    activityScore,
        completion_score:  completionScore,
      },
      customer_satisfaction_pct: satisfactionPct,
      repeat_buyer_count:        repeatBuyerCount,
      days_on_platform:          daysOnPlatform,
      joined_date_badge:         joinedDateBadge,
      metrics: saved,
    })
  } catch (e) {
    return err(500, String(e))
  }
})

function ok(data: unknown) {
  return new Response(JSON.stringify(data), {
    status: 200,
    headers: { ...corsHeaders, "Content-Type": "application/json" },
  })
}
function err(status: number, message: string) {
  return new Response(JSON.stringify({ error: message }), {
    status,
    headers: { ...corsHeaders, "Content-Type": "application/json" },
  })
}
