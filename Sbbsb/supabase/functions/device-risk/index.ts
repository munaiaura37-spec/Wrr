import { serve } from "https://deno.land/std@0.168.0/http/server.ts";
import { createClient } from "https://esm.sh/@supabase/supabase-js@2";

// =============================================================================
// DEVICE RISK EDGE FUNCTION
// Logs device detection events and computes device risk score server-side.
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

    const body = await req.json();
    const {
      user_id, device_id, ip_address, country_code, city,
      latitude, longitude, is_emulator, is_rooted,
      is_vpn, is_proxy, is_tor, is_new_device
    } = body;

    if (!user_id || !device_id) {
      return new Response(JSON.stringify({ error: "user_id and device_id required" }), {
        status: 400, headers: { ...corsHeaders, "Content-Type": "application/json" }
      });
    }

    // Count accounts on this device
    const { count: deviceAccountCount } = await supabase
      .from("device_risk_logs")
      .select("user_id", { count: "exact" })
      .eq("device_id", device_id)
      .neq("user_id", user_id);

    const accountsOnDevice = 1 + (deviceAccountCount ?? 0);

    // Get last known location for impossible travel detection
    const { data: lastLog } = await supabase
      .from("device_risk_logs")
      .select("country_code,city,latitude,longitude,created_at")
      .eq("user_id", user_id)
      .order("created_at", { ascending: false })
      .limit(1)
      .single();

    // Impossible travel detection
    let impossibleTravel = false;
    let travelSpeedKmh: number | null = null;

    if (lastLog && latitude && longitude && lastLog.latitude && lastLog.longitude) {
      const dist = haversineKm(lastLog.latitude, lastLog.longitude, latitude, longitude);
      const intervalMs = Date.now() - new Date(lastLog.created_at).getTime();
      const intervalHours = intervalMs / 3_600_000;
      if (intervalHours > 0) {
        travelSpeedKmh = dist / intervalHours;
        // Over 800 km/h = impossible travel
        if (travelSpeedKmh > 800 && lastLog.country_code !== country_code) {
          impossibleTravel = true;
        }
      }
    }

    // Compute risk score
    let riskScore = 0;
    const flags: string[] = [];

    if (is_emulator)       { riskScore += 40; flags.push("EMULATOR_DETECTED"); }
    if (is_rooted)         { riskScore += 20; flags.push("ROOTED_DEVICE"); }
    if (is_vpn)            { riskScore += 15; flags.push("VPN_ACTIVE"); }
    if (is_proxy)          { riskScore += 20; flags.push("PROXY_DETECTED"); }
    if (is_tor)            { riskScore += 30; flags.push("TOR_EXIT_NODE"); }
    if (is_new_device)     { riskScore += 5;  flags.push("NEW_DEVICE_LOGIN"); }
    if (impossibleTravel)  { riskScore += 35; flags.push(`IMPOSSIBLE_TRAVEL:${lastLog?.country_code}->${country_code}@${Math.round(travelSpeedKmh ?? 0)}kmh`); }

    if (accountsOnDevice > 1) {
      const penalty = Math.min(30, (accountsOnDevice - 1) * 10);
      riskScore += penalty;
      flags.push(`MULTI_ACCOUNT_DEVICE:${accountsOnDevice}`);
    }

    riskScore = Math.min(100, riskScore);

    // Save log
    const { data: insertedLog, error: insertError } = await supabase
      .from("device_risk_logs")
      .insert({
        user_id, device_id, ip_address, country_code, city,
        latitude, longitude,
        is_vpn: is_vpn ?? false,
        is_proxy: is_proxy ?? false,
        is_tor: is_tor ?? false,
        is_emulator: is_emulator ?? false,
        is_rooted: is_rooted ?? false,
        is_new_device: is_new_device ?? false,
        accounts_on_device: accountsOnDevice,
        impossible_travel: impossibleTravel,
        travel_speed_kmh: travelSpeedKmh,
        risk_score: riskScore,
        risk_flags: flags
      })
      .select()
      .single();

    // Update device_risk_score in trust_scores
    if (riskScore > 0) {
      const { data: current } = await supabase
        .from("trust_scores")
        .select("device_risk_score")
        .eq("user_id", user_id)
        .single();

      const newDeviceScore = Math.max(current?.device_risk_score ?? 0, riskScore);
      await supabase.from("trust_scores")
        .upsert({ user_id, device_risk_score: newDeviceScore, updated_at: new Date().toISOString() },
          { onConflict: "user_id" });
    }

    const response = {
      log_id: insertedLog?.id,
      risk_score: riskScore,
      flags,
      impossible_travel: impossibleTravel,
      travel_speed_kmh: travelSpeedKmh,
      accounts_on_device: accountsOnDevice,
      requires_otp: riskScore >= 40 || is_new_device || impossibleTravel,
      requires_admin_review: riskScore >= 70 || is_emulator || is_tor
    };

    return new Response(JSON.stringify(response), {
      headers: { ...corsHeaders, "Content-Type": "application/json" }
    });

  } catch (error) {
    return new Response(JSON.stringify({ error: error.message }), {
      status: 500, headers: { ...corsHeaders, "Content-Type": "application/json" }
    });
  }
});

function haversineKm(lat1: number, lon1: number, lat2: number, lon2: number): number {
  const R = 6371;
  const dLat = toRad(lat2 - lat1);
  const dLon = toRad(lon2 - lon1);
  const a = Math.sin(dLat / 2) ** 2 +
    Math.cos(toRad(lat1)) * Math.cos(toRad(lat2)) * Math.sin(dLon / 2) ** 2;
  return R * 2 * Math.atan2(Math.sqrt(a), Math.sqrt(1 - a));
}

function toRad(deg: number) { return deg * Math.PI / 180; }
