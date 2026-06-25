import { serve } from "https://deno.land/std@0.168.0/http/server.ts";
import { createClient } from "https://esm.sh/@supabase/supabase-js@2";

// =============================================================================
// TRUST ENGINE EDGE FUNCTION
// Recalculates comprehensive risk scores for a user.
// Called by: mobile app, scheduled cron, admin panel.
// =============================================================================

const corsHeaders = {
  "Access-Control-Allow-Origin": "*",
  "Access-Control-Allow-Headers": "authorization, x-client-info, apikey, content-type",
};

serve(async (req) => {
  if (req.method === "OPTIONS") return new Response("ok", { headers: corsHeaders });

  try {
    const supabase = createClient(
      Deno.env.get("SUPABASE_URL")!,
      Deno.env.get("SUPABASE_SERVICE_ROLE_KEY")!
    );

    const { user_id, action } = await req.json();

    if (!user_id) {
      return new Response(JSON.stringify({ error: "user_id required" }), {
        status: 400, headers: { ...corsHeaders, "Content-Type": "application/json" }
      });
    }

    switch (action) {
      case "recalculate": {
        const scores = await recalculateTrustScores(supabase, user_id);
        return new Response(JSON.stringify(scores), {
          headers: { ...corsHeaders, "Content-Type": "application/json" }
        });
      }
      case "get": {
        const { data } = await supabase
          .from("trust_scores")
          .select("*")
          .eq("user_id", user_id)
          .single();
        return new Response(JSON.stringify(data), {
          headers: { ...corsHeaders, "Content-Type": "application/json" }
        });
      }
      default:
        return new Response(JSON.stringify({ error: "unknown action" }), {
          status: 400, headers: { ...corsHeaders, "Content-Type": "application/json" }
        });
    }
  } catch (error) {
    return new Response(JSON.stringify({ error: error.message }), {
      status: 500, headers: { ...corsHeaders, "Content-Type": "application/json" }
    });
  }
});

async function recalculateTrustScores(supabase: any, userId: string) {
  // Gather all risk signals in parallel
  const [deviceLogs, loginLogs, listingLogs, reviewLogs, sellerLevel] = await Promise.all([
    supabase.from("device_risk_logs").select("risk_score,is_emulator,is_tor,impossible_travel")
      .eq("user_id", userId).order("created_at", { ascending: false }).limit(10),
    supabase.from("login_risk_logs").select("risk_score,success,is_credential_stuffing")
      .eq("user_id", userId).order("created_at", { ascending: false }).limit(20),
    supabase.from("listing_risk_logs").select("final_risk_score,decision")
      .eq("seller_id", userId).order("created_at", { ascending: false }).limit(30),
    supabase.from("review_risk_logs").select("risk_score,fake_review_detected")
      .eq("reviewer_id", userId).order("created_at", { ascending: false }).limit(20),
    supabase.from("seller_trust_levels").select("*").eq("seller_id", userId).single(),
  ]);

  // Compute individual scores
  const deviceScore  = computeAvgScore(deviceLogs.data ?? [], "risk_score");
  const loginScore   = computeAvgScore(loginLogs.data ?? [], "risk_score");
  const listingScore = computeAvgScore(listingLogs.data ?? [], "final_risk_score");
  const reviewScore  = computeAvgScore(reviewLogs.data ?? [], "risk_score");

  // Seller risk from rejected listings
  const rejectedCount  = (listingLogs.data ?? []).filter((l: any) => l.decision === "rejected").length;
  const sellerRiskScore = Math.min(100, rejectedCount * 15);

  // Account risk = weighted composite
  const accountRisk = Math.round(
    deviceScore  * 0.20 +
    loginScore   * 0.20 +
    listingScore * 0.25 +
    reviewScore  * 0.15 +
    sellerRiskScore * 0.20
  );

  const trustLevel = sellerLevel.data?.trust_level ?? 1;
  const isVerified = sellerLevel.data?.is_verified ?? false;
  const totalViolations = (sellerLevel.data?.violation_count ?? 0);

  const ageDays = await getAccountAgeDays(supabase, userId);
  const ageBenefit = Math.min(10, Math.floor(ageDays / 30));
  const verifyBenefit = isVerified ? 10 : 0;
  const violationPenalty = Math.min(40, totalViolations * 8);

  const trustScore = Math.max(0, Math.min(100,
    100 - accountRisk + ageBenefit + verifyBenefit - violationPenalty
  ));

  const overallRisk = Math.min(100, accountRisk + Math.floor(violationPenalty / 2));

  const updatedScore = {
    user_id: userId,
    trust_score: trustScore,
    account_risk_score: accountRisk,
    seller_risk_score: sellerRiskScore,
    buyer_risk_score: 0,
    listing_risk_score: listingScore,
    review_risk_score: reviewScore,
    device_risk_score: deviceScore,
    overall_risk_score: overallRisk,
    trust_level: trustLevel,
    is_flagged: overallRisk >= 50,
    is_suspended: overallRisk >= 75,
    is_banned: overallRisk >= 90 && totalViolations >= 5,
    updated_at: new Date().toISOString()
  };

  await supabase.from("trust_scores").upsert(updatedScore, { onConflict: "user_id" });

  // Audit log
  await supabase.from("audit_logs").insert({
    actor_id: userId,
    actor_type: "system",
    action: "trust_score_recalculated",
    target_type: "user",
    target_id: userId,
    metadata: { trust_score: trustScore, overall_risk: overallRisk }
  });

  return updatedScore;
}

function computeAvgScore(rows: any[], field: string): number {
  if (rows.length === 0) return 0;
  const sum = rows.reduce((acc: number, row: any) => acc + (row[field] ?? 0), 0);
  return Math.round(sum / rows.length);
}

async function getAccountAgeDays(supabase: any, userId: string): Promise<number> {
  const { data } = await supabase.auth.admin.getUserById(userId);
  if (!data?.user?.created_at) return 0;
  const created = new Date(data.user.created_at).getTime();
  return Math.floor((Date.now() - created) / 86_400_000);
}
