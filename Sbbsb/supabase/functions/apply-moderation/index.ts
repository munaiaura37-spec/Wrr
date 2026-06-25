// ============================================================================
// SELLORA EDGE FUNCTION: apply-moderation
// POST /functions/v1/apply-moderation
// Body: { user_id, action_type, reason, violation_category, content_id?, content_type?, duration_hours? }
// ============================================================================

import { serve } from "https://deno.land/std@0.168.0/http/server.ts"
import { createClient } from "https://esm.sh/@supabase/supabase-js@2"

const corsHeaders = {
  "Access-Control-Allow-Origin": "*",
  "Access-Control-Allow-Headers": "authorization, x-client-info, apikey, content-type",
}

const SUSPENSION_LADDER = [8, 24, 72, 168, 87600] // hours

serve(async (req) => {
  if (req.method === "OPTIONS") return new Response("ok", { headers: corsHeaders })
  try {
    const supabase = createClient(Deno.env.get("SUPABASE_URL")!, Deno.env.get("SUPABASE_SERVICE_ROLE_KEY")!)
    const body = await req.json()
    const { user_id, action_type, reason, violation_category, content_id, content_type, duration_hours, log_id } = body

    if (!user_id || !action_type) return err(400, "user_id and action_type required")

    const results: Record<string, unknown> = {}

    if (action_type === "suspend_messaging" || action_type === "escalate_review") {
      // Get current severe offense count
      const { data: history } = await supabase.from("violation_history")
        .select("id").eq("user_id", user_id).eq("is_severe", true)
      const offense = (history?.length ?? 0)
      const ladder = SUSPENSION_LADDER
      const hours = duration_hours ?? ladder[Math.min(offense, ladder.length - 1)]
      const isPermanent = hours >= 87600
      const expiresAt = new Date(Date.now() + hours * 3600_000).toISOString()

      const { data: suspension } = await supabase.from("user_suspensions").insert({
        user_id, suspension_type: "messaging", reason,
        violation_category, duration_hours: hours,
        started_at: new Date().toISOString(), expires_at: expiresAt,
        is_permanent: isPermanent, is_active: true,
        offense_number: offense + 1,
      }).select().single()

      await supabase.from("user_risk_scores")
        .upsert({ user_id, is_suspended: true, updated_at: new Date().toISOString() }, { onConflict: "user_id" })

      results.suspension = suspension
      results.expires_at = expiresAt
      results.hours = hours
    }

    if (action_type === "remove_message" && content_id) {
      await supabase.from("messages")
        .update({ moderation_status: "removed", removed_at: new Date().toISOString(), removal_reason: reason })
        .eq("id", content_id)
      results.message_removed = true
    }

    if (action_type === "hide_listing" && content_id) {
      await supabase.from("products")
        .update({ status: "hidden" })
        .eq("id", content_id)
      results.listing_hidden = true
    }

    if (action_type === "shadow_ban") {
      await supabase.from("user_risk_scores")
        .upsert({ user_id, is_shadow_banned: true, updated_at: new Date().toISOString() }, { onConflict: "user_id" })
      results.shadow_banned = true
    }

    // Record the action
    const { data: action } = await supabase.from("moderation_actions").insert({
      log_id, user_id, action_type, reason, violation_category,
      auto_action: false, is_active: true,
      expires_at: results.expires_at as string | undefined,
      duration_hours: results.hours as number | undefined,
    }).select().single()

    results.action = action

    // Trigger risk score recalculation
    await supabase.functions.invoke("calculate-risk", { body: { user_id } })

    return ok({ user_id, action_type, ...results })
  } catch (e) {
    return err(500, String(e))
  }
})

function ok(d: unknown) { return new Response(JSON.stringify(d), { status: 200, headers: { ...corsHeaders, "Content-Type": "application/json" } }) }
function err(s: number, m: string) { return new Response(JSON.stringify({ error: m }), { status: s, headers: { ...corsHeaders, "Content-Type": "application/json" } }) }
