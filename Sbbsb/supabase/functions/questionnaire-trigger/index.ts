import { serve } from "https://deno.land/std@0.168.0/http/server.ts";
import { createClient } from "https://esm.sh/@supabase/supabase-js@2";

// =============================================================================
// QUESTIONNAIRE TRIGGER EDGE FUNCTION
// Evaluates smart trigger conditions for a user and returns the questionnaire
// that should be shown next (if any). Respects cooldowns, snooze, and UX rules.
// =============================================================================

const corsHeaders = {
  "Access-Control-Allow-Origin": "*",
  "Access-Control-Allow-Headers": "authorization, x-client-info, apikey, content-type",
};

// Trigger evaluation order (highest priority first)
const TRIGGER_PRIORITY = [
  "first_purchase",
  "first_sale",
  "first_listing",
  "multiple_transactions",
  "days_usage_7",
  "days_usage_30",
  "days_usage_90",
  "account_milestone",
  "session_count",
];

serve(async (req) => {
  if (req.method === "OPTIONS") return new Response("ok", { headers: corsHeaders });

  try {
    const supabase = createClient(
      Deno.env.get("SUPABASE_URL")!,
      Deno.env.get("SUPABASE_SERVICE_ROLE_KEY")!
    );

    const {
      user_id, user_type, action,
      account_age_days, trust_score, seller_level,
      purchase_count, listing_count, sale_count, session_count
    } = await req.json();

    if (action === "evaluate") {
      const result = await evaluateTriggers(supabase, {
        userId: user_id, userType: user_type ?? "all",
        accountAgeDays: account_age_days ?? 0,
        trustScore: trust_score ?? 50,
        sellerLevel: seller_level ?? 1,
        purchaseCount: purchase_count ?? 0,
        listingCount: listing_count ?? 0,
        saleCount: sale_count ?? 0,
        sessionCount: session_count ?? 0,
      });

      return new Response(JSON.stringify(result), {
        headers: { ...corsHeaders, "Content-Type": "application/json" }
      });
    }

    if (action === "mark_shown") {
      await markShown(supabase, user_id, req);
      return new Response(JSON.stringify({ ok: true }), {
        headers: { ...corsHeaders, "Content-Type": "application/json" }
      });
    }

    return new Response(JSON.stringify({ error: "unknown action" }), {
      status: 400, headers: { ...corsHeaders, "Content-Type": "application/json" }
    });

  } catch (error) {
    return new Response(JSON.stringify({ error: error.message }), {
      status: 500, headers: { ...corsHeaders, "Content-Type": "application/json" }
    });
  }
});

interface TriggerContext {
  userId: string; userType: string;
  accountAgeDays: number; trustScore: number; sellerLevel: number;
  purchaseCount: number; listingCount: number; saleCount: number; sessionCount: number;
}

async function evaluateTriggers(supabase: any, ctx: TriggerContext) {
  const { userId, userType, accountAgeDays, purchaseCount, listingCount, saleCount, sessionCount } = ctx;

  // Determine which triggers are eligible
  const eligible: string[] = [];
  if (purchaseCount === 1)                     eligible.push("first_purchase");
  if (listingCount === 1)                      eligible.push("first_listing");
  if (saleCount === 1)                         eligible.push("first_sale");
  if (purchaseCount + saleCount > 5)           eligible.push("multiple_transactions");
  if (accountAgeDays >= 90)                    eligible.push("days_usage_90");
  if (accountAgeDays >= 30)                    eligible.push("days_usage_30");
  if (accountAgeDays >= 7)                     eligible.push("days_usage_7");
  if (sessionCount >= 50 || ctx.sellerLevel >= 3) eligible.push("account_milestone");
  if (sessionCount >= 10)                      eligible.push("session_count");

  if (eligible.length === 0) return null;

  // Get completed questionnaire IDs for this user
  const { data: completedStates } = await supabase
    .from("questionnaire_user_state")
    .select("questionnaire_id")
    .eq("user_id", userId)
    .eq("status", "completed");

  const completedIds = new Set((completedStates ?? []).map((s: any) => s.questionnaire_id));

  // Get snoozed states
  const { data: snoozedStates } = await supabase
    .from("questionnaire_user_state")
    .select("questionnaire_id, snoozed_until, snooze_count")
    .eq("user_id", userId)
    .eq("status", "snoozed");

  const snoozedMap = new Map((snoozedStates ?? []).map((s: any) => [s.questionnaire_id, s]));

  // Evaluate in priority order
  for (const trigger of TRIGGER_PRIORITY) {
    if (!eligible.includes(trigger)) continue;

    // Find active questionnaire for this trigger
    const { data: templates } = await supabase
      .from("questionnaire_templates")
      .select("*")
      .eq("trigger_type", trigger)
      .eq("is_active", true)
      .in("user_type", [userType, "all"])
      .order("created_at", { ascending: false })
      .limit(1);

    const template = templates?.[0];
    if (!template) continue;

    if (completedIds.has(template.id)) continue;

    // Check snooze
    const snoozedState = snoozedMap.get(template.id);
    if (snoozedState) {
      if (snoozedState.snooze_count >= 3) continue;
      const snoozedUntil = new Date(snoozedState.snoozed_until).getTime();
      if (Date.now() < snoozedUntil) continue;
    }

    // Check global cooldown (last completed questionnaire for this user)
    const { data: lastCompleted } = await supabase
      .from("questionnaire_user_state")
      .select("completed_at, questionnaire_id")
      .eq("user_id", userId)
      .eq("status", "completed")
      .order("completed_at", { ascending: false })
      .limit(1)
      .single();

    if (lastCompleted?.completed_at) {
      const cooldownMs = (template.cooldown_days ?? 30) * 86_400_000;
      const timeSinceCompleted = Date.now() - new Date(lastCompleted.completed_at).getTime();
      if (timeSinceCompleted < cooldownMs && lastCompleted.questionnaire_id !== template.id) {
        continue;
      }
    }

    // Upsert user state as "pending" if not exists
    await supabase.from("questionnaire_user_state").upsert({
      user_id: userId,
      questionnaire_id: template.id,
      trigger_type: trigger,
      status: "pending",
    }, { onConflict: "user_id,questionnaire_id", ignoreDuplicates: true });

    return template;
  }

  return null;
}

async function markShown(supabase: any, userId: string, req: Request) {
  const { questionnaire_id } = await req.json();
  await supabase.from("questionnaire_user_state").upsert({
    user_id: userId,
    questionnaire_id,
    status: "shown",
    shown_at: new Date().toISOString(),
  }, { onConflict: "user_id,questionnaire_id" });
}
