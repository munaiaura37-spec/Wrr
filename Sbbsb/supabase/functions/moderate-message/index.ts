// ============================================================================
// SELLORA EDGE FUNCTION: moderate-message
// Async message moderation — called after message is saved
// POST /functions/v1/moderate-message
// Body: { message_id, chat_id, sender_id, content }
// ============================================================================

import { serve } from "https://deno.land/std@0.168.0/http/server.ts"
import { createClient } from "https://esm.sh/@supabase/supabase-js@2"

const corsHeaders = {
  "Access-Control-Allow-Origin": "*",
  "Access-Control-Allow-Headers": "authorization, x-client-info, apikey, content-type",
}

// ── Normalise text to defeat obfuscation ────────────────────────────────────
function normalise(text: string): string {
  return text
    .toLowerCase()
    // Remove zero-width chars, soft hyphens
    .replace(/[\u200b\u200c\u200d\u00ad\u2060\ufeff]/g, "")
    // Remove emoji (broad range)
    .replace(/[\u{1F300}-\u{1FFFF}]/gu, " ")
    // Common unicode → ascii substitutions
    .replace(/[à-åāăą]/g, "a").replace(/[è-ëēĕėęě]/g, "e")
    .replace(/[ì-ïīĭįı]/g, "i").replace(/[ò-öōŏő]/g, "o")
    .replace(/[ù-üūŭůű]/g, "u")
    // Symbol substitutions
    .replace(/[@＠]/g, "a").replace(/[3€]/g, "e").replace(/[1!|]/g, "i")
    .replace(/[0]/g, "o").replace(/[5\$]/g, "s").replace(/[4]/g, "a")
    .replace(/[7]/g, "t").replace(/[8]/g, "b").replace(/[9]/g, "g")
    // Collapse repeated punctuation/spaces between chars
    .replace(/([a-z])[^a-z0-9]+(?=[a-z])/g, "$1")
    // Collapse whitespace
    .replace(/\s+/g, " ")
    .trim()
}

// ── Detection rules ─────────────────────────────────────────────────────────
interface Rule {
  key: string
  category: string
  pattern: RegExp
  severity: number
  action: string
}

const RULES: Rule[] = [
  // Off-platform
  { key: "whatsapp",    category: "off_platform", pattern: /whatsapp|watsapp|whtsapp|w\.?h\.?a\.?t\.?s\.?a\.?p\.?p/i,         severity: 70, action: "remove_message" },
  { key: "telegram",    category: "off_platform", pattern: /telegram|tele\s*gram|t3legram|t\.me\//i,                            severity: 70, action: "remove_message" },
  { key: "instagram",   category: "off_platform", pattern: /instagram|1nstagram|insta\s*gram/i,                                 severity: 65, action: "remove_message" },
  { key: "facebook",    category: "off_platform", pattern: /facebook|f4cebook|face\s*book/i,                                    severity: 65, action: "remove_message" },
  { key: "discord",     category: "off_platform", pattern: /discord|d1scord|discord\.gg\//i,                                    severity: 65, action: "remove_message" },
  { key: "skype",       category: "off_platform", pattern: /skype|sk[y1]pe/i,                                                   severity: 60, action: "remove_message" },
  { key: "signal_app",  category: "off_platform", pattern: /signal\s*(app|messenger)/i,                                         severity: 65, action: "remove_message" },
  { key: "snapchat",    category: "off_platform", pattern: /snapchat|snap\s*chat/i,                                             severity: 65, action: "remove_message" },
  { key: "wechat",      category: "off_platform", pattern: /wechat|we\s*chat|weixin/i,                                          severity: 65, action: "remove_message" },
  { key: "line_app",    category: "off_platform", pattern: /line\s*(id|app|messenger)/i,                                        severity: 60, action: "remove_message" },

  // Email
  { key: "email_addr",  category: "email",        pattern: /[a-z0-9._%+\-]+@[a-z0-9.\-]+\.[a-z]{2,}/i,                        severity: 65, action: "remove_message" },
  { key: "email_gmail", category: "email",        pattern: /gmail|g[\s._\-]*m[\s._\-]*a[\s._\-]*i[\s._\-]*l/i,                 severity: 60, action: "remove_message" },
  { key: "email_yahoo", category: "email",        pattern: /yahoo|y[\s._\-]*a[\s._\-]*h[\s._\-]*o[\s._\-]*o/i,                 severity: 60, action: "remove_message" },
  { key: "email_other", category: "email",        pattern: /outlook|hotmail|protonmail|icloud\s*mail/i,                         severity: 60, action: "remove_message" },
  { key: "email_prose", category: "email",        pattern: /\w+\s*\(?\s*at\s*\)?\s*\w+\s*\(?\s*dot\s*\)?\s*\w{2,}/i,          severity: 70, action: "remove_message" },

  // Phone
  { key: "phone_num",   category: "phone",        pattern: /(\+?[1-9]\d{0,2}[\s.\-]?)?(\(?\d{2,4}\)?[\s.\-]?){2,}\d{4}/,      severity: 65, action: "remove_message" },
  { key: "phone_share", category: "phone",        pattern: /(my\s*number|call\s*me|text\s*me|ring\s*me)\s*(is|at)?[\s:]*\+?[\d]/i, severity: 65, action: "remove_message" },

  // Scam
  { key: "scam_outside",  category: "scam", pattern: /pay\s*(outside|off|away\s*from)\s*(app|platform|sellora)/i,          severity: 80, action: "remove_message" },
  { key: "scam_advance",  category: "scam", pattern: /advance\s*pay|send\s*deposit|upfront\s*pay|pay\s*first/i,            severity: 75, action: "remove_message" },
  { key: "scam_wu",       category: "scam", pattern: /western\s*union|moneygram|money\s*order/i,                           severity: 85, action: "remove_message" },
  { key: "scam_crypto",   category: "scam", pattern: /pay\s*(with\s*)?(bitcoin|btc|eth|usdt|crypto)/i,                    severity: 80, action: "remove_message" },
  { key: "scam_giftcard", category: "scam", pattern: /gift\s*card|itunes\s*card|amazon\s*card|google\s*play\s*card/i,     severity: 85, action: "remove_message" },
  { key: "scam_bank",     category: "scam", pattern: /bank\s*transfer\s*only|wire\s*transfer\s*only/i,                    severity: 70, action: "remove_message" },
  { key: "scam_invest",   category: "scam", pattern: /investment\s*opportunit|guaranteed\s*profit|double\s*your\s*money/i, severity: 80, action: "remove_message" },
  { key: "scam_verify",   category: "scam", pattern: /verify\s*your\s*account|account\s*verification\s*(required|needed)/i, severity: 75, action: "remove_message" },

  // External URLs
  { key: "url_external",  category: "off_platform", pattern: /https?:\/\/(?!sellora\.app)[^\s]{5,}/i,                     severity: 70, action: "remove_message" },
  { key: "url_short",     category: "off_platform", pattern: /bit\.ly|tinyurl|t\.co|goo\.gl|ow\.ly|rb\.gy/i,              severity: 75, action: "remove_message" },

  // Harassment
  { key: "threat_harm",   category: "harassment", pattern: /i\s*will\s*(kill|hurt|find|destroy|beat)\s*you/i,             severity: 95, action: "remove_message" },
  { key: "bully",         category: "harassment", pattern: /(you\s*are\s*(stupid|idiot|moron|garbage|worthless|trash))/i, severity: 70, action: "remove_message" },

  // Spam signals
  { key: "spam_caps",     category: "spam",       pattern: /[A-Z]{15,}/,                                                  severity: 20, action: "flag" },
  { key: "spam_repeat",   category: "spam",       pattern: /(.)\1{8,}/,                                                   severity: 20, action: "flag" },
]

interface Violation {
  rule: string
  category: string
  severity: number
  action: string
  matched?: string
}

function scanContent(original: string): { violations: Violation[], overallScore: number, decision: string } {
  const normalised = normalise(original)
  const toScan = [original, normalised]

  const violations: Violation[] = []

  for (const rule of RULES) {
    for (const text of toScan) {
      const match = text.match(rule.pattern)
      if (match) {
        // Avoid duplicates
        if (!violations.find(v => v.rule === rule.key)) {
          violations.push({
            rule: rule.key,
            category: rule.category,
            severity: rule.severity,
            action: rule.action,
            matched: match[0]?.slice(0, 100),
          })
        }
        break
      }
    }
  }

  // Calculate overall risk score
  const overallScore = violations.length === 0 ? 0
    : Math.min(100, violations.reduce((max, v) => Math.max(max, v.severity), 0)
        + (violations.length > 1 ? violations.length * 5 : 0))

  // Determine decision
  let decision = "allowed"
  const hasRemove   = violations.some(v => v.action === "remove_message")
  const hasSuspend  = violations.some(v => v.action === "suspend_account")
  const hasEscalate = violations.some(v => v.action === "escalate")
  const hasFlag     = violations.some(v => v.action === "flag")

  if (hasSuspend || overallScore >= 90) decision = "escalated"
  else if (hasRemove || overallScore >= 61) decision = "removed"
  else if (hasFlag || overallScore >= 31) decision = "flagged"

  return { violations, overallScore, decision }
}

async function applySuspension(supabase: ReturnType<typeof createClient>, userId: string, violations: Violation[]) {
  // Get offense count
  const { data: history } = await supabase
    .from("violation_history")
    .select("id")
    .eq("user_id", userId)
    .eq("is_severe", true)

  const severeCount = (history?.length ?? 0) + 1

  const durations = [8, 24, 72, 168, -1] // hours (-1 = permanent review)
  const durationHours = durations[Math.min(severeCount - 1, durations.length - 1)]
  const isPermanent = durationHours === -1

  const expiresAt = isPermanent
    ? new Date(Date.now() + 87600 * 3600_000).toISOString()
    : new Date(Date.now() + durationHours * 3600_000).toISOString()

  await supabase.from("user_suspensions").insert({
    user_id: userId,
    suspension_type: "messaging",
    reason: violations.map(v => v.category).join(", "),
    violation_category: violations[0]?.category,
    duration_hours: isPermanent ? 87600 : durationHours,
    started_at: new Date().toISOString(),
    expires_at: expiresAt,
    is_permanent: isPermanent,
    is_active: true,
    offense_number: severeCount,
  })

  await supabase.from("user_risk_scores")
    .upsert({ user_id: userId, is_suspended: true }, { onConflict: "user_id" })
}

serve(async (req) => {
  if (req.method === "OPTIONS") return new Response("ok", { headers: corsHeaders })

  const startMs = Date.now()

  try {
    const supabase = createClient(
      Deno.env.get("SUPABASE_URL")!,
      Deno.env.get("SUPABASE_SERVICE_ROLE_KEY")!
    )

    const { message_id, chat_id, sender_id, content } = await req.json()
    if (!message_id || !sender_id || !content) {
      return err(400, "message_id, sender_id, content required")
    }

    // ── 1. Scan content ──────────────────────────────────────────────────────
    const { violations, overallScore, decision } = scanContent(content)

    const processingMs = Date.now() - startMs

    // ── 2. Write moderation log ──────────────────────────────────────────────
    const { data: logRow } = await supabase.from("moderation_logs").insert({
      content_type: "message",
      content_id: message_id,
      user_id: sender_id,
      raw_content: content,
      spam_score: violations.filter(v => v.category === "spam").reduce((m, v) => Math.max(m, v.severity), 0),
      fraud_score: violations.filter(v => v.category === "scam").reduce((m, v) => Math.max(m, v.severity), 0),
      abuse_score: violations.filter(v => ["harassment","off_platform","email","phone"].includes(v.category))
                              .reduce((m, v) => Math.max(m, v.severity), 0),
      overall_score: overallScore,
      decision,
      violations: violations,
      rules_matched: violations.map(v => v.rule),
      processing_ms: processingMs,
    }).select().single()

    // ── 3. If violation detected ─────────────────────────────────────────────
    if (decision !== "allowed") {
      // Update message moderation status
      await supabase.from("messages")
        .update({
          moderation_status: decision === "removed" ? "removed" : decision === "flagged" ? "flagged" : "under_review",
          moderation_score: overallScore,
          moderation_log_id: logRow?.id,
          removed_at: decision === "removed" ? new Date().toISOString() : null,
          removal_reason: violations.map(v => v.category).join(", "),
        })
        .eq("id", message_id)

      // Log violation history
      for (const v of violations) {
        await supabase.from("violation_history").insert({
          user_id: sender_id,
          violation_category: v.category,
          severity: v.severity,
          content_type: "message",
          content_id: message_id,
          log_id: logRow?.id,
          action_taken: v.action,
          is_severe: v.severity >= 61,
        })
      }

      // Apply moderation action
      if (decision === "removed" || decision === "escalated") {
        await supabase.from("moderation_actions").insert({
          log_id: logRow?.id,
          user_id: sender_id,
          action_type: "remove_message",
          reason: violations.map(v => v.category).join(", "),
          violation_category: violations[0]?.category,
          auto_action: true,
        })

        // Block message record
        await supabase.from("blocked_messages").insert({
          original_message_id: message_id,
          chat_id,
          sender_id,
          raw_content: content,
          block_reason: violations[0]?.category ?? "policy_violation",
          violation_category: violations[0]?.category,
          overall_score: overallScore,
          violations,
          log_id: logRow?.id,
        })

        // Suspend if severe
        const maxSeverity = violations.reduce((m, v) => Math.max(m, v.severity), 0)
        if (maxSeverity >= 61) {
          await applySuspension(supabase, sender_id, violations)
        }
      }
    } else {
      // Approve message
      await supabase.from("messages")
        .update({ moderation_status: "approved", moderation_score: overallScore })
        .eq("id", message_id)
    }

    // ── 4. Update queue ──────────────────────────────────────────────────────
    await supabase.from("message_moderation_queue")
      .update({ status: decision === "allowed" ? "approved" : decision, processed_at: new Date().toISOString(), result: { overallScore, violations, decision } })
      .eq("message_id", message_id)

    return ok({
      message_id,
      decision,
      overall_score: overallScore,
      violations_count: violations.length,
      processing_ms: processingMs,
    })
  } catch (e) {
    return err(500, String(e))
  }
})

function ok(data: unknown) {
  return new Response(JSON.stringify(data), { status: 200, headers: { ...corsHeaders, "Content-Type": "application/json" } })
}
function err(status: number, message: string) {
  return new Response(JSON.stringify({ error: message }), { status, headers: { ...corsHeaders, "Content-Type": "application/json" } })
}
