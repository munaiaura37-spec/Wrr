// ============================================================================
// SELLORA EDGE FUNCTION: vacation-mode
// POST /functions/v1/vacation-mode
// Body: { shop_id, action: "enable"|"disable"|"get", start_date?, end_date?, message? }
// Auth: Bearer JWT (seller must own the shop)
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
    if (!authHeader) return err(401, "Missing authorization header")

    const supabase = createClient(
      Deno.env.get("SUPABASE_URL")!,
      Deno.env.get("SUPABASE_SERVICE_ROLE_KEY")!
    )

    // Verify caller identity
    const { data: { user }, error: authErr } = await createClient(
      Deno.env.get("SUPABASE_URL")!,
      Deno.env.get("SUPABASE_ANON_KEY")!,
      { global: { headers: { Authorization: authHeader } } }
    ).auth.getUser()
    if (authErr || !user) return err(401, "Unauthorized")

    const body = await req.json()
    const { shop_id, action, start_date, end_date, message, auto_reply_enabled, hide_listings } = body

    if (!shop_id || !action) return err(400, "shop_id and action are required")

    // Verify ownership
    const { data: shop } = await supabase
      .from("shops")
      .select("id, owner_id, shop_name")
      .eq("id", shop_id)
      .single()

    if (!shop || shop.owner_id !== user.id) return err(403, "You do not own this shop")

    // GET — return current vacation mode state
    if (action === "get") {
      const { data, error } = await supabase
        .from("vacation_mode")
        .select("*")
        .eq("shop_id", shop_id)
        .single()
      if (error) return err(500, error.message)
      return ok({ vacation_mode: data })
    }

    // ENABLE
    if (action === "enable") {
      const upsertPayload: Record<string, unknown> = {
        shop_id,
        is_active: true,
        activated_at: new Date().toISOString(),
        updated_at: new Date().toISOString(),
      }
      if (start_date) upsertPayload.start_date = start_date
      if (end_date) upsertPayload.end_date = end_date
      if (message) upsertPayload.message = message
      if (typeof auto_reply_enabled === "boolean") upsertPayload.auto_reply_enabled = auto_reply_enabled
      if (typeof hide_listings === "boolean") upsertPayload.hide_listings = hide_listings

      const { data, error } = await supabase
        .from("vacation_mode")
        .upsert(upsertPayload, { onConflict: "shop_id" })
        .select()
        .single()
      if (error) return err(500, error.message)

      // If hide_listings, update products to hidden (trigger also does this but belt+suspenders)
      if (data.hide_listings) {
        await supabase
          .from("products")
          .update({ status: "hidden" })
          .eq("seller_id", user.id)
          .eq("status", "active")
      }

      return ok({ vacation_mode: data, message: "Vacation mode enabled" })
    }

    // DISABLE
    if (action === "disable") {
      const { data: current } = await supabase
        .from("vacation_mode")
        .select("hide_listings")
        .eq("shop_id", shop_id)
        .single()

      const { data, error } = await supabase
        .from("vacation_mode")
        .update({ is_active: false, updated_at: new Date().toISOString() })
        .eq("shop_id", shop_id)
        .select()
        .single()
      if (error) return err(500, error.message)

      // Restore hidden listings
      if (current?.hide_listings) {
        await supabase
          .from("products")
          .update({ status: "active" })
          .eq("seller_id", user.id)
          .eq("status", "hidden")
      }

      return ok({ vacation_mode: data, message: "Vacation mode disabled. Listings restored." })
    }

    return err(400, `Unknown action: ${action}`)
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
