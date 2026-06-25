package com.example.moderation

import com.example.data.model.ModerationDecision
import com.example.data.model.LocalScanResult
import com.example.data.model.Violation
import com.example.data.model.ViolationCategory

// ============================================================================
// PATTERN DETECTOR
// Client-side obfuscation-resistant pattern matching.
// Mirrors server-side detection so messages can be warned before sending.
// ============================================================================

object PatternDetector {

    // ── Normalise text to defeat obfuscation ──────────────────────────────────
    fun normalise(text: String): String = text
        .lowercase()
        // Zero-width / invisible characters
        .replace(Regex("[\u200b\u200c\u200d\u00ad\u2060\ufeff]"), "")
        // Common emoji (strip them to expose the word behind them)
        .replace(Regex("[\\p{So}\\p{Sm}]"), " ")
        // Unicode → ASCII substitutions
        .replace(Regex("[àáâãäåāăą]"), "a")
        .replace(Regex("[èéêëēĕėęě]"), "e")
        .replace(Regex("[ìíîïīĭįı]"),  "i")
        .replace(Regex("[òóôõöōŏő]"),  "o")
        .replace(Regex("[ùúûüūŭůű]"),  "u")
        // Symbol substitutions
        .replace(Regex("[@＠]"),  "a")
        .replace(Regex("[3€]"),   "e")
        .replace(Regex("[1!|]"),  "i")
        .replace(Regex("[0]"),    "o")
        .replace(Regex("[5\$]"),  "s")
        .replace(Regex("[4]"),    "a")
        .replace(Regex("[7]"),    "t")
        .replace(Regex("[8]"),    "b")
        .replace(Regex("[9]"),    "g")
        // Collapse punctuation/symbols inserted between letters
        .replace(Regex("([a-z])[^a-z0-9]+(?=[a-z])"), "$1")
        // Collapse whitespace
        .replace(Regex("\\s+"), " ")
        .trim()

    // ── Rule definition ───────────────────────────────────────────────────────
    data class DetectionRule(
        val key: String,
        val category: ViolationCategory,
        val pattern: Regex,
        val severity: Int,
        val action: String = "flag",
        val appliedToNormalised: Boolean = true
    )

    private val RULES: List<DetectionRule> = listOf(

        // ── Off-platform: WhatsApp ─────────────────────────────────────────────
        DetectionRule("wa_1", ViolationCategory.OFF_PLATFORM,
            Regex("whatsapp|watsapp|whtsapp|whatapp|wh4tsapp", RegexOption.IGNORE_CASE), 70, "remove"),
        DetectionRule("wa_2", ViolationCategory.OFF_PLATFORM,
            Regex("""w[\s._\-*+|]*h[\s._\-*+|]*a[\s._\-*+|]*t[\s._\-*+|]*s[\s._\-*+|]*a[\s._\-*+|]*p[\s._\-*+|]*p""",
                RegexOption.IGNORE_CASE), 70, "remove"),
        DetectionRule("wa_3", ViolationCategory.OFF_PLATFORM,
            Regex("""(wa|whatsapp)\s*[:\s]\s*\+?[\d]""", RegexOption.IGNORE_CASE), 75, "remove"),

        // ── Off-platform: Telegram ─────────────────────────────────────────────
        DetectionRule("tg_1", ViolationCategory.OFF_PLATFORM,
            Regex("telegram|t3legram|telegr", RegexOption.IGNORE_CASE), 70, "remove"),
        DetectionRule("tg_2", ViolationCategory.OFF_PLATFORM,
            Regex("""t[\s._\-*+|]*e[\s._\-*+|]*l[\s._\-*+|]*e[\s._\-*+|]*g[\s._\-*+|]*r[\s._\-*+|]*a[\s._\-*+|]*m""",
                RegexOption.IGNORE_CASE), 70, "remove"),
        DetectionRule("tg_3", ViolationCategory.OFF_PLATFORM,
            Regex("""(t\.me/|tg\.me/|telegram\.me/)""", RegexOption.IGNORE_CASE), 75, "remove"),

        // ── Off-platform: Instagram ────────────────────────────────────────────
        DetectionRule("ig_1", ViolationCategory.OFF_PLATFORM,
            Regex("instagram|1nstagram|instagr", RegexOption.IGNORE_CASE), 65, "remove"),
        DetectionRule("ig_2", ViolationCategory.OFF_PLATFORM,
            Regex("""ig\s*[:\s]\s*@?\w+""", RegexOption.IGNORE_CASE), 65, "remove"),

        // ── Off-platform: Facebook ─────────────────────────────────────────────
        DetectionRule("fb_1", ViolationCategory.OFF_PLATFORM,
            Regex("facebook|f4cebook|faceb00k", RegexOption.IGNORE_CASE), 65, "remove"),
        DetectionRule("fb_2", ViolationCategory.OFF_PLATFORM,
            Regex("""fb\s*[:\s]\s*\w+|facebook\.com/\w+""", RegexOption.IGNORE_CASE), 65, "remove"),

        // ── Off-platform: Discord ──────────────────────────────────────────────
        DetectionRule("dc_1", ViolationCategory.OFF_PLATFORM,
            Regex("discord|d1scord|discrd", RegexOption.IGNORE_CASE), 65, "remove"),
        DetectionRule("dc_2", ViolationCategory.OFF_PLATFORM,
            Regex("""discord\.gg/\w+|\w+#\d{4}""", RegexOption.IGNORE_CASE), 70, "remove"),

        // ── Off-platform: others ───────────────────────────────────────────────
        DetectionRule("sc_1", ViolationCategory.OFF_PLATFORM,
            Regex("snapchat|snap chat", RegexOption.IGNORE_CASE), 65, "remove"),
        DetectionRule("wc_1", ViolationCategory.OFF_PLATFORM,
            Regex("wechat|we chat|weixin", RegexOption.IGNORE_CASE), 65, "remove"),
        DetectionRule("sk_1", ViolationCategory.OFF_PLATFORM,
            Regex("""skype\s*[:\s]\s*\w+|sk[y1]pe""", RegexOption.IGNORE_CASE), 65, "remove"),
        DetectionRule("sig_1", ViolationCategory.OFF_PLATFORM,
            Regex("signal app|signal messenger", RegexOption.IGNORE_CASE), 65, "remove"),
        DetectionRule("line_1", ViolationCategory.OFF_PLATFORM,
            Regex("""line\s*(id|app)\s*[:\s]\s*\w+""", RegexOption.IGNORE_CASE), 60, "remove"),

        // ── Email ──────────────────────────────────────────────────────────────
        DetectionRule("email_1", ViolationCategory.EMAIL,
            Regex("""[a-zA-Z0-9._%+\-]+@[a-zA-Z0-9.\-]+\.[a-zA-Z]{2,}"""), 65, "remove"),
        DetectionRule("email_2", ViolationCategory.EMAIL,
            Regex("""gmail|g[\s._\-]*m[\s._\-]*a[\s._\-]*i[\s._\-]*l""", RegexOption.IGNORE_CASE), 60, "remove"),
        DetectionRule("email_3", ViolationCategory.EMAIL,
            Regex("""yahoo|y[\s._\-]*a[\s._\-]*h[\s._\-]*o[\s._\-]*o""", RegexOption.IGNORE_CASE), 60, "remove"),
        DetectionRule("email_4", ViolationCategory.EMAIL,
            Regex("outlook|hotmail|protonmail|icloud.mail", RegexOption.IGNORE_CASE), 60, "remove"),
        DetectionRule("email_5", ViolationCategory.EMAIL,
            Regex("""\w+\s*\(?\s*at\s*\)?\s*\w+\s*\(?\s*dot\s*\)?\s*\w{2,}""", RegexOption.IGNORE_CASE), 70, "remove"),

        // ── Phone ──────────────────────────────────────────────────────────────
        DetectionRule("ph_1", ViolationCategory.PHONE,
            Regex("""(\+?[1-9]\d{0,2}[\s.\-]?)?(\(?\d{2,4}\)?[\s.\-]?){2,}\d{4}"""), 65, "remove"),
        DetectionRule("ph_2", ViolationCategory.PHONE,
            Regex("""(my\s*number|call\s*me|text\s*me|ring\s*me)\s*(is|at)?\s*:?\s*\+?[\d]""",
                RegexOption.IGNORE_CASE), 65, "remove"),

        // ── Scam ───────────────────────────────────────────────────────────────
        DetectionRule("sc_pay", ViolationCategory.SCAM,
            Regex("""pay\s*(outside|off|away.from)\s*(app|platform|sellora)""", RegexOption.IGNORE_CASE), 80, "remove"),
        DetectionRule("sc_adv", ViolationCategory.SCAM,
            Regex("advance pay|send deposit|upfront pay|pay first", RegexOption.IGNORE_CASE), 75, "remove"),
        DetectionRule("sc_wu", ViolationCategory.SCAM,
            Regex("western union|moneygram|money order", RegexOption.IGNORE_CASE), 85, "remove"),
        DetectionRule("sc_crypto", ViolationCategory.SCAM,
            Regex("""pay\s*(with\s*)?(bitcoin|btc|eth|usdt|crypto)""", RegexOption.IGNORE_CASE), 80, "remove"),
        DetectionRule("sc_gc", ViolationCategory.SCAM,
            Regex("gift card|itunes card|amazon card|google play card|steam card", RegexOption.IGNORE_CASE), 85, "remove"),
        DetectionRule("sc_bank", ViolationCategory.SCAM,
            Regex("bank transfer only|wire transfer only|direct deposit only", RegexOption.IGNORE_CASE), 70, "remove"),
        DetectionRule("sc_invest", ViolationCategory.SCAM,
            Regex("""investment opportunit|guaranteed profit|double your money|risk.free profit""",
                RegexOption.IGNORE_CASE), 80, "remove"),
        DetectionRule("sc_verify", ViolationCategory.SCAM,
            Regex("verify your account|account verification required", RegexOption.IGNORE_CASE), 75, "remove"),

        // ── External URLs ──────────────────────────────────────────────────────
        DetectionRule("url_1", ViolationCategory.OFF_PLATFORM,
            Regex("""https?://(?!sellora\.app)[^\s]{5,}""", RegexOption.IGNORE_CASE), 70, "remove"),
        DetectionRule("url_2", ViolationCategory.OFF_PLATFORM,
            Regex("bit.ly|tinyurl|t.co|goo.gl|ow.ly|rb.gy", RegexOption.IGNORE_CASE), 75, "remove"),

        // ── Harassment ─────────────────────────────────────────────────────────
        DetectionRule("hr_1", ViolationCategory.HARASSMENT,
            Regex("""i.will.(kill|hurt|destroy|find|beat).you""", RegexOption.IGNORE_CASE), 95, "remove"),
        DetectionRule("hr_2", ViolationCategory.HARASSMENT,
            Regex("""you.are.(stupid|idiot|moron|garbage|worthless|trash)""", RegexOption.IGNORE_CASE), 70, "remove"),

        // ── Spam signals ───────────────────────────────────────────────────────
        DetectionRule("sp_1", ViolationCategory.SPAM,
            Regex("[A-Z]{20,}"), 20, "flag", appliedToNormalised = false),
        DetectionRule("sp_2", ViolationCategory.SPAM,
            Regex("(.)\\1{8,}"), 20, "flag", appliedToNormalised = false)
    )

    // ── Scan ──────────────────────────────────────────────────────────────────
    fun scan(rawText: String): LocalScanResult {
        val normalised = normalise(rawText)
        val violations = mutableListOf<Violation>()

        for (rule in RULES) {
            val matchIn = if (rule.appliedToNormalised) listOf(normalised, rawText) else listOf(rawText)
            for (text in matchIn) {
                val m = rule.pattern.find(text)
                if (m != null) {
                    if (violations.none { it.rule == rule.key }) {
                        violations += Violation(
                            rule    = rule.key,
                            category = rule.category.key,
                            severity = rule.severity,
                            action  = rule.action,
                            matched = m.value.take(80)
                        )
                    }
                    break
                }
            }
        }

        val maxSeverity = violations.maxOfOrNull { it.severity } ?: 0
        val riskScore   = minOf(100, maxSeverity + violations.size * 3)

        val decision = when {
            violations.any { it.action == "remove" } && riskScore >= 61 -> ModerationDecision.REMOVED
            violations.any { it.action == "remove" }                     -> ModerationDecision.REMOVED
            violations.isNotEmpty()                                      -> ModerationDecision.FLAGGED
            else                                                         -> ModerationDecision.ALLOWED
        }

        return LocalScanResult(
            isClean    = violations.isEmpty(),
            violations = violations,
            riskScore  = riskScore,
            decision   = decision,
            primaryCategory = violations.maxByOrNull { it.severity }
                ?.let { ViolationCategory.from(it.category) }
        )
    }

    // ── Quick check: is this text safe to send? ───────────────────────────────
    fun isSafe(text: String): Boolean = scan(text).isClean

    // ── Generate all bypass variants of a keyword (for testing) ───────────────
    fun generateVariants(word: String): List<String> {
        val chars = word.lowercase()
        val variants = mutableListOf(word, word.uppercase(), word.replaceFirstChar { it.uppercase() })

        // Spaced
        variants += chars.toList().joinToString(" ")
        variants += chars.toList().joinToString(".")
        variants += chars.toList().joinToString("-")
        variants += chars.toList().joinToString("_")
        variants += chars.toList().joinToString("*")

        // Leetspeak
        val leet = chars
            .replace('a', '4').replace('e', '3').replace('i', '1')
            .replace('o', '0').replace('s', '5').replace('t', '7').replace('g', '9')
        variants += leet
        variants += leet.uppercase()

        // Partial obfuscation
        if (chars.length > 3) {
            variants += chars.substring(0, 2) + "@" + chars.substring(2)
            variants += chars.substring(0, 1) + "." + chars.substring(1)
        }

        return variants.distinct()
    }
}
