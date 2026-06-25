import { serve } from "https://deno.land/std@0.168.0/http/server.ts";
import { createClient } from "https://esm.sh/@supabase/supabase-js@2";

// =============================================================================
// LOGIN RISK EDGE FUNCTION
// Analyzes login attempts: brute force, credential stuffing, impossible travel,
// new location/device, account sharing.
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

    const { user_id, ip_address, device_id, country_code, city, success, failure_reason } = await req.json();

    if (!user_id) {
      return new Response(JSON.stringify({ error: "user_id required" }), {
        status: 400, headers: { ...corsHeaders, "Content-Type": "application/json" }
      });
    }

    // Get recent login history
    const oneHourAgo = new Date(Date.now() - 3_600_000).toISOString();
    const oneDayAgo  = new Date(Date.now() - 86_400_000).toISOString();

    const { data: recentLogs } = await supabase
      .from("login_risk_logs")
      .select("*")
      .eq("user_id", user_id)
      .gte("created_at", oneDayAgo)
      .order("created_at", { ascending: false });

    const logs = recentLogs ?? [];

    // Failed attempts in last hour
    const failedLastHour = logs.filter((l: any) =>
      !l.success && new Date(l.created_at).getTime() > Date.now() - 3_600_000
    ).length;

    // Known devices and countries
    const knownDevices   = new Set(logs.map((l: any) => l.device_id).filter(Boolean));
    const knownCountries = new Set(logs.filter((l: any) => l.success).map((l: any) => l.country_code).filter(Boolean));

    const isNewDevice   = device_id && !knownDevices.has(device_id);
    const isNewLocation = country_code && !knownCountries.has(country_code);

    // Rapid login burst detection (>5 in 1 min)
    const lastMinuteLogs = logs.filter((l: any) =>
      new Date(l.created_at).getTime() > Date.now() - 60_000
    );
    const isRapidBurst = lastMinuteLogs.length >= 5;

    // Credential stuffing: >3 different IPs failing in 5 min
    const fiveMinAgo = Date.now() - 300_000;
    const recentFailed5min = logs.filter((l: any) =>
      !l.success && new Date(l.created_at).getTime() > fiveMinAgo
    );
    const uniqueIps = new Set(recentFailed5min.map((l: any) => l.ip_address).filter(Boolean));
    const isCredentialStuffing = uniqueIps.size >= 3 && recentFailed5min.length > 2;

    // Account sharing: active sessions from 3+ different countries simultaneously
    const activeSessions = logs.filter((l: any) =>
      l.success && new Date(l.created_at).getTime() > Date.now() - 86_400_000
    );
    const activeCountries = new Set(activeSessions.map((l: any) => l.country_code).filter(Boolean));
    const isAccountSharing = activeCountries.size >= 3;

    // Risk scoring
    let riskScore = 0;
    const flags: string[] = [];

    if (failedLastHour >= 7)  { riskScore += 50; flags.push(`BRUTE_FORCE:${failedLastHour}_FAILED`); }
    else if (failedLastHour >= 3) { riskScore += 25; flags.push(`FAILED_LOGINS:${failedLastHour}`); }

    if (isRapidBurst)           { riskScore += 30; flags.push("RAPID_LOGIN_BURST"); }
    if (isCredentialStuffing)   { riskScore += 45; flags.push("CREDENTIAL_STUFFING"); }
    if (isNewDevice)            { riskScore += 10; flags.push("NEW_DEVICE"); }
    if (isNewLocation)          { riskScore += 10; flags.push(`NEW_LOCATION:${country_code}`); }
    if (isAccountSharing)       { riskScore += 35; flags.push(`ACCOUNT_SHARING:${activeCountries.size}_COUNTRIES`); }

    riskScore = Math.min(100, riskScore);

    // Determine action
    let actionTaken = "none";
    if (isCredentialStuffing || riskScore >= 80) actionTaken = "blocked";
    else if (riskScore >= 60)  actionTaken = "admin_review";
    else if (riskScore >= 40)  actionTaken = "temp_restriction";
    else if (riskScore >= 20 || isNewDevice || isNewLocation) actionTaken = "otp_required";

    // Save log
    await supabase.from("login_risk_logs").insert({
      user_id, ip_address, device_id, country_code, city,
      success: success ?? true,
      failure_reason,
      is_new_location: isNewLocation ?? false,
      is_new_device: isNewDevice ?? false,
      failed_attempts_1h: failedLastHour,
      is_credential_stuffing: isCredentialStuffing,
      is_account_sharing: isAccountSharing,
      risk_score: riskScore,
      action_taken: actionTaken
    });

    // Update login_risk_score in trust_scores
    if (riskScore > 0) {
      await supabase.from("trust_scores")
        .upsert({ user_id, account_risk_score: riskScore, updated_at: new Date().toISOString() },
          { onConflict: "user_id" });
    }

    return new Response(JSON.stringify({
      risk_score: riskScore,
      action: actionTaken,
      flags,
      requires_otp: actionTaken === "otp_required" || actionTaken === "temp_restriction",
      is_blocked: actionTaken === "blocked",
      message: getActionMessage(actionTaken)
    }), {
      headers: { ...corsHeaders, "Content-Type": "application/json" }
    });

  } catch (error) {
    return new Response(JSON.stringify({ error: error.message }), {
      status: 500, headers: { ...corsHeaders, "Content-Type": "application/json" }
    });
  }
});

function getActionMessage(action: string): string {
  switch (action) {
    case "otp_required":    return "For your security, please verify your identity with a one-time code.";
    case "temp_restriction": return "Your account has been temporarily restricted due to suspicious login activity.";
    case "admin_review":    return "Your account is under review. Contact support if you believe this is an error.";
    case "blocked":         return "Login blocked due to suspicious activity. Please contact support.";
    default: return "";
  }
}
