// ============================================================================
// SELLORA EDGE FUNCTION: handle-appeal
// POST /functions/v1/handle-appeal
// Actions: submit | review | list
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
    const authHeader = req.headers.get("Authorization")
    if (!authHeader) return err(401, "Missing authorization")

    const supabase = createClient(Deno.env.get("SUPABASE_URL")!, Deno.env.get("SUPABASE_SERVICE_ROLE_KEY")!)
    const { data: { user } } = await createClient(
      Deno.env.get("SUPABASE_URL")!, Deno.env.get("SUPABASE_ANON_KEY")!,
      { global: { headers: { Authorization: authHeader } } }
    ).auth.getUser()
    if (!user) return err(401, "Unauthorized")

    const { action, log_id, action_id, reason, additional_info, content_type, content_id, appeal_id, resolution, reviewer_note } = await req.json()

    if (action === "submit") {
      if (!reason) return err(400, "reason required")

      // Check for duplicate pending appeal
      const { data: existing } = await supabase.from("appeals")
        .select("id,status").eq("user_id", user.id).eq("log_id", log_id).single()
      if (existing && existing.status === "pending") {
        return err(409, "You already have a pending appeal for this action")
      }

      const { data, error } = await supabase.from("appeals").insert({
        user_id: user.id, log_id, action_id, reason, additional_info,
        content_type, content_id, status: "pending",
      }).select().single()
      if (error) return err(500, error.message)
      return ok({ appeal: data, message: "Appeal submitted. We will review it within 48 hours." })
    }

    if (action === "list") {
      const { data, error } = await supabase.from("appeals")
        .select("*").eq("user_id", user.id).order("created_at", { ascending: false })
      if (error) return err(500, error.message)
      return ok({ appeals: data })
    }

    if (action === "review") {
      // Admin only
      if (!appeal_id || !resolution) return err(400, "appeal_id and resolution required")
      const { data, error } = await supabase.from("appeals")
        .update({ status: resolution, reviewed_by: user.id, reviewed_at: new Date().toISOString(), resolution_note: reviewer_note, updated_at: new Date().toISOString() })
        .eq("id", appeal_id).select().single()
      if (error) return err(500, error.message)

      // If approved, lift the related action
      if (resolution === "approved" && data.action_id) {
        await supabase.from("moderation_actions")
          .update({ is_active: false, revoked_at: new Date().toISOString(), revoked_by: user.id, notes: reviewer_note })
          .eq("id", data.action_id)

        // Lift suspension if any
        await supabase.from("user_suspensions")
          .update({ is_active: false, lifted_at: new Date().toISOString(), lifted_by: user.id, lift_reason: "Appeal approved" })
          .eq("action_id", data.action_id)

        await supabase.from("user_risk_scores")
          .update({ is_suspended: false, updated_at: new Date().toISOString() })
          .eq("user_id", data.user_id)
      }
      return ok({ appeal: data })
    }

    return err(400, `Unknown action: ${action}`)
  } catch (e) {
    return err(500, String(e))
  }
})

function ok(d: unknown) { return new Response(JSON.stringify(d), { status: 200, headers: { ...corsHeaders, "Content-Type": "application/json" } }) }
function err(s: number, m: string) { return new Response(JSON.stringify({ error: m }), { status: s, headers: { ...corsHeaders, "Content-Type": "application/json" } }) }
