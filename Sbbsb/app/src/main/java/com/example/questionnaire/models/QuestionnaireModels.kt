package com.example.questionnaire.models

import com.squareup.moshi.Json
import com.squareup.moshi.JsonClass

// ============================================================================
// QUESTIONNAIRE SYSTEM — COMPLETE MODEL DEFINITIONS
// ============================================================================

// ── Question Types ────────────────────────────────────────────────────────────
enum class QuestionType(val tag: String) {
    MULTIPLE_CHOICE("multiple_choice"),
    RATING_SCALE("rating_scale"),       // 1-5 stars
    YES_NO("yes_no"),
    TEXT_INPUT("text_input"),
    COMMENT_BOX("comment_box");

    companion object {
        fun from(tag: String) = entries.firstOrNull { it.tag == tag } ?: TEXT_INPUT
    }
}

// ── User Type ─────────────────────────────────────────────────────────────────
enum class UserType(val tag: String) {
    BUYER("buyer"),
    SELLER("seller"),
    NEW_USER("new_user"),
    RETURNING("returning"),
    ALL("all");

    companion object {
        fun from(tag: String) = entries.firstOrNull { it.tag == tag } ?: ALL
    }
}

// ── Trigger Type ──────────────────────────────────────────────────────────────
enum class TriggerType(val tag: String) {
    DAYS_USAGE_7("days_usage_7"),
    DAYS_USAGE_30("days_usage_30"),
    DAYS_USAGE_90("days_usage_90"),
    FIRST_PURCHASE("first_purchase"),
    FIRST_SALE("first_sale"),
    MULTIPLE_TRANSACTIONS("multiple_transactions"),
    ACCOUNT_MILESTONE("account_milestone"),
    FIRST_LISTING("first_listing"),
    SESSION_COUNT("session_count"),
    MANUAL("manual");

    companion object {
        fun from(tag: String) = entries.firstOrNull { it.tag == tag } ?: MANUAL
    }
}

// ── Snooze Duration ───────────────────────────────────────────────────────────
enum class SnoozeDuration(val label: String, val hours: Int) {
    ONE_DAY("1 day", 24),
    THREE_DAYS("3 days", 72),
    ONE_WEEK("1 week", 168);
}

// ── Questionnaire Template ────────────────────────────────────────────────────
@JsonClass(generateAdapter = true)
data class QuestionnaireTemplate(
    val id: String? = null,
    val title: String,
    val description: String? = null,
    @Json(name = "user_type")         val userType: String = "all",
    @Json(name = "trigger_type")      val triggerType: String,
    val questions: List<Question> = emptyList(),
    @Json(name = "is_active")         val isActive: Boolean = true,
    @Json(name = "is_ab_test")        val isAbTest: Boolean = false,
    @Json(name = "ab_variant")        val abVariant: String? = null,
    @Json(name = "cooldown_days")     val cooldownDays: Int = 30,
    @Json(name = "created_at")        val createdAt: String? = null,
    @Json(name = "updated_at")        val updatedAt: String? = null
) {
    val userTypeEnum  get() = UserType.from(userType)
    val triggerTypeEnum get() = TriggerType.from(triggerType)
}

// ── Question ──────────────────────────────────────────────────────────────────
@JsonClass(generateAdapter = true)
data class Question(
    val id: String,
    val text: String,
    @Json(name = "question_type")  val questionType: String,
    val options: List<String> = emptyList(),   // for MULTIPLE_CHOICE
    @Json(name = "is_required")    val isRequired: Boolean = false,
    @Json(name = "has_comment")    val hasComment: Boolean = false,
    val order: Int = 0
) {
    val type get() = QuestionType.from(questionType)
}

// ── User Questionnaire State ──────────────────────────────────────────────────
@JsonClass(generateAdapter = true)
data class QuestionnaireUserState(
    val id: String? = null,
    @Json(name = "user_id")            val userId: String,
    @Json(name = "questionnaire_id")   val questionnaireId: String,
    @Json(name = "trigger_type")       val triggerType: String,
    val status: String = "pending",    // pending, shown, completed, dismissed, snoozed, expired
    @Json(name = "shown_at")           val shownAt: String? = null,
    @Json(name = "completed_at")       val completedAt: String? = null,
    @Json(name = "dismissed_at")       val dismissedAt: String? = null,
    @Json(name = "snoozed_until")      val snoozedUntil: String? = null,
    @Json(name = "snooze_count")       val snoozeCount: Int = 0,
    @Json(name = "created_at")         val createdAt: String? = null,
    @Json(name = "updated_at")         val updatedAt: String? = null
) {
    val triggerEnum get() = TriggerType.from(triggerType)
    val isReadyToShow: Boolean get() {
        if (status == "completed" || status == "expired") return false
        if (snoozedUntil != null) {
            return try {
                val sdf = java.text.SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss", java.util.Locale.US)
                val snoozeMs = sdf.parse(snoozedUntil.take(19))?.time ?: 0L
                System.currentTimeMillis() >= snoozeMs
            } catch (e: Exception) { true }
        }
        return true
    }
}

// ── Questionnaire Response ────────────────────────────────────────────────────
@JsonClass(generateAdapter = true)
data class QuestionnaireResponse(
    val id: String? = null,
    @Json(name = "user_id")           val userId: String,
    @Json(name = "questionnaire_id")  val questionnaireId: String,
    @Json(name = "question_id")       val questionId: String,
    @Json(name = "question_text")     val questionText: String,
    @Json(name = "question_type")     val questionType: String,
    @Json(name = "answer_text")       val answerText: String? = null,
    @Json(name = "answer_rating")     val answerRating: Int? = null,
    @Json(name = "answer_choices")    val answerChoices: List<String> = emptyList(),
    @Json(name = "answer_bool")       val answerBool: Boolean? = null,
    val comment: String? = null,
    @Json(name = "session_id")        val sessionId: String? = null,
    @Json(name = "created_at")        val createdAt: String? = null
)

// ── Questionnaire Trigger Config ──────────────────────────────────────────────
@JsonClass(generateAdapter = true)
data class QuestionnaireTrigger(
    val id: String? = null,
    @Json(name = "questionnaire_id")  val questionnaireId: String,
    @Json(name = "trigger_type")      val triggerType: String,
    @Json(name = "user_type")         val userType: String = "all",
    @Json(name = "conditions")        val conditions: TriggerConditions = TriggerConditions(),
    @Json(name = "priority")          val priority: Int = 5,
    @Json(name = "is_active")         val isActive: Boolean = true,
    @Json(name = "created_at")        val createdAt: String? = null
)

@JsonClass(generateAdapter = true)
data class TriggerConditions(
    @Json(name = "min_sessions")           val minSessions: Int? = null,
    @Json(name = "min_actions")            val minActions: Int? = null,
    @Json(name = "min_account_age_days")   val minAccountAgeDays: Int? = null,
    @Json(name = "min_trust_score")        val minTrustScore: Int? = null,
    @Json(name = "min_seller_level")       val minSellerLevel: Int? = null,
    @Json(name = "max_snooze_count")       val maxSnoozeCount: Int = 3,
    @Json(name = "cooldown_days")          val cooldownDays: Int = 30,
    @Json(name = "require_purchase")       val requirePurchase: Boolean = false,
    @Json(name = "require_listing")        val requireListing: Boolean = false
)

// ── Value Insight (aggregated analytics) ─────────────────────────────────────
@JsonClass(generateAdapter = true)
data class ValueInsight(
    val id: String? = null,
    @Json(name = "insight_type")        val insightType: String,  // product_improvement, trust_issue, marketplace_quality, seller_satisfaction, buyer_satisfaction
    @Json(name = "questionnaire_id")    val questionnaireId: String? = null,
    val period: String? = null,         // YYYY-MM
    val score: Float = 0f,              // 0-100
    @Json(name = "response_count")      val responseCount: Int = 0,
    @Json(name = "avg_rating")          val avgRating: Float = 0f,
    @Json(name = "top_complaints")      val topComplaints: List<String> = emptyList(),
    @Json(name = "top_requests")        val topRequests: List<String> = emptyList(),
    @Json(name = "sentiment_positive")  val sentimentPositive: Float = 0f,
    @Json(name = "sentiment_negative")  val sentimentNegative: Float = 0f,
    @Json(name = "drop_off_rate")       val dropOffRate: Float = 0f,
    @Json(name = "response_rate")       val responseRate: Float = 0f,
    @Json(name = "created_at")          val createdAt: String? = null
)

// ── Analytics Summary ─────────────────────────────────────────────────────────
data class QuestionnaireAnalytics(
    val totalShown: Int = 0,
    val totalCompleted: Int = 0,
    val totalDismissed: Int = 0,
    val totalSnoozed: Int = 0,
    val responseRate: Float = 0f,
    val dropOffRate: Float = 0f,
    val avgRating: Float = 0f,
    val sellerSatisfactionScore: Float = 0f,
    val buyerSatisfactionScore: Float = 0f,
    val marketplaceQualityScore: Float = 0f,
    val topComplaints: List<String> = emptyList(),
    val topRequests: List<String> = emptyList()
)

// ── Local Pending Answer ─────────────────────────────────────────────────────
data class PendingAnswer(
    val questionId: String,
    val questionText: String,
    val questionType: QuestionType,
    var answerText: String? = null,
    var answerRating: Int? = null,
    var answerChoices: List<String> = emptyList(),
    var answerBool: Boolean? = null,
    var comment: String? = null
) {
    val isAnswered: Boolean get() = answerText != null || answerRating != null ||
            answerChoices.isNotEmpty() || answerBool != null
}

// ── UI State ──────────────────────────────────────────────────────────────────
data class QuestionnaireUiState(
    val activeQuestionnaire: QuestionnaireTemplate? = null,
    val currentQuestionIndex: Int = 0,
    val pendingAnswers: List<PendingAnswer> = emptyList(),
    val isLoading: Boolean = false,
    val isSubmitting: Boolean = false,
    val isCompleted: Boolean = false,
    val isDismissed: Boolean = false,
    val error: String? = null,
    val showSnoozePicker: Boolean = false,
    val userState: QuestionnaireUserState? = null
) {
    val currentQuestion get() = activeQuestionnaire?.questions?.getOrNull(currentQuestionIndex)
    val totalQuestions get() = activeQuestionnaire?.questions?.size ?: 0
    val progress get() = if (totalQuestions > 0) (currentQuestionIndex + 1).toFloat() / totalQuestions else 0f
    val isLastQuestion get() = currentQuestionIndex >= totalQuestions - 1
    val currentAnswer get() = pendingAnswers.getOrNull(currentQuestionIndex)
    val canProceed get() = currentQuestion?.isRequired == false || currentAnswer?.isAnswered == true
}

// ── Predefined questionnaire templates ────────────────────────────────────────
object QuestionnaireTemplates {

    val SELLER_EXPERIENCE = QuestionnaireTemplate(
        title = "Quick Seller Check-In",
        description = "Help us improve Sellora for sellers",
        userType = "seller",
        triggerType = "first_listing",
        questions = listOf(
            Question("s1", "How easy was it to list your first product?", "rating_scale", isRequired = true),
            Question("s2", "Did you experience any issues with the listing process?", "yes_no", hasComment = true),
            Question("s3", "Is our content moderation fair?", "multiple_choice",
                options = listOf("Too strict", "About right", "Not strict enough", "I haven't been flagged"), isRequired = true),
            Question("s4", "What features are missing for sellers?", "text_input"),
            Question("s5", "How likely are you to recommend Sellora to other sellers?", "rating_scale", isRequired = true),
            Question("s6", "Any other feedback?", "comment_box")
        ),
        cooldownDays = 30
    )

    val BUYER_EXPERIENCE = QuestionnaireTemplate(
        title = "How Was Your Experience?",
        description = "Quick feedback on your purchase",
        userType = "buyer",
        triggerType = "first_purchase",
        questions = listOf(
            Question("b1", "How easy was it to find what you were looking for?", "rating_scale", isRequired = true),
            Question("b2", "Did you trust the seller you purchased from?", "yes_no", isRequired = true),
            Question("b3", "Was the messaging system helpful?", "rating_scale"),
            Question("b4", "Did you encounter any scams or suspicious behaviour?", "yes_no", hasComment = true),
            Question("b5", "What can we improve for buyers?", "text_input"),
            Question("b6", "Overall, how satisfied are you with Sellora?", "rating_scale", isRequired = true)
        ),
        cooldownDays = 30
    )

    val NEW_USER_ONBOARDING = QuestionnaireTemplate(
        title = "Welcome to Sellora!",
        description = "Help us personalise your experience",
        userType = "new_user",
        triggerType = "days_usage_7",
        questions = listOf(
            Question("n1", "What brings you to Sellora?", "multiple_choice",
                options = listOf("Buying products", "Selling products", "Both", "Just browsing"), isRequired = true),
            Question("n2", "How did you hear about Sellora?", "multiple_choice",
                options = listOf("Social media", "Friend/family", "Search engine", "Advertisement", "Other")),
            Question("n3", "How easy was it to get started?", "rating_scale", isRequired = true),
            Question("n4", "What's one thing we could improve about onboarding?", "text_input")
        ),
        cooldownDays = 90
    )

    val RETURNING_USER_FEEDBACK = QuestionnaireTemplate(
        title = "30-Day Check-In",
        description = "How has your Sellora experience been?",
        userType = "all",
        triggerType = "days_usage_30",
        questions = listOf(
            Question("r1", "How satisfied are you with Sellora overall?", "rating_scale", isRequired = true),
            Question("r2", "How often do you use Sellora per week?", "multiple_choice",
                options = listOf("Daily", "3-5 times", "1-2 times", "Less often")),
            Question("r3", "Have you encountered any trust or safety issues?", "yes_no", hasComment = true),
            Question("r4", "What's the top feature you'd love to see added?", "text_input"),
            Question("r5", "Would you recommend Sellora to a friend?", "yes_no", isRequired = true)
        ),
        cooldownDays = 60
    )
}
