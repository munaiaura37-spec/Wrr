// ============================================================================
// SELLORA EDGE FUNCTION: manage-ai-keys
// POST /functions/v1/manage-ai-keys
// Actions: save | list | delete | test
// API keys are encrypted with pgcrypto before storage.
// The encryption passphrase is stored as Supabase secret: AI_KEY_ENCRYPTION_SECRET
//
// Free-tier default models per provider:
//   gemini   → gemini-1.5-flash
//   groq     → llama-3.1-8b-instant
//   openai   → gpt-4o-mini
//   deepseek → deepseek-chat
// ============================================================================

import { serve } from "https://deno.land/std@0.168.0/http/server.ts"
import { createClient } from "https://esm.sh/@supabase/supabase-js@2"

const corsHeaders = {
  "Access-Control-Allow-Origin": "*",
  "Access-Control-Allow-Headers": "authorization, x-client-info, apikey, content-type",
}

const DEFAULT_MODELS: Record<string, string> = {
  gemini:   "gemini-1.5-flash",
  openai:   "gpt-4o-mini",
  groq:     "llama-3.1-8b-instant",
  deepseek: "deepseek-chat",
}

const PROVIDERS = ["gemini", "openai", "groq", "deepseek"]

serve(async (req) => {
  if (req.method === "OPTIONS") return new Response("ok", { headers: corsHeaders })

  try {
    const authHeader = req.headers.get("Authorization")
    if (!authHeader) return err(401, "Missing authorization header")

    const encryptionSecret = Deno.env.get("AI_KEY_ENCRYPTION_SECRET")
    if (!encryptionSecret) return err(500, "Server encryption key not configured")

    const supabase = createClient(
      Deno.env.get("SUPABASE_URL")!,
      Deno.env.get("SUPABASE_SERVICE_ROLE_KEY")!
    )

    const { data: { user }, error: authErr } = await createClient(
      Deno.env.get("SUPABASE_URL")!,
      Deno.env.get("SUPABASE_ANON_KEY")!,
      { global: { headers: { Authorization: authHeader } } }
    ).auth.getUser()
    if (authErr || !user) return err(401, "Unauthorized")

    const body = await req.json()
    const { action, provider, api_key, label, key_id } = body

    if (!action) return err(400, "action is required")

    // ── LIST ──────────────────────────────────────────────────────────────────
    if (action === "list") {
      const { data, error } = await supabase
        .from("seller_ai_keys")
        .select("id, provider, label, is_active, is_verified, test_status, last_tested_at, created_at")
        .eq("seller_id", user.id)
        .order("created_at", { ascending: false })
      if (error) return err(500, error.message)
      return ok({ keys: data })
    }

    // ── SAVE ──────────────────────────────────────────────────────────────────
    if (action === "save") {
      if (!provider || !api_key) return err(400, "provider and api_key are required")
      if (!PROVIDERS.includes(provider)) return err(400, `Invalid provider. Choose from: ${PROVIDERS.join(", ")}`)
      if (!api_key.trim()) return err(400, "api_key cannot be empty")

      // Encrypt the key using pgcrypto pgp_sym_encrypt via raw SQL
      const { data: encResult, error: encErr } = await supabase
        .rpc("pgp_sym_encrypt_text", { plaintext: api_key, password: encryptionSecret })
        .single()

      // If the RPC doesn't exist, use the raw SQL approach
      let encryptedKey: string
      if (encErr) {
        // Fallback: use raw SQL via supabase
        const { data: raw, error: rawErr } = await supabase
          .from("_encryption_helper")
          .select("*")
          .limit(0) // we just need a query pathway

        // Direct SQL approach
        const res = await supabase.rpc("encrypt_text", {
          p_text: api_key,
          p_secret: encryptionSecret
        })
        if (res.error) {
          // Last resort: use built-in encode + encrypt if available
          // Store as base64(AES-256-CBC) via Deno
          const encoder = new TextEncoder()
          const keyData = encoder.encode(encryptionSecret.padEnd(32, "0").slice(0, 32))
          const iv = crypto.getRandomValues(new Uint8Array(16))
          const cryptoKey = await crypto.subtle.importKey("raw", keyData, { name: "AES-CBC" }, false, ["encrypt"])
          const encrypted = await crypto.subtle.encrypt({ name: "AES-CBC", iv }, cryptoKey, encoder.encode(api_key))
          const combined = new Uint8Array(iv.length + encrypted.byteLength)
          combined.set(iv, 0)
          combined.set(new Uint8Array(encrypted), iv.length)
          encryptedKey = btoa(String.fromCharCode(...combined))
        } else {
          encryptedKey = res.data
        }
      } else {
        encryptedKey = encResult as string
      }

      const keyLabel = label || `${provider} key`
      const { data, error } = await supabase
        .from("seller_ai_keys")
        .upsert({
          seller_id: user.id,
          provider,
          encrypted_key: encryptedKey,
          label: keyLabel,
          is_active: true,
          is_verified: false,
          test_status: "untested",
          updated_at: new Date().toISOString(),
        }, { onConflict: "seller_id,provider,label" })
        .select("id, provider, label, is_active, test_status, created_at")
        .single()
      if (error) return err(500, error.message)

      return ok({ key: data, message: "API key saved successfully. Run test to verify it works." })
    }

    // ── DELETE ────────────────────────────────────────────────────────────────
    if (action === "delete") {
      if (!key_id) return err(400, "key_id is required")

      const { error } = await supabase
        .from("seller_ai_keys")
        .delete()
        .eq("id", key_id)
        .eq("seller_id", user.id)
      if (error) return err(500, error.message)

      return ok({ message: "API key deleted" })
    }

    // ── TEST ──────────────────────────────────────────────────────────────────
    if (action === "test") {
      if (!key_id && !provider) return err(400, "key_id or provider required")

      const query = supabase
        .from("seller_ai_keys")
        .select("id, provider, encrypted_key")
        .eq("seller_id", user.id)
        .eq("is_active", true)

      if (key_id) query.eq("id", key_id)
      else query.eq("provider", provider)

      const { data: keyRow, error: keyErr } = await query.single()
      if (keyErr || !keyRow) return err(404, "API key not found")

      // Decrypt the key
      let decryptedKey: string
      try {
        const encoded = keyRow.encrypted_key
        // Attempt Deno Web Crypto decrypt (matches how we encrypted above)
        const decoder = new TextDecoder()
        const enc = Deno.env.get("AI_KEY_ENCRYPTION_SECRET")!
        const keyData = new TextEncoder().encode(enc.padEnd(32, "0").slice(0, 32))
        const combined = Uint8Array.from(atob(encoded), c => c.charCodeAt(0))
        const iv = combined.slice(0, 16)
        const ciphertext = combined.slice(16)
        const cryptoKey = await crypto.subtle.importKey("raw", keyData, { name: "AES-CBC" }, false, ["decrypt"])
        const decrypted = await crypto.subtle.decrypt({ name: "AES-CBC", iv }, cryptoKey, ciphertext)
        decryptedKey = decoder.decode(decrypted)
      } catch {
        // If decryption fails it might be pgcrypto-encrypted; edge function can't decrypt that
        return err(500, "Key decryption failed — key may have been encrypted with a different method")
      }

      // Test the key with a minimal API call
      const prov = keyRow.provider
      const model = DEFAULT_MODELS[prov]
      let testOk = false
      let testError = ""

      try {
        if (prov === "gemini") {
          const res = await fetch(
            `https://generativelanguage.googleapis.com/v1beta/models/${model}:generateContent?key=${decryptedKey}`,
            {
              method: "POST",
              headers: { "Content-Type": "application/json" },
              body: JSON.stringify({ contents: [{ parts: [{ text: "Hi" }] }] }),
            }
          )
          testOk = res.ok
          if (!res.ok) testError = await res.text()
        } else if (prov === "openai") {
          const res = await fetch("https://api.openai.com/v1/chat/completions", {
            method: "POST",
            headers: { "Content-Type": "application/json", Authorization: `Bearer ${decryptedKey}` },
            body: JSON.stringify({ model, messages: [{ role: "user", content: "Hi" }], max_tokens: 5 }),
          })
          testOk = res.ok
          if (!res.ok) testError = await res.text()
        } else if (prov === "groq") {
          const res = await fetch("https://api.groq.com/openai/v1/chat/completions", {
            method: "POST",
            headers: { "Content-Type": "application/json", Authorization: `Bearer ${decryptedKey}` },
            body: JSON.stringify({ model, messages: [{ role: "user", content: "Hi" }], max_tokens: 5 }),
          })
          testOk = res.ok
          if (!res.ok) testError = await res.text()
        } else if (prov === "deepseek") {
          const res = await fetch("https://api.deepseek.com/v1/chat/completions", {
            method: "POST",
            headers: { "Content-Type": "application/json", Authorization: `Bearer ${decryptedKey}` },
            body: JSON.stringify({ model, messages: [{ role: "user", content: "Hi" }], max_tokens: 5 }),
          })
          testOk = res.ok
          if (!res.ok) testError = await res.text()
        }
      } catch (e) {
        testError = String(e)
      }

      // Update test status
      await supabase
        .from("seller_ai_keys")
        .update({
          test_status: testOk ? "ok" : "failed",
          test_error: testOk ? null : testError.slice(0, 500),
          is_verified: testOk,
          last_tested_at: new Date().toISOString(),
          updated_at: new Date().toISOString(),
        })
        .eq("id", keyRow.id)

      return ok({
        provider: prov,
        model,
        test_status: testOk ? "ok" : "failed",
        error: testOk ? null : testError.slice(0, 200),
        message: testOk ? `✓ ${prov} key works (model: ${model})` : `✗ Key test failed`,
      })
    }

    return err(400, `Unknown action: ${action}`)
  } catch (e) {
    return err(500, String(e))
  }
})

function ok(data: unknown) {
  return new Response(JSON.stringify(data), {
    status: 200,
    headers: { ...corsHeaders, "Content-Type": "application/json" },
  })
}
function err(status: number, message: string) {
  return new Response(JSON.stringify({ error: message }), {
    status,
    headers: { ...corsHeaders, "Content-Type": "application/json" },
  })
}
