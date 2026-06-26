import { serve } from "https://deno.land/std@0.168.0/http/server.ts";
import { createClient } from "https://esm.sh/@supabase/supabase-js@2";

// =============================================================================
// ACTIVITY LOGGER EDGE FUNCTION
// Server-side logger for all significant user actions. Called internally by
// other edge functions and by admin dashboard on any admin action.
// Also handles weekly account health snapshot generation (cron-triggered).
// =============================================================================

const corsHeaders = {
  "Access-Control-Allow-Origin": "*",
  "Access-Control-Allow-Headers": "authorization, x-client-info, apikey, content-type",
};

type EventType =
  | "listing_created" | "listing_updated" | "listing_deleted" | "price_changed"
  | "listing_sold" | "review_received" | "review_left" | "account_verified"
  | "trust_level_changed" | "moderation_decision" | "appeal_submitted"
  | "appeal_resolved" | "follower_gained" | "follower_lost" | "warning_issued"
  | "cooldown_applied" | "login_new_device" | "password_changed"
  | "data_exported" | "account_deletion_requested";

const EVENT_COLORS: Record<string, string> = {
  listing_created: "#4CAF50", listing_updated: "#2196F3", listing_deleted: "#F44336",
  price_changed: "#FF9800", listing_sold: "#4CAF50", review_received: "#FFB300",
  review_left: "#FFB300", account_verified: "#2196F3", trust_level_changed: "#9C27B0",
  moderation_decision: "#FF5722", appeal_submitted: "#FF9800", appeal_resolved: "#4CAF50",
  follower_gained: "#4CAF50", follower_lost: "#9E9E9E", warning_issued: "#F44336",
  cooldown_applied: "#FF9800", login_new_device: "#2196F3", password_changed: "#9C27B0",
  data_exported: "#607D8B", account_deletion_requested: "#F44336",
};

const EVENT_ICONS: Record<string, string> = {
  listing_created: "add_box", listing_updated: "edit", listing_deleted: "delete",
  price_changed: "price_change", listing_sold: "sell", review_received: "star",
  review_left: "rate_review", account_verified: "verified", trust_level_changed: "shield",
  moderation_decision: "gavel", appeal_submitted: "send", appeal_resolved: "gavel",
  follower_gained: "person_add", follower_lost: "person_remove", warning_issued: "warning",
  cooldown_applied: "schedule", login_new_device: "phone_android", password_changed: "lock",
  data_exported: "download", account_deletion_requested: "delete_forever",
};

serve(async (req) => {
  if (req.method === "OPTIONS") return new Response("ok", { headers: corsHeaders });

  try {
    const supabase = createClient(
      Deno.env.get("SUPABASE_URL")!,
      Deno.env.get("SUPABASE_SERVICE_ROLE_KEY")!
    );

    const body = await req.json();
    const { action } = body;

    switch (action) {

      // Log a single event
      case "log": {
        const { user_id, event_type, title, description, entity_type, entity_id, actor_id, metadata, is_admin_action } = body;
        if (!user_id || !event_type || !title) {
          return err("user_id, event_type, title required", 400);
        }
        const { data, error } = await supabase.from("activity_timeline").insert({
          user_id, event_type, title,
          description: description ?? null,
          entity_type: entity_type ?? null,
          entity_id: entity_id ?? null,
          actor_id: actor_id ?? null,
          metadata: metadata ?? {},
          is_admin_action: is_admin_action ?? false,
          icon: EVENT_ICONS[event_type] ?? "info",
          color: EVENT_COLORS[event_type] ?? "#9E9E9E",
        }).select().single();
        if (error) throw new Error(error.message);
        return ok(data);
      }

      // Bulk log events
      case "bulk_log": {
        const { events } = body;
        if (!Array.isArray(events) || events.length === 0) return err("events array required", 400);
        const rows = events.map((e: any) => ({
          ...e,
          icon: EVENT_ICONS[e.event_type] ?? "info",
          color: EVENT_COLORS[e.event_type] ?? "#9E9E9E",
          is_admin_action: e.is_admin_action ?? false,
          metadata: e.metadata ?? {},
        }));
        const { error } = await supabase.from("activity_timeline").insert(rows);
        if (error) throw new Error(error.message);
        return ok({ logged: rows.length });
      }

      // Generate weekly health snapshot for a user
      case "generate_health_snapshot": {
        const { user_id } = body;
        if (!user_id) return err("user_id required", 400);
        const snapshot = await generateHealthSnapshot(supabase, user_id);
        return ok(snapshot);
      }

      // Cron: generate weekly snapshots for all active users
      case "cron_weekly_snapshots": {
        const { data: users } = await supabase.auth.admin.listUsers({ perPage: 500 });
        let count = 0;
        for (const user of (users?.users ?? [])) {
          try {
            await generateHealthSnapshot(supabase, user.id);
            count++;
          } catch (_) {}
        }
        return ok({ snapshots_generated: count });
      }

      // Admin action logger (called by admin dashboard website)
      case "admin_action": {
        const { admin_id, target_user_id, action_type, reason, metadata: md } = body;
        if (!admin_id || !target_user_id || !action_type) {
          return err("admin_id, target_user_id, action_type required", 400);
        }

        // Log in target user's timeline
        const title = buildAdminActionTitle(action_type, md);
        const { data: tlEvent } = await supabase.from("activity_timeline").insert({
          user_id: target_user_id,
          event_type: mapAdminActionToEvent(action_type),
          title, description: reason ?? null,
          actor_id: admin_id,
          is_admin_action: true,
          icon: EVENT_ICONS[mapAdminActionToEvent(action_type)] ?? "gavel",
          color: EVENT_COLORS[mapAdminActionToEvent(action_type)] ?? "#FF5722",
          metadata: md ?? {}
        }).select().single();

        // Send notification
        await supabase.from("notifications").insert({
          user_id: target_user_id,
          type: mapAdminActionToNotif(action_type),
          title, body: reason ?? title,
          group_key: "moderation", priority: "high",
          actor_id: admin_id
        });

        return ok({ timeline_event: tlEvent });
      }

      default:
        return err(`Unknown action: ${action}`, 400);
    }
  } catch (error) {
    return new Response(JSON.stringify({ error: (error as Error).message }), {
      status: 500, headers: { ...corsHeaders, "Content-Type": "application/json" }
    });
  }
});

async function generateHealthSnapshot(supabase: any, userId: string) {
  const weekStart = getWeekStart();

  // Gather all data in parallel
  const oneWeekAgo = new Date(Date.now() - 7 * 86_400_000).toISOString();

  const [trustData, sellerLevel, listings, sales, reviews, warnings, moderations] = await Promise.all([
    supabase.from("trust_scores").select("trust_score,trust_level").eq("user_id", userId).single(),
    supabase.from("seller_trust_levels").select("is_verified,is_restricted").eq("seller_id", userId).single(),
    supabase.from("listing_risk_logs").select("id,decision").eq("seller_id", userId).gte("created_at", oneWeekAgo),
    supabase.from("listing_risk_logs").select("id").eq("seller_id", userId).eq("decision", "approved").gte("created_at", oneWeekAgo),
    supabase.from("review_risk_logs").select("risk_score,authenticity_score").eq("reviewer_id", userId).gte("created_at", oneWeekAgo),
    supabase.from("notifications").select("id").eq("user_id", userId).eq("type", "warning").gte("created_at", oneWeekAgo),
    supabase.from("moderation_queue").select("id").eq("submitter_id", userId).gte("created_at", oneWeekAgo),
  ]);

  const trustScore  = trustData.data?.trust_score ?? 100;
  const trustLevel  = trustData.data?.trust_level ?? 1;
  const isVerified  = sellerLevel.data?.is_verified ?? false;
  const activeWarnings = (warnings.data ?? []).length;
  const listingsCount  = (listings.data ?? []).length;
  const salesCount     = (sales.data ?? []).length;
  const reviewsCount   = (reviews.data ?? []).length;
  const moderationsCount = (moderations.data ?? []).length;

  // Compute health score
  let healthScore = trustScore;
  if (activeWarnings > 0)    healthScore -= activeWarnings * 10;
  if (isVerified)            healthScore += 5;
  if (listingsCount > 5)     healthScore += 3;
  healthScore = Math.max(0, Math.min(100, healthScore));

  const healthBand =
    healthScore >= 85 ? "Excellent" :
    healthScore >= 70 ? "Good" :
    healthScore >= 50 ? "Fair" :
    healthScore >= 30 ? "At Risk" : "Critical";

  const recommendations: string[] = [];
  if (!isVerified)       recommendations.push("Complete identity verification to build buyer trust");
  if (activeWarnings > 0) recommendations.push("Review and resolve your active warnings to improve your health score");
  if (listingsCount === 0) recommendations.push("List a product this week to boost your activity score");
  if (reviewsCount === 0)  recommendations.push("Encourage buyers to leave reviews after a purchase");
  if (healthScore < 70)   recommendations.push("Reduce rejected listings to increase your trust score");

  const snapshot = {
    user_id: userId, week_start: weekStart,
    trust_score: trustScore, trust_level: trustLevel, is_verified: isVerified,
    active_warnings: activeWarnings, total_warnings: activeWarnings,
    listings_this_week: listingsCount, sales_this_week: salesCount,
    revenue_this_week: 0, reviews_received: reviewsCount,
    avg_rating_this_week: 0, moderation_decisions: moderationsCount,
    appeals_submitted: 0, appeals_resolved: 0,
    health_score: healthScore, health_band: healthBand,
    recommendations,
  };

  await supabase.from("account_health_snapshots").upsert(snapshot, {
    onConflict: "user_id,week_start"
  });

  return snapshot;
}

function getWeekStart(): string {
  const d = new Date();
  const day = d.getDay();
  const diff = d.getDate() - day + (day === 0 ? -6 : 1); // Monday
  const monday = new Date(d.setDate(diff));
  return monday.toISOString().slice(0, 10);
}

function buildAdminActionTitle(actionType: string, meta?: any): string {
  const map: Record<string, string> = {
    approve_listing: "Your listing has been approved",
    reject_listing:  "Your listing has been rejected",
    issue_warning:   "Warning issued on your account",
    suspend_account: "Your account has been suspended",
    verify_seller:   "Your seller account has been verified",
    resolve_appeal:  "Your appeal has been resolved",
    apply_cooldown:  "Posting cooldown applied to your account",
    update_trust:    "Your trust level has been updated",
  };
  return map[actionType] ?? `Admin action: ${actionType.replace(/_/g, " ")}`;
}

function mapAdminActionToEvent(actionType: string): EventType {
  const map: Record<string, EventType> = {
    approve_listing: "moderation_decision", reject_listing: "moderation_decision",
    issue_warning: "warning_issued", suspend_account: "moderation_decision",
    verify_seller: "account_verified", resolve_appeal: "appeal_resolved",
    apply_cooldown: "cooldown_applied", update_trust: "trust_level_changed",
  };
  return map[actionType] ?? "moderation_decision";
}

function mapAdminActionToNotif(actionType: string): string {
  const map: Record<string, string> = {
    approve_listing: "listing_approved", reject_listing: "listing_rejected",
    issue_warning: "warning", suspend_account: "account_suspended",
    verify_seller: "account_verified", resolve_appeal: "appeal_resolved",
    apply_cooldown: "cooldown_applied", update_trust: "trust_level_up",
  };
  return map[actionType] ?? "system";
}

const ok = (data: unknown) =>
  new Response(JSON.stringify(data), { headers: { ...corsHeaders, "Content-Type": "application/json" } });

const err = (msg: string, status = 500) =>
  new Response(JSON.stringify({ error: msg }), { status, headers: { ...corsHeaders, "Content-Type": "application/json" } });
