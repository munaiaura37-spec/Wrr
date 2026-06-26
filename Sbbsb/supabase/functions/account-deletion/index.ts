import { serve } from "https://deno.land/std@0.168.0/http/server.ts";
import { createClient } from "https://esm.sh/@supabase/supabase-js@2";

// =============================================================================
// ACCOUNT DELETION EDGE FUNCTION (GDPR)
// Two-step: request → 30-day grace period → confirm (cron) → hard delete.
// Actions: request | cancel | confirm (called by scheduled cron)
// =============================================================================

const corsHeaders = {
  "Access-Control-Allow-Origin": "*",
  "Access-Control-Allow-Headers": "authorization, x-client-info, apikey, content-type",
};

const GRACE_PERIOD_DAYS = 30;

serve(async (req) => {
  if (req.method === "OPTIONS") return new Response("ok", { headers: corsHeaders });

  try {
    const supabase = createClient(
      Deno.env.get("SUPABASE_URL")!,
      Deno.env.get("SUPABASE_SERVICE_ROLE_KEY")!
    );

    const { user_id, action, reason, feedback } = await req.json();

    switch (action) {
      case "request":   return await requestDeletion(supabase, user_id, reason, feedback);
      case "cancel":    return await cancelDeletion(supabase, user_id);
      case "execute":   return await executeDeletion(supabase, user_id);
      case "status":    return await getStatus(supabase, user_id);
      default:
        return new Response(JSON.stringify({ error: "Unknown action" }), {
          status: 400, headers: { ...corsHeaders, "Content-Type": "application/json" }
        });
    }
  } catch (error) {
    return new Response(JSON.stringify({ error: error.message }), {
      status: 500, headers: { ...corsHeaders, "Content-Type": "application/json" }
    });
  }
});

async function requestDeletion(supabase: any, userId: string, reason?: string, feedback?: string): Promise<Response> {
  // Check for existing pending/confirmed deletion
  const { data: existing } = await supabase
    .from("account_deletion_requests")
    .select("*")
    .eq("user_id", userId)
    .in("status", ["pending", "confirmed"])
    .single();

  if (existing) {
    return new Response(JSON.stringify(existing), {
      headers: { ...corsHeaders, "Content-Type": "application/json" }
    });
  }

  const scheduledFor = new Date(Date.now() + GRACE_PERIOD_DAYS * 86_400_000).toISOString();

  const { data: deletion, error } = await supabase
    .from("account_deletion_requests")
    .insert({
      user_id: userId,
      reason: reason ?? null,
      feedback: feedback ?? null,
      status: "confirmed",
      scheduled_for: scheduledFor,
      confirmed_at: new Date().toISOString(),
    })
    .select()
    .single();

  if (error) throw new Error(error.message);

  // Remove active listings immediately (mark as deleted)
  await supabase.from("products").update({ status: "deleted" }).eq("seller_id", userId).eq("status", "active");

  // Log timeline event
  await supabase.from("activity_timeline").insert({
    user_id: userId,
    event_type: "account_deletion_requested",
    title: "Account deletion scheduled",
    description: `Your account will be permanently deleted on ${scheduledFor.slice(0, 10)}. You can cancel until then.`,
    is_admin_action: false,
    color: "#F44336"
  });

  // Send confirmation notification
  await supabase.from("notifications").insert({
    user_id: userId, type: "system",
    title: "Account deletion scheduled",
    body: `Your account is scheduled for deletion on ${scheduledFor.slice(0, 10)}. Cancel any time before then.`,
    group_key: "system", priority: "urgent"
  });

  return new Response(JSON.stringify(deletion), {
    headers: { ...corsHeaders, "Content-Type": "application/json" }
  });
}

async function cancelDeletion(supabase: any, userId: string): Promise<Response> {
  const { data, error } = await supabase
    .from("account_deletion_requests")
    .update({ status: "cancelled", cancelled_at: new Date().toISOString() })
    .eq("user_id", userId)
    .in("status", ["pending", "confirmed"])
    .select()
    .single();

  if (error) throw new Error(error.message);

  // Re-activate listings if appropriate
  await supabase.from("products").update({ status: "active" }).eq("seller_id", userId).eq("status", "deleted");

  // Log cancellation
  await supabase.from("activity_timeline").insert({
    user_id: userId, event_type: "account_verified",
    title: "Account deletion cancelled",
    description: "You cancelled your account deletion request. Welcome back!",
    is_admin_action: false, color: "#4CAF50"
  });

  return new Response(JSON.stringify({ ok: true, cancelled: data }), {
    headers: { ...corsHeaders, "Content-Type": "application/json" }
  });
}

async function executeDeletion(supabase: any, userId: string): Promise<Response> {
  // Verify the deletion is actually due
  const { data: deletion } = await supabase
    .from("account_deletion_requests")
    .select("*")
    .eq("user_id", userId)
    .eq("status", "confirmed")
    .lte("scheduled_for", new Date().toISOString())
    .single();

  if (!deletion) {
    return new Response(JSON.stringify({ error: "No deletion due for this user" }), {
      status: 404, headers: { ...corsHeaders, "Content-Type": "application/json" }
    });
  }

  // Hard delete user data in dependency order
  // (RLS cascades will handle related rows automatically)
  await supabase.from("account_deletion_requests")
    .update({ status: "completed", completed_at: new Date().toISOString() })
    .eq("user_id", userId);

  // Anonymise instead of delete for audit integrity — set email/name to deleted placeholder
  await supabase.auth.admin.updateUserById(userId, {
    email: `deleted_${userId.slice(0, 8)}@deleted.invalid`,
    user_metadata: { deleted: true, deleted_at: new Date().toISOString() }
  });

  // Soft-delete the auth user
  await supabase.auth.admin.deleteUser(userId);

  return new Response(JSON.stringify({ ok: true, user_id: userId, deleted_at: new Date().toISOString() }), {
    headers: { ...corsHeaders, "Content-Type": "application/json" }
  });
}

async function getStatus(supabase: any, userId: string): Promise<Response> {
  const { data } = await supabase
    .from("account_deletion_requests")
    .select("*")
    .eq("user_id", userId)
    .order("created_at", { ascending: false })
    .limit(1)
    .single();

  return new Response(JSON.stringify(data ?? {}), {
    headers: { ...corsHeaders, "Content-Type": "application/json" }
  });
}
