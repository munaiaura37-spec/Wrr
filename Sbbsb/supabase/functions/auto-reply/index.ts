// ============================================================================
// SELLORA EDGE FUNCTION: auto-reply
// POST /functions/v1/auto-reply
// Called when a new message arrives (from message insert webhook or app logic).
// Body: { chat_id, buyer_message, seller_id }
//
// Flow:
//   1. Check if seller's shop has auto-reply enabled
//   2. Check if shop is on vacation (always reply) or outside business hours
//   3. If use_ai=true → decrypt key → call AI provider → reply
//   4. Else → send manual_message
//   5. Insert reply as a system/auto message into messages table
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

serve(async (req) => {
  if (req.method === "OPTIONS") return new Response("ok", { headers: corsHeaders })

  try {
    const supabase = createClient(
      Deno.env.get("SUPABASE_URL")!,
      Deno.env.get("SUPABASE_SERVICE_ROLE_KEY")!
    )

    const { chat_id, buyer_message, seller_id } = await req.json()
    if (!chat_id || !seller_id) return err(400, "chat_id and seller_id required")

    // ── 1. Load seller's shop + auto-reply config ────────────────────────────
    const { data: shop } = await supabase
      .from("shops")
      .select("id, shop_name")
      .eq("owner_id", seller_id)
      .single()

    if (!shop) return err(404, "Shop not found")

    const { data: config } = await supabase
      .from("auto_reply_configs")
      .select("*, seller_ai_keys(*)")
      .eq("shop_id", shop.id)
      .single()

    if (!config || !config.is_enabled) {
      return ok({ sent: false, reason: "Auto-reply not enabled" })
    }

    // ── 2. Check vacation mode ───────────────────────────────────────────────
    const { data: vacation } = await supabase
      .from("vacation_mode")
      .select("is_active, message")
      .eq("shop_id", shop.id)
      .single()

    const isOnVacation = vacation?.is_active === true

    // If vacation reply is enabled and we're on vacation, use vacation message
    if (isOnVacation && config.trigger_on_vacation) {
      const vacMsg = vacation?.message || config.manual_message
      await insertAutoReply(supabase, chat_id, seller_id, vacMsg, "auto_vacation")
      return ok({ sent: true, method: "vacation_message", message: vacMsg })
    }

    // ── 3. Check business hours ──────────────────────────────────────────────
    if (config.trigger_outside_hours) {
      const now = new Date()
      const dayOfWeek = now.getDay()
      const currentTime = `${String(now.getHours()).padStart(2,"0")}:${String(now.getMinutes()).padStart(2,"0")}`

      const { data: hours } = await supabase
        .from("business_hours")
        .select("is_open, opens_at, closes_at")
        .eq("shop_id", shop.id)
        .eq("day_of_week", dayOfWeek)
        .single()

      const isOutsideHours = !hours?.is_open ||
        (hours.opens_at && currentTime < hours.opens_at) ||
        (hours.closes_at && currentTime > hours.closes_at)

      if (!isOutsideHours && !config.trigger_on_first_message) {
        return ok({ sent: false, reason: "Within business hours and trigger_on_first_message disabled" })
      }
    }

    // ── 4. Generate reply ────────────────────────────────────────────────────
    let replyText = config.manual_message || "Thanks for your message! I'll get back to you shortly."

    if (config.use_ai && config.ai_key_id) {
      const { data: keyRow } = await supabase
        .from("seller_ai_keys")
        .select("provider, encrypted_key, is_verified")
        .eq("id", config.ai_key_id)
        .eq("seller_id", seller_id)
        .single()

      if (keyRow?.is_verified) {
        try {
          const decryptedKey = await decryptKey(keyRow.encrypted_key)
          const provider = keyRow.provider || config.ai_provider || "gemini"
          const model = DEFAULT_MODELS[provider]
          const systemPrompt = config.ai_system_prompt || "You are a helpful marketplace seller assistant. Be professional and concise."

          const aiReply = await callAI(provider, model, decryptedKey, systemPrompt, buyer_message || "")
          if (aiReply) replyText = aiReply
        } catch (e) {
          console.error("AI call failed, falling back to manual:", e)
        }
      }
    }

    // ── 5. Insert auto-reply message ─────────────────────────────────────────
    await insertAutoReply(supabase, chat_id, seller_id, replyText, "auto_reply")

    return ok({ sent: true, method: config.use_ai ? "ai" : "manual", message: replyText })
  } catch (e) {
    return err(500, String(e))
  }
})

async function decryptKey(encryptedKey: string): Promise<string> {
  const enc = Deno.env.get("AI_KEY_ENCRYPTION_SECRET")!
  const keyData = new TextEncoder().encode(enc.padEnd(32, "0").slice(0, 32))
  const combined = Uint8Array.from(atob(encryptedKey), c => c.charCodeAt(0))
  const iv = combined.slice(0, 16)
  const ciphertext = combined.slice(16)
  const cryptoKey = await crypto.subtle.importKey("raw", keyData, { name: "AES-CBC" }, false, ["decrypt"])
  const decrypted = await crypto.subtle.decrypt({ name: "AES-CBC", iv }, cryptoKey, ciphertext)
  return new TextDecoder().decode(decrypted)
}

async function callAI(provider: string, model: string, apiKey: string, system: string, userMsg: string): Promise<string | null> {
  const userContent = userMsg.slice(0, 500) // cap length

  if (provider === "gemini") {
    const res = await fetch(
      `https://generativelanguage.googleapis.com/v1beta/models/${model}:generateContent?key=${apiKey}`,
      {
        method: "POST",
        headers: { "Content-Type": "application/json" },
        body: JSON.stringify({
          contents: [{ parts: [{ text: `${system}\n\nBuyer: ${userContent}` }] }],
          generationConfig: { maxOutputTokens: 150, temperature: 0.7 },
        }),
      }
    )
    if (!res.ok) return null
    const j = await res.json()
    return j?.candidates?.[0]?.content?.parts?.[0]?.text || null
  }

  // OpenAI-compatible (openai, groq, deepseek)
  const baseUrls: Record<string, string> = {
    openai:   "https://api.openai.com/v1",
    groq:     "https://api.groq.com/openai/v1",
    deepseek: "https://api.deepseek.com/v1",
  }
  const baseUrl = baseUrls[provider]
  if (!baseUrl) return null

  const res = await fetch(`${baseUrl}/chat/completions`, {
    method: "POST",
    headers: { "Content-Type": "application/json", Authorization: `Bearer ${apiKey}` },
    body: JSON.stringify({
      model,
      messages: [
        { role: "system", content: system },
        { role: "user", content: userContent },
      ],
      max_tokens: 150,
      temperature: 0.7,
    }),
  })
  if (!res.ok) return null
  const j = await res.json()
  return j?.choices?.[0]?.message?.content || null
}

async function insertAutoReply(
  supabase: ReturnType<typeof createClient>,
  chatId: string,
  senderId: string,
  content: string,
  type: string
) {
  await supabase.from("messages").insert({
    chat_id: chatId,
    sender_id: senderId,
    content,
    message_type: "system",
    created_at: new Date().toISOString(),
  })
}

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
