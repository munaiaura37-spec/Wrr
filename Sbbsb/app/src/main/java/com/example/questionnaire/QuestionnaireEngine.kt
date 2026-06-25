package com.example.questionnaire

import android.content.Context
import android.content.SharedPreferences
import com.example.questionnaire.models.*
import com.squareup.moshi.Moshi
import com.squareup.moshi.kotlin.reflect.KotlinJsonAdapterFactory
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.text.SimpleDateFormat
import java.util.*

// ============================================================================
// QUESTIONNAIRE ENGINE
// Smart trigger evaluation, local state caching, cooldown management,
// snooze scheduling, and session tracking.
// ============================================================================

class QuestionnaireEngine(
    private val context: Context,
    private val repository: QuestionnaireRepository
) {

    private val prefs: SharedPreferences =
        context.getSharedPreferences("questionnaire_engine", Context.MODE_PRIVATE)

    private val moshi = Moshi.Builder().addLast(KotlinJsonAdapterFactory()).build()
    private val isoFmt = SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss", Locale.US).apply {
        timeZone = TimeZone.getTimeZone("UTC")
    }

    // ── Session Tracking ──────────────────────────────────────────────────────

    fun recordAppOpen() {
        val sessions = prefs.getInt("session_count", 0)
        prefs.edit().putInt("session_count", sessions + 1).apply()
        prefs.edit().putLong("last_session_at", System.currentTimeMillis()).apply()
    }

    fun recordAction(actionType: ActionType) {
        val key = "action_${actionType.tag}"
        val count = prefs.getInt(key, 0)
        prefs.edit().putInt(key, count + 1).apply()
    }

    fun getSessionCount() = prefs.getInt("session_count", 0)
    fun getActionCount(type: ActionType) = prefs.getInt("action_${type.tag}", 0)

    enum class ActionType(val tag: String) {
        PURCHASE("purchase"),
        LISTING("listing"),
        MESSAGE("message"),
        SEARCH("search"),
        SALE("sale")
    }

    // ── Trigger Evaluation ────────────────────────────────────────────────────

    suspend fun evaluateTriggers(
        userId: String,
        userType: UserType,
        accountAgeDays: Int,
        trustScore: Int,
        sellerLevel: Int,
        purchaseCount: Int,
        listingCount: Int,
        saleCount: Int
    ): QuestionnaireTemplate? = withContext(Dispatchers.IO) {

        // Don't show if active questionnaire already in progress
        if (prefs.getBoolean("questionnaire_active", false)) return@withContext null

        // Don't show during protected contexts (checked by UI layer)
        val sessions = getSessionCount()

        // Fetch pending questionnaires for this user
        val pendingStates = repository.getPendingUserStates(userId)
        val completedIds = repository.getCompletedQuestionnaireIds(userId)

        // Check triggers in priority order
        val triggers = buildTriggerList(
            accountAgeDays = accountAgeDays,
            purchaseCount = purchaseCount,
            listingCount = listingCount,
            saleCount = saleCount,
            sessions = sessions,
            trustScore = trustScore,
            sellerLevel = sellerLevel
        )

        for (trigger in triggers) {
            val template = repository.getTemplateForTrigger(
                triggerType = trigger.tag,
                userType = userType.tag
            ) ?: continue

            if (completedIds.contains(template.id)) continue

            // Check cooldown
            val state = pendingStates.firstOrNull { it.questionnaireId == template.id }
            if (state != null) {
                if (!state.isReadyToShow) continue
                if (state.status == "completed") continue
                if (state.snoozeCount >= 3) continue  // max 3 snoozes
            }

            // Check global cooldown (last questionnaire shown)
            val lastShownMs = prefs.getLong("last_questionnaire_shown_at", 0L)
            val cooldownMs = (template.cooldownDays * 86_400_000L)
            if (System.currentTimeMillis() - lastShownMs < cooldownMs && lastShownMs > 0) continue

            return@withContext template
        }

        null
    }

    private fun buildTriggerList(
        accountAgeDays: Int,
        purchaseCount: Int,
        listingCount: Int,
        saleCount: Int,
        sessions: Int,
        trustScore: Int,
        sellerLevel: Int
    ): List<TriggerType> {
        val eligible = mutableListOf<TriggerType>()

        if (purchaseCount == 1)              eligible += TriggerType.FIRST_PURCHASE
        if (listingCount == 1)               eligible += TriggerType.FIRST_LISTING
        if (saleCount == 1)                  eligible += TriggerType.FIRST_SALE
        if (purchaseCount + saleCount > 5)   eligible += TriggerType.MULTIPLE_TRANSACTIONS
        if (accountAgeDays >= 90)            eligible += TriggerType.DAYS_USAGE_90
        if (accountAgeDays >= 30)            eligible += TriggerType.DAYS_USAGE_30
        if (accountAgeDays >= 7)             eligible += TriggerType.DAYS_USAGE_7
        if (sessions >= 50 || sellerLevel >= 3) eligible += TriggerType.ACCOUNT_MILESTONE
        if (sessions >= 10)                  eligible += TriggerType.SESSION_COUNT

        return eligible.distinct()
    }

    // ── State Management ──────────────────────────────────────────────────────

    fun markQuestionnaireShown(questionnaireId: String) {
        prefs.edit()
            .putBoolean("questionnaire_active", true)
            .putLong("last_questionnaire_shown_at", System.currentTimeMillis())
            .putString("active_questionnaire_id", questionnaireId)
            .apply()
    }

    fun markQuestionnaireCompleted() {
        prefs.edit()
            .putBoolean("questionnaire_active", false)
            .remove("active_questionnaire_id")
            .apply()
    }

    fun markQuestionnaireDismissed() {
        prefs.edit()
            .putBoolean("questionnaire_active", false)
            .remove("active_questionnaire_id")
            .apply()
    }

    fun snoozeQuestionnaire(questionnaireId: String, duration: SnoozeDuration) {
        val snoozedUntil = System.currentTimeMillis() + duration.hours * 3_600_000L
        prefs.edit()
            .putBoolean("questionnaire_active", false)
            .putLong("snooze_until_$questionnaireId", snoozedUntil)
            .remove("active_questionnaire_id")
            .apply()
    }

    fun isQuestionnaireActive() = prefs.getBoolean("questionnaire_active", false)

    fun getActiveQuestionnaireId() = prefs.getString("active_questionnaire_id", null)

    // ── Protected Contexts (never show questionnaire during these) ────────────

    private var isInCheckout = false
    private var isInChat = false
    private var isInTransaction = false

    fun enterProtectedContext(context: ProtectedContext) {
        when (context) {
            ProtectedContext.CHECKOUT    -> isInCheckout = true
            ProtectedContext.CHAT        -> isInChat = true
            ProtectedContext.TRANSACTION -> isInTransaction = true
        }
    }

    fun exitProtectedContext(context: ProtectedContext) {
        when (context) {
            ProtectedContext.CHECKOUT    -> isInCheckout = false
            ProtectedContext.CHAT        -> isInChat = false
            ProtectedContext.TRANSACTION -> isInTransaction = false
        }
    }

    val isInProtectedContext get() = isInCheckout || isInChat || isInTransaction

    enum class ProtectedContext { CHECKOUT, CHAT, TRANSACTION }

    // ── Snooze ISO formatter ───────────────────────────────────────────────────

    fun snoozeIso(duration: SnoozeDuration): String {
        val future = System.currentTimeMillis() + duration.hours * 3_600_000L
        return isoFmt.format(Date(future)) + "Z"
    }

    fun nowIso(): String = isoFmt.format(Date()) + "Z"
}
