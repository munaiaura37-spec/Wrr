import { serve } from "https://deno.land/std@0.168.0/http/server.ts";
import { createClient } from "https://esm.sh/@supabase/supabase-js@2";

// =============================================================================
// FEATURE FLAGS EDGE FUNCTION
// Admin-facing: create, update, enable/disable flags, manage user overrides.
// Mobile app reads flags directly from the `feature_flags` table via REST.
// This function handles admin mutations + rollout evaluation.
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
    const { action } = body;

    switch (action) {

      // List all flags
      case "list": {
        const { data } = await supabase.from("feature_flags").select("*").order("flag_key");
        return json(data ?? []);
      }

      // Create or update a flag (admin)
      case "upsert": {
        const { flag_key, display_name, description, is_enabled,
                rollout_percentage, target_user_types, target_trust_levels, config_json } = body;
        if (!flag_key) return error("flag_key required", 400);
        const { data, error: err } = await supabase.from("feature_flags").upsert({
          flag_key, display_name, description,
          is_enabled: is_enabled ?? false,
          rollout_percentage: rollout_percentage ?? 0,
          target_user_types: target_user_types ?? [],
          target_trust_levels: target_trust_levels ?? [],
          config_json: config_json ?? {},
          updated_at: new Date().toISOString()
        }, { onConflict: "flag_key" }).select().single();
        if (err) throw new Error(err.message);
        return json(data);
      }

      // Toggle enable/disable
      case "toggle": {
        const { flag_key, is_enabled } = body;
        if (!flag_key) return error("flag_key required", 400);
        const { data } = await supabase.from("feature_flags")
          .update({ is_enabled, updated_at: new Date().toISOString() })
          .eq("flag_key", flag_key).select().single();
        return json(data);
      }

      // Set rollout percentage
      case "set_rollout": {
        const { flag_key, rollout_percentage } = body;
        if (!flag_key || rollout_percentage == null) return error("flag_key and rollout_percentage required", 400);
        const pct = Math.max(0, Math.min(100, rollout_percentage));
        const { data } = await supabase.from("feature_flags")
          .update({ rollout_percentage: pct, updated_at: new Date().toISOString() })
          .eq("flag_key", flag_key).select().single();
        return json(data);
      }

      // Override flag for specific user
      case "override_user": {
        const { flag_key, user_id, is_enabled: ue, override_reason, config_json: cfg } = body;
        if (!flag_key || !user_id) return error("flag_key and user_id required", 400);
        const { data } = await supabase.from("user_feature_flags").upsert({
          flag_key, user_id, is_enabled: ue,
          override_reason: override_reason ?? null,
          config_json: cfg ?? {}
        }, { onConflict: "user_id,flag_key" }).select().single();
        return json(data);
      }

      // Evaluate flags for a user (returns effective flags)
      case "evaluate": {
        const { user_id, user_type = "buyer", trust_level = 1 } = body;
        if (!user_id) return error("user_id required", 400);

        const [{ data: flags }, { data: overrides }] = await Promise.all([
          supabase.from("feature_flags").select("*").eq("is_enabled", true),
          supabase.from("user_feature_flags").select("*").eq("user_id", user_id),
        ]);

        const overrideMap = new Map((overrides ?? []).map((o: any) => [o.flag_key, o]));

        const effective = (flags ?? []).map((flag: any) => {
          const ov = overrideMap.get(flag.flag_key);
          if (ov) return { flag_key: flag.flag_key, is_enabled: ov.is_enabled, config: ov.config_json, source: "user_override" };

          // Rollout check (deterministic hash)
          let enabled = flag.is_enabled;
          if (enabled && flag.rollout_percentage < 100) {
            const hash = simpleHash(user_id) % 100;
            enabled = hash < flag.rollout_percentage;
          }
          if (enabled && flag.target_user_types?.length && !flag.target_user_types.includes(user_type) && !flag.target_user_types.includes("all")) enabled = false;
          if (enabled && flag.target_trust_levels?.length && !flag.target_trust_levels.includes(trust_level)) enabled = false;

          return { flag_key: flag.flag_key, is_enabled: enabled, config: flag.config_json, source: "global" };
        });

        return json({ user_id, flags: effective });
      }

      // Delete a flag
      case "delete": {
        const { flag_key } = body;
        if (!flag_key) return error("flag_key required", 400);
        await supabase.from("feature_flags").delete().eq("flag_key", flag_key);
        return json({ ok: true });
      }

      default:
        return error(`Unknown action: ${action}`, 400);
    }
  } catch (err) {
    return new Response(JSON.stringify({ error: (err as Error).message }), {
      status: 500, headers: { ...corsHeaders, "Content-Type": "application/json" }
    });
  }
});

function json(data: unknown): Response {
  return new Response(JSON.stringify(data), {
    headers: { ...corsHeaders, "Content-Type": "application/json" }
  });
}

function error(msg: string, status = 500): Response {
  return new Response(JSON.stringify({ error: msg }), {
    status, headers: { ...corsHeaders, "Content-Type": "application/json" }
  });
}

function simpleHash(s: string): number {
  let h = 0;
  for (let i = 0; i < s.length; i++) h = (Math.imul(31, h) + s.charCodeAt(i)) | 0;
  return Math.abs(h);
}
