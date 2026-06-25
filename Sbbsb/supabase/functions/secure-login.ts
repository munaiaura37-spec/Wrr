// ============================================================================
-- SELLORA SUPABASE EDGE FUNCTION: secure-login
-- Path: /supabase/functions/secure-login/index.ts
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
        JSON.stringify({ error: "Missing required login parameters" }),
        { status: 400, headers: { ...corsHeaders, "Content-Type": "application/json" } }
      )
    }

    // 1. Authenticate with Supabase Auth
    const { data: authSession, error: authError } = await supabaseClient.auth.signInWithPassword({
      email,
      password
    })

    if (authError) {
      // Log login failure
      await supabaseClient.from('auth_events').insert({
        email,
        event_type: 'login_failed',
        ip_hash,
        device_fingerprint_hash: device_fingerprint,
        metadata: { error: authError.message }
      })

      return new Response(
        JSON.stringify({ error: "Invalid email or password" }),
        { status: 401, headers: { ...corsHeaders, "Content-Type": "application/json" } }
      )
    }

    const userId = authSession.user.id

    // 2. Device Fingerprint Integrity Checks
    const { data: deviceData, error: deviceError } = await supabaseClient
      .from('auth_devices')
      .select('*')
      .eq('user_id', userId)
      .eq('device_fingerprint_hash', device_fingerprint)
      .single()

    let verificationRequired = false

    if (!deviceData) {
      // 3. New device detected!
      verificationRequired = true
      
      // Register device as untrusted initially, requiring OTP
      await supabaseClient.from('auth_devices').insert({
        user_id: userId,
        device_fingerprint_hash: device_fingerprint,
        platform: platform || 'android',
        first_seen_ip_hash: ip_hash,
        last_seen_ip_hash: ip_hash,
        trusted: false,
        verification_required: true
      })

      // Audit Log
      await supabaseClient.from('auth_events').insert({
        user_id: userId,
        email,
        event_type: 'new_device_detected',
        ip_hash,
        device_fingerprint_hash: device_fingerprint,
        metadata: { message: "Login from new device initiated OTP prompt" }
      })

      // Send OTP to user's registered email (can be generated using random sequence)
      await supabaseClient.auth.admin.inviteUserByEmail(email, {
        data: { verification_device_fingerprint: device_fingerprint }
      })

    } else if (deviceData.verification_required || !deviceData.trusted) {
      // Device exists but is not marked trusted
      verificationRequired = true
    }

    if (verificationRequired) {
      return new Response(
        JSON.stringify({ 
          verification_required: true,
          user_id: userId,
          email: email,
          message: "A verification OTP has been triggered as this is an unrecognized device." 
        }),
        { status: 200, headers: { ...corsHeaders, "Content-Type": "application/json" } }
      )
    }

    // Standard Login Success (Trusted Device)
    await supabaseClient.from('auth_events').insert({
      user_id: userId,
      email,
      event_type: 'login_success',
      ip_hash,
      device_fingerprint_hash: device_fingerprint,
      metadata: { device_id: deviceData.id }
    })

    return new Response(
      JSON.stringify({
        success: true,
        session: authSession,
        user: authSession.user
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
