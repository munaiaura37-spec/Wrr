import { serve } from "https://deno.land/std@0.168.0/http/server.ts";
import { createClient } from "https://esm.sh/@supabase/supabase-js@2";

// =============================================================================
// PUSH NOTIFICATION EDGE FUNCTION
// Inserts a notification row + dispatches FCM push (if token exists).
// Called by: admin actions, trust engine, product moderation, questionnaire.
// =============================================================================

const corsHeaders = {
  "Access-Control-Allow-Origin": "*",
  "Access-Control-Allow-Headers": "authorization, x-client-info, apikey, content-type",
};

const NOTIFICATION_TYPES = new Set([
  "new_follower","warning","review_received","listing_approved","listing_rejected",
  "listing_held","appeal_resolved","trust_level_up","account_verified","account_suspended",
  "cooldown_applied","price_alert","milestone","system","moderation_decision","report_ready",
]);

serve(async (req) => {
  if (req.method === "OPTIONS") return new Response("ok", { headers: corsHeaders });

  try {
    const supabase = createClient(
      Deno.env.get("SUPABASE_URL")!,
      Deno.env.get("SUPABASE_SERVICE_ROLE_KEY")!
    );

    const body = await req.json();
    const {
      user_id, type, title, body: notifBody,
      entity_type, entity_id, actor_id,
      action_url, priority = "normal", image_url
    } = body;

    if (!user_id || !type || !title || !notifBody) {
      return new Response(JSON.stringify({ error: "user_id, type, title, body required" }), {
        status: 400, headers: { ...corsHeaders, "Content-Type": "application/json" }
      });
    }

    if (!NOTIFICATION_TYPES.has(type)) {
      return new Response(JSON.stringify({ error: `Unknown notification type: ${type}` }), {
        status: 400, headers: { ...corsHeaders, "Content-Type": "application/json" }
      });
    }

    // Get group key from type
    const groupMap: Record<string, string> = {
      new_follower: "followers", warning: "warnings", review_received: "reviews",
      listing_approved: "listings", listing_rejected: "listings", listing_held: "listings",
      appeal_resolved: "appeals", trust_level_up: "trust", account_verified: "trust",
      account_suspended: "trust", cooldown_applied: "trust", moderation_decision: "moderation",
      milestone: "milestones", system: "system", report_ready: "reports",
    };
    const groupKey = groupMap[type] ?? "system";

    // Check user notification preferences
    const { data: prefs } = await supabase
      .from("notification_preferences")
      .select("*")
      .eq("user_id", user_id)
      .single();

    // Respect preference settings
    if (prefs) {
      const blocked = (
        (type === "new_follower" && !prefs.new_follower) ||
        (type === "warning" && !prefs.warnings) ||
        (type === "review_received" && !prefs.reviews) ||
        (["listing_approved","listing_rejected","listing_held"].includes(type) && !prefs.listing_decisions) ||
        (type === "appeal_resolved" && !prefs.appeals) ||
        (["trust_level_up","account_verified","account_suspended","cooldown_applied"].includes(type) && !prefs.trust_updates) ||
        (type === "milestone" && !prefs.milestones) ||
        (type === "system" && !prefs.system_alerts)
      );
      if (blocked) {
        return new Response(JSON.stringify({ ok: true, skipped: "user_preference" }), {
          headers: { ...corsHeaders, "Content-Type": "application/json" }
        });
      }
    }

    // Insert notification row
    const { data: notification, error: insertError } = await supabase
      .from("notifications")
      .insert({
        user_id, type, title, body: notifBody,
        entity_type, entity_id, actor_id,
        action_url, priority, image_url,
        group_key: groupKey,
        is_read: false,
        is_push_sent: false,
      })
      .select()
      .single();

    if (insertError) throw new Error(insertError.message);

    // Dispatch FCM push notification
    let pushSent = false;
    if (prefs?.push_enabled && prefs?.push_token) {
      pushSent = await sendFcmPush(
        prefs.push_token,
        title,
        notifBody,
        { type, entity_type: entity_type ?? "", entity_id: entity_id ?? "", action_url: action_url ?? "" }
      );

      if (pushSent) {
        await supabase.from("notifications")
          .update({ is_push_sent: true })
          .eq("id", notification.id);
      }
    }

    // Log timeline event for admin actions
    if (["warning","account_suspended","trust_level_up","account_verified","cooldown_applied","listing_rejected","appeal_resolved"].includes(type)) {
      await supabase.from("activity_timeline").insert({
        user_id, event_type: mapTypeToTimeline(type), title,
        description: notifBody, entity_type, entity_id, actor_id,
        is_admin_action: true,
        color: priorityToColor(priority),
      });
    }

    return new Response(JSON.stringify({ ok: true, notification_id: notification.id, push_sent: pushSent }), {
      headers: { ...corsHeaders, "Content-Type": "application/json" }
    });

  } catch (error) {
    return new Response(JSON.stringify({ error: error.message }), {
      status: 500, headers: { ...corsHeaders, "Content-Type": "application/json" }
    });
  }
});

async function sendFcmPush(
  token: string, title: string, body: string,
  data: Record<string, string>
): Promise<boolean> {
  const fcmKey = Deno.env.get("FCM_SERVER_KEY");
  if (!fcmKey) return false;

  try {
    const res = await fetch("https://fcm.googleapis.com/fcm/send", {
      method: "POST",
      headers: {
        "Authorization": `key=${fcmKey}`,
        "Content-Type": "application/json",
      },
      body: JSON.stringify({
        to: token,
        notification: { title, body, sound: "default", badge: "1" },
        data,
        android: { priority: "high", notification: { channel_id: "sellora_alerts" } },
        apns: { payload: { aps: { alert: { title, body }, sound: "default", badge: 1 } } }
      })
    });
    const result = await res.json();
    return result.success === 1;
  } catch (_) { return false; }
}

// Admin-triggered notification → timeline event type mapping
function mapTypeToTimeline(type: string): string {
  const map: Record<string, string> = {
    warning: "warning_issued", account_suspended: "moderation_decision",
    trust_level_up: "trust_level_changed", account_verified: "account_verified",
    cooldown_applied: "cooldown_applied", listing_rejected: "moderation_decision",
    appeal_resolved: "appeal_resolved",
  };
  return map[type] ?? "moderation_decision";
}

function priorityToColor(priority: string): string {
  const map: Record<string, string> = {
    urgent: "#9C27B0", high: "#F44336", normal: "#2196F3", low: "#9E9E9E"
  };
  return map[priority] ?? "#2196F3";
}
