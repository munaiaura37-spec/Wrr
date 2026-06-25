// ============================================================================
// SELLORA EDGE FUNCTION: seller-achievements
// POST /functions/v1/seller-achievements
// Body: { seller_id, trust_score?, days_on_platform?, event_type?, event_value? }
//
// Checks all achievement definitions against current seller data,
// unlocks newly eligible achievements, and returns the full list.
// Called automatically by calculate-trust-score and can be called
// manually after key events (new sale, new follower, new review, etc.)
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

    const body = await req.json()
    const { seller_id } = body
    if (!seller_id) return err(400, "seller_id is required")

    // ── Load all data needed to evaluate achievements ─────────────────────────
    const [
      perfRes,
      shopRes,
      metricsRes,
      profileRes,
      followsRes,
      reviewsRes,
      defsRes,
      progressRes,
    ] = await Promise.all([
      supabase.from("seller_performance").select("*").eq("seller_id", seller_id).single(),
      supabase.from("shops").select("*").eq("owner_id", seller_id).single(),
      supabase.from("seller_trust_metrics").select("*").eq("seller_id", seller_id).single(),
      supabase.from("profiles").select("*").eq("id", seller_id).single(),
      supabase.from("seller_follows").select("seller_id", { count: "exact", head: true }).eq("seller_id", seller_id),
      supabase.from("reviews").select("rating").eq("seller_id", seller_id).eq("status", "active"),
      supabase.from("seller_achievement_defs").select("*").eq("is_active", true),
      supabase.from("seller_achievement_progress").select("*").eq("seller_id", seller_id),
    ])

    const perf      = perfRes.data
    const shop      = shopRes.data
    const metrics   = metricsRes.data
    const profile   = profileRes.data
    const followerCount = followsRes.count ?? 0
    const reviews   = reviewsRes.data ?? []
    const defs      = defsRes.data ?? []
    const progress  = progressRes.data ?? []

    const totalSales  = shop?.successful_transactions ?? 0
    const avgRating   = perf?.avg_rating ?? 0
    const responseTime = perf?.avg_response_time_minutes ?? 9999
    const daysOn      = metrics?.days_on_platform ?? 0
    const idVerified  = metrics?.id_document_verified ?? false
    const repeatBuyers = metrics?.repeat_buyer_count ?? 0

    // Check five-star streak
    const last5 = reviews.slice(-5)
    const fiveStarStreak = last5.length >= 5 && last5.every(r => r.rating === 5)

    const progressMap = Object.fromEntries(progress.map(p => [p.achievement_id, p]))

    const unlocked: string[] = []
    const upserts: Record<string, unknown>[] = []

    for (const def of defs) {
      const existing = progressMap[def.id]
      let currentValue = 0
      let shouldUnlock = false

      switch (def.key) {
        case "first_sale":       currentValue = totalSales;   shouldUnlock = totalSales >= 1; break
        case "sales_10":         currentValue = totalSales;   shouldUnlock = totalSales >= 10; break
        case "sales_50":         currentValue = totalSales;   shouldUnlock = totalSales >= 50; break
        case "sales_100":        currentValue = totalSales;   shouldUnlock = totalSales >= 100; break
        case "first_follower":   currentValue = followerCount; shouldUnlock = followerCount >= 1; break
        case "followers_10":     currentValue = followerCount; shouldUnlock = followerCount >= 10; break
        case "followers_100":    currentValue = followerCount; shouldUnlock = followerCount >= 100; break
        case "top_rated":        currentValue = Math.round(avgRating * 10); shouldUnlock = avgRating >= 4.8; break
        case "fast_reply":       currentValue = responseTime; shouldUnlock = responseTime > 0 && responseTime <= 60; break
        case "verified_id":      currentValue = idVerified ? 1 : 0; shouldUnlock = idVerified; break
        case "joined_1yr":       currentValue = daysOn; shouldUnlock = daysOn >= 365; break
        case "joined_3yr":       currentValue = daysOn; shouldUnlock = daysOn >= 1095; break
        case "five_star_streak": currentValue = fiveStarStreak ? 5 : last5.filter(r => r.rating === 5).length; shouldUnlock = fiveStarStreak; break
        case "power_seller":     shouldUnlock = totalSales >= 50 && avgRating >= 4.5; currentValue = shouldUnlock ? 1 : 0; break
        case "loyal_buyers":     currentValue = repeatBuyers; shouldUnlock = repeatBuyers >= 10; break
      }

      const alreadyUnlocked = existing?.is_unlocked ?? false

      upserts.push({
        seller_id,
        achievement_id: def.id,
        current_value:  currentValue,
        is_unlocked:    alreadyUnlocked || shouldUnlock,
        unlocked_at:    (shouldUnlock && !alreadyUnlocked) ? new Date().toISOString() : (existing?.unlocked_at ?? null),
        updated_at:     new Date().toISOString(),
      })

      if (shouldUnlock && !alreadyUnlocked) {
        unlocked.push(def.key)
      }
    }

    if (upserts.length > 0) {
      await supabase
        .from("seller_achievement_progress")
        .upsert(upserts, { onConflict: "seller_id,achievement_id" })
    }

    // Return full progress with definition details
    const { data: full } = await supabase
      .from("seller_achievement_progress")
      .select("*, seller_achievement_defs(*)")
      .eq("seller_id", seller_id)
      .order("is_unlocked", { ascending: false })

    return ok({
      seller_id,
      newly_unlocked: unlocked,
      achievements: full ?? [],
      summary: {
        total:    defs.length,
        unlocked: (full ?? []).filter((a: Record<string, unknown>) => a.is_unlocked).length,
        locked:   (full ?? []).filter((a: Record<string, unknown>) => !a.is_unlocked).length,
      },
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
