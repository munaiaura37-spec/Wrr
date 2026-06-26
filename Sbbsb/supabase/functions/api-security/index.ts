import { serve } from "https://deno.land/std@0.168.0/http/server.ts";
import { createClient } from "https://esm.sh/@supabase/supabase-js@2";

// =============================================================================
// API SECURITY EDGE FUNCTION
// Actions:
//   verify_request  — Validate HMAC-SHA256 signature + timestamp + nonce
//   check_rate_limit — Server-side rate limiting (sliding window)
//   revoke_token    — Add JWT to revocation list
//   is_token_revoked — Check if a JWT is revoked
//   security_events — List security events for a user (admin or own)
//
// Called as middleware by other edge functions for sensitive endpoints.
// =============================================================================

const corsHeaders = {
  "Access-Control-Allow-Origin": "*",
  "Access-Control-Allow-Headers": "authorization, x-client-info, apikey, content-type, x-sellora-signature, x-sellora-timestamp, x-sellora-nonce",
};

// Sliding window config per endpoint
const RATE_LIMIT_CONFIG: Record<string, { count: number; windowMinutes: number }> = {
  "upload":          { count: 5,   windowMinutes: 1  },
  "auth":            { count: 10,  windowMinutes: 1  },
  "search":          { count: 30,  windowMinutes: 1  },
  "moderation":      { count: 20,  windowMinutes: 1  },
  "data_export":     { count: 1,   windowMinutes: 60 },
  "account_delete":  { count: 3,   windowMinutes: 60 },
  "default":         { count: 60,  windowMinutes: 1  },
};

const MAX_REQUEST_AGE_SECONDS = 300; // 5-minute replay window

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

      // ── Verify HMAC-SHA256 request signature ──────────────────────────────
      case "verify_request": {
        const {
          user_id, method, path, body: reqBody = "",
          timestamp, nonce, signature,
          signing_secret
        } = body;

        const errors: string[] = [];

        // 1. Timestamp check (replay window)
        const now = Math.floor(Date.now() / 1000);
        const ts  = parseInt(timestamp ?? "0", 10);
        if (Math.abs(now - ts) > MAX_REQUEST_AGE_SECONDS) {
          errors.push(`Request timestamp too old or future: ${ts} (now: ${now}, max drift: ${MAX_REQUEST_AGE_SECONDS}s)`);
          await logEvent(supabase, user_id, "replay_attack", "high",
            `Request timestamp outside window: ts=${ts} now=${now}`, { path });
        }

        // 2. Nonce uniqueness check (replay prevention)
        if (nonce && !errors.length) {
          const { data: nonceRow } = await supabase
            .from("request_nonces")
            .select("id")
            .eq("nonce", nonce)
            .single();

          if (nonceRow) {
            errors.push("Nonce already used — replay attack detected.");
            await logEvent(supabase, user_id, "replay_attack", "critical",
              `Duplicate nonce detected: ${nonce}`, { path, user_id });
          } else {
            // Store nonce
            await supabase.from("request_nonces").insert({
              nonce, user_id: user_id ?? null, endpoint: path
            });
          }
        }

        // 3. HMAC-SHA256 signature verification
        if (signature && signing_secret && !errors.length) {
          const bodyHash    = await sha256Hex(new TextEncoder().encode(reqBody));
          const message     = `${method}\n${path}\n${timestamp}\n${nonce}\n${bodyHash}`;
          const expected    = await hmacSha256(signing_secret, message);
          const sigMatches  = timingSafeEqual(signature, expected);

          if (!sigMatches) {
            errors.push("Request signature invalid.");
            await logEvent(supabase, user_id, "signature_invalid", "high",
              `HMAC signature mismatch for ${method} ${path}`, { path, user_id });
          }
        }

        if (errors.length > 0) {
          return new Response(JSON.stringify({ valid: false, errors }), {
            status: 401, headers: { ...corsHeaders, "Content-Type": "application/json" }
          });
        }

        return okRes({ valid: true });
      }

      // ── Server-side rate limiting ─────────────────────────────────────────
      case "check_rate_limit": {
        const { user_id, endpoint = "default" } = body;
        if (!user_id) return errRes("user_id required", 400);

        const config = RATE_LIMIT_CONFIG[endpoint] ?? RATE_LIMIT_CONFIG["default"];
        const windowStart = new Date(
          Math.floor(Date.now() / (config.windowMinutes * 60_000)) * config.windowMinutes * 60_000
        ).toISOString();

        // Upsert rate limit counter for this window
        const { data: limitRow, error: limitErr } = await supabase
          .from("api_rate_limits")
          .upsert(
            { user_id, endpoint, window_start: windowStart, request_count: 1, last_request: new Date().toISOString() },
            { onConflict: "user_id,endpoint,window_start" }
          )
          .select()
          .single();

        // If row existed (conflict), increment manually
        let currentCount = 1;
        if (limitErr || !limitRow) {
          const { data: existing } = await supabase
            .from("api_rate_limits")
            .select("request_count")
            .eq("user_id", user_id)
            .eq("endpoint", endpoint)
            .eq("window_start", windowStart)
            .single();

          currentCount = (existing?.request_count ?? 0) + 1;

          await supabase.from("api_rate_limits")
            .update({ request_count: currentCount, last_request: new Date().toISOString() })
            .eq("user_id", user_id)
            .eq("endpoint", endpoint)
            .eq("window_start", windowStart);
        }

        const allowed      = currentCount <= config.count;
        const remaining    = Math.max(0, config.count - currentCount);
        const resetAt      = new Date(new Date(windowStart).getTime() + config.windowMinutes * 60_000).toISOString();

        if (!allowed) {
          await logEvent(supabase, user_id, "rate_limit_exceeded", "medium",
            `Rate limit exceeded on '${endpoint}': ${currentCount}/${config.count} per ${config.windowMinutes}m`);
        }

        return new Response(JSON.stringify({
          allowed,
          limit: config.count, remaining, reset_at: resetAt,
          window_minutes: config.windowMinutes, current_count: currentCount
        }), {
          status: allowed ? 200 : 429,
          headers: {
            ...corsHeaders,
            "Content-Type": "application/json",
            "X-RateLimit-Limit": config.count.toString(),
            "X-RateLimit-Remaining": remaining.toString(),
            "X-RateLimit-Reset": resetAt,
            "Retry-After": allowed ? "0" : (config.windowMinutes * 60).toString(),
          }
        });
      }

      // ── Token revocation ──────────────────────────────────────────────────
      case "revoke_token": {
        const { user_id, token, reason = "logout", expires_at } = body;
        if (!user_id || !token) return errRes("user_id and token required", 400);

        const tokenHash = await sha256HexStr(token);
        const expiresAt = expires_at ?? new Date(Date.now() + 3600_000).toISOString();

        await supabase.from("revoked_tokens").upsert({
          user_id, token_hash: tokenHash, reason, expires_at: expiresAt
        }, { onConflict: "token_hash" });

        await logEvent(supabase, user_id, "token_revoked", "low",
          `Token revoked: reason=${reason}`, { reason });

        return okRes({ revoked: true });
      }

      // ── Token revocation check ────────────────────────────────────────────
      case "is_token_revoked": {
        const { token } = body;
        if (!token) return errRes("token required", 400);

        const tokenHash = await sha256HexStr(token);
        const { data } = await supabase
          .from("revoked_tokens")
          .select("id, reason, revoked_at")
          .eq("token_hash", tokenHash)
          .gt("expires_at", new Date().toISOString())
          .single();

        return okRes({ is_revoked: !!data, reason: data?.reason ?? null, revoked_at: data?.revoked_at ?? null });
      }

      // ── Security events list ──────────────────────────────────────────────
      case "security_events": {
        const { user_id, limit = 50, severity_filter } = body;
        if (!user_id) return errRes("user_id required", 400);

        let query = supabase
          .from("security_events")
          .select("event_type, severity, description, created_at")
          .eq("user_id", user_id)
          .order("created_at", { ascending: false })
          .limit(limit);

        if (severity_filter) query = query.eq("severity", severity_filter);

        const { data } = await query;
        return okRes({ events: data ?? [] });
      }

      // ── Cleanup expired nonces + rate limits (cron) ───────────────────────
      case "cleanup": {
        await supabase.from("request_nonces")
          .delete().lt("expires_at", new Date().toISOString());

        await supabase.from("api_rate_limits")
          .delete().lt("window_start", new Date(Date.now() - 3600_000).toISOString());

        await supabase.from("revoked_tokens")
          .delete().lt("expires_at", new Date().toISOString());

        return okRes({ ok: true, cleaned_at: new Date().toISOString() });
      }

      default:
        return errRes(`Unknown action: ${action}`, 400);
    }
  } catch (e) {
    return new Response(JSON.stringify({ error: (e as Error).message }), {
      status: 500, headers: { ...corsHeaders, "Content-Type": "application/json" }
    });
  }
});

// ── Crypto helpers ────────────────────────────────────────────────────────────

async function hmacSha256(secret: string, message: string): Promise<string> {
  const key = await crypto.subtle.importKey(
    "raw", new TextEncoder().encode(secret),
    { name: "HMAC", hash: "SHA-256" }, false, ["sign"]
  );
  const sig = await crypto.subtle.sign("HMAC", key, new TextEncoder().encode(message));
  return Array.from(new Uint8Array(sig)).map(b => b.toString(16).padStart(2, "0")).join("");
}

async function sha256Hex(data: Uint8Array): Promise<string> {
  const hash = await crypto.subtle.digest("SHA-256", data);
  return Array.from(new Uint8Array(hash)).map(b => b.toString(16).padStart(2, "0")).join("");
}

async function sha256HexStr(s: string): Promise<string> {
  return sha256Hex(new TextEncoder().encode(s));
}

/** Timing-safe string comparison to prevent timing attacks */
function timingSafeEqual(a: string, b: string): boolean {
  if (a.length !== b.length) return false;
  let result = 0;
  for (let i = 0; i < a.length; i++) result |= a.charCodeAt(i) ^ b.charCodeAt(i);
  return result === 0;
}

async function logEvent(
  supabase: any, userId: string | undefined, eventType: string,
  severity: string, description: string, metadata: Record<string, unknown> = {}
) {
  await supabase.from("security_events").insert({
    user_id: userId ?? null, event_type: eventType,
    severity, description, metadata
  });
}

const okRes  = (d: unknown) =>
  new Response(JSON.stringify(d), { headers: { ...corsHeaders, "Content-Type": "application/json" } });
const errRes = (msg: string, s = 500) =>
  new Response(JSON.stringify({ error: msg }), { status: s, headers: { ...corsHeaders, "Content-Type": "application/json" } });
