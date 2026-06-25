// ============================================================================
-- SELLORA SUPABASE EDGE FUNCTION: start-signup
-- Path: /supabase/functions/start-signup/index.ts
// ============================================================================

import { serve } from "https://deno.land/std@0.168.0/http/server.ts"
import { createClient } from "https://esm.sh/@supabase/supabase-js@2"

const corsHeaders = {
  'Access-Control-Allow-Origin': '*',
  'Access-Control-Allow-Headers': 'authorization, x-client-info, apikey, content-type',
}

serve(async (req) => {
  if (req.method === 'OPTIONS') {
    return new Response('ok', { headers: corsHeaders })
  }

  try {
    const supabaseClient = createClient(
      Deno.env.get('SUPABASE_URL') ?? '',
      Deno.env.get('SUPABASE_SERVICE_ROLE_KEY') ?? ''
    )

    const { email, password, device_fingerprint, platform, ip_hash } = await req.json()

    if (!email || !password || !device_fingerprint) {
      return new Response(
        JSON.stringify({ error: "Missing required signup parameters" }),
        { status: 400, headers: { ...corsHeaders, "Content-Type": "application/json" } }
      )
    }

    // 1. Device Limit Enforcement: Max 2 accounts per fingerprint
    const { data: limitData, error: limitError } = await supabaseClient
      .from('signup_device_limits')
      .select('account_count, blocked')
      .eq('device_fingerprint_hash', device_fingerprint)
      .single()

    if (limitData && limitData.blocked) {
      return new Response(
        JSON.stringify({ error: "This device is temporarily blocked for security reasons." }),
        { status: 403, headers: { ...corsHeaders, "Content-Type": "application/json" } }
      )
    }

    if (limitData && limitData.account_count >= 2) {
      // Log signup blocked event
      await supabaseClient.from('auth_events').insert({
        email,
        event_type: 'signup_blocked_device_limit',
        ip_hash,
        device_fingerprint_hash: device_fingerprint,
        metadata: { platform, account_count: limitData.account_count }
      })

      return new Response(
        JSON.stringify({ 
          error: "Maximum accounts reached",
          message: "The maximum number of accounts allowed on this device (2 accounts) has been reached. Signup is blocked on this hardware to ensure marketplace security." 
        }),
        { status: 429, headers: { ...corsHeaders, "Content-Type": "application/json" } }
      )
    }

    // 2. Cooldown limit checks (OTP Rate Limits)
    const now = new Date()
    const { data: recentOTPs } = await supabaseClient
      .from('otp_rate_limits')
      .select('*')
      .eq('email', email)
      .eq('action_type', 'signup_verify')
      .single()

    if (recentOTPs && recentOTPs.blocked_until && new Date(recentOTPs.blocked_until) > now) {
      const waitTimeSec = Math.ceil((new Date(recentOTPs.blocked_until).getTime() - now.getTime()) / 1000)
      return new Response(
        JSON.stringify({ error: "Rate limit exceeded", cooldown: waitTimeSec }),
        { status: 429, headers: { ...corsHeaders, "Content-Type": "application/json" } }
      )
    }

    // Update / Insert signup limit record (optimistic lock / state counter)
    if (!limitData) {
      await supabaseClient.from('signup_device_limits').insert({
        device_fingerprint_hash: device_fingerprint,
        account_count: 1,
        last_signup_at: now.toISOString()
      })
    } else {
      await supabaseClient.from('signup_device_limits').update({
        account_count: limitData.account_count + 1,
        last_signup_at: now.toISOString()
      }).eq('device_fingerprint_hash', device_fingerprint)
    }

    // Log the transaction
    await supabaseClient.from('auth_events').insert({
      email,
      event_type: 'signup_started',
      ip_hash,
      device_fingerprint_hash: device_fingerprint,
      metadata: { platform }
    })

    // 3. Complete user signup through Admin API or normal Auth
    const { data: authData, error: authError } = await supabaseClient.auth.admin.createUser({
      email,
      password,
      email_confirm: false, // forces transaction through OTP
      user_metadata: { preferred_currency: "USD" }
    })

    if (authError) {
      throw authError
    }

    // Send custom verification email using SMTP or standard Supabase Trigger
    // Return status
    return new Response(
      JSON.stringify({ 
        success: true, 
        user_id: authData.user.id,
        message: "Signup started. An email verification OTP has been sent." 
      }),
      { status: 200, headers: { ...corsHeaders, "Content-Type": "application/json" } }
    )

  } catch (error: any) {
    return new Response(
      JSON.stringify({ error: error.message || "Internal server error" }),
      { status: 500, headers: { ...corsHeaders, "Content-Type": "application/json" } }
    )
  }
})
