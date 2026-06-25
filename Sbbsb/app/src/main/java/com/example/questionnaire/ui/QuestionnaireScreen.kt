package com.example.questionnaire.ui

import androidx.compose.animation.*
import androidx.compose.animation.core.*
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.example.questionnaire.QuestionnaireViewModel
import com.example.questionnaire.models.*

// ============================================================================
// QUESTIONNAIRE UI — FULL-SCREEN MODAL + BOTTOM SHEET VARIANT
// ============================================================================

// ── Full-Screen Questionnaire Modal ──────────────────────────────────────────
@Composable
fun QuestionnaireModal(viewModel: QuestionnaireViewModel) {
    val state by viewModel.uiState.collectAsState()

    if (state.activeQuestionnaire == null || state.isCompleted || state.isDismissed) return

    Dialog(
        onDismissRequest = { viewModel.showSnoozePicker() },
        properties = DialogProperties(usePlatformDefaultWidth = false, dismissOnBackPress = true, dismissOnClickOutside = false)
    ) {
        QuestionnaireContent(
            state = state,
            onNext = { viewModel.nextQuestion() },
            onBack = { viewModel.previousQuestion() },
            onDismiss = { viewModel.showSnoozePicker() },
            onRating = { viewModel.setRatingAnswer(it) },
            onText = { viewModel.setTextAnswer(it) },
            onBool = { viewModel.setBoolAnswer(it) },
            onChoice = { viewModel.setChoiceAnswer(it) },
            onComment = { viewModel.setComment(it) }
        )
    }

    // Snooze picker overlay
    if (state.showSnoozePicker) {
        SnoozePicker(
            onSnooze = { viewModel.snooze(it) },
            onDismiss = { viewModel.dismiss() },
            onCancel = { viewModel.hideSnoozePicker() }
        )
    }

    // Completion screen overlay
    if (state.isCompleted) {
        QuestionnaireCompletionOverlay()
    }
}

// ── Core questionnaire content card ──────────────────────────────────────────
@Composable
private fun QuestionnaireContent(
    state: QuestionnaireUiState,
    onNext: () -> Unit,
    onBack: () -> Unit,
    onDismiss: () -> Unit,
    onRating: (Int) -> Unit,
    onText: (String) -> Unit,
    onBool: (Boolean) -> Unit,
    onChoice: (String) -> Unit,
    onComment: (String) -> Unit
) {
    val template = state.activeQuestionnaire ?: return
    val question = state.currentQuestion ?: return

    Surface(
        modifier = Modifier
            .fillMaxSize()
            .padding(0.dp),
        color = MaterialTheme.colorScheme.background
    ) {
        Column(Modifier.fillMaxSize()) {

            // ── Header ────────────────────────────────────────────────────────
            Surface(
                color = MaterialTheme.colorScheme.primary,
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(Modifier.padding(20.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            Text(
                                text = template.title,
                                style = MaterialTheme.typography.titleLarge,
                                fontWeight = FontWeight.Bold,
                                color = MaterialTheme.colorScheme.onPrimary
                            )
                            template.description?.let {
                                Text(it,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onPrimary.copy(alpha = 0.8f))
                            }
                        }
                        IconButton(onClick = onDismiss) {
                            Icon(Icons.Default.Close, contentDescription = "Dismiss",
                                tint = MaterialTheme.colorScheme.onPrimary)
                        }
                    }
                    Spacer(Modifier.height(12.dp))

                    // Progress bar
                    Text(
                        text = "Question ${state.currentQuestionIndex + 1} of ${state.totalQuestions}",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onPrimary.copy(alpha = 0.7f)
                    )
                    Spacer(Modifier.height(4.dp))
                    LinearProgressIndicator(
                        progress = { state.progress },
                        modifier = Modifier.fillMaxWidth().height(4.dp).clip(RoundedCornerShape(2.dp)),
                        color = MaterialTheme.colorScheme.onPrimary,
                        trackColor = MaterialTheme.colorScheme.onPrimary.copy(alpha = 0.3f)
                    )
                }
            }

            // ── Question body ─────────────────────────────────────────────────
            AnimatedContent(
                targetState = state.currentQuestionIndex,
                transitionSpec = {
                    if (targetState > initialState)
                        slideInHorizontally { it } + fadeIn() togetherWith slideOutHorizontally { -it } + fadeOut()
                    else
                        slideInHorizontally { -it } + fadeIn() togetherWith slideOutHorizontally { it } + fadeOut()
                },
                label = "QuestionTransition"
            ) { _ ->
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .weight(1f)
                        .verticalScroll(rememberScrollState())
                        .padding(24.dp),
                    verticalArrangement = Arrangement.spacedBy(16.dp)
                ) {
                    // Required badge
                    if (question.isRequired) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Surface(
                                shape = RoundedCornerShape(4.dp),
                                color = MaterialTheme.colorScheme.errorContainer
                            ) {
                                Text("Required",
                                    modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onErrorContainer)
                            }
                        }
                    }

                    // Question text
                    Text(
                        text = question.text,
                        style = MaterialTheme.typography.headlineSmall,
                        fontWeight = FontWeight.SemiBold,
                        lineHeight = 30.sp
                    )

                    // Answer widget
                    val answer = state.currentAnswer
                    when (question.type) {
                        QuestionType.RATING_SCALE ->
                            RatingScaleWidget(
                                currentRating = answer?.answerRating ?: 0,
                                onRating = onRating
                            )
                        QuestionType.YES_NO ->
                            YesNoWidget(
                                current = answer?.answerBool,
                                onSelect = onBool
                            )
                        QuestionType.MULTIPLE_CHOICE ->
                            MultipleChoiceWidget(
                                options = question.options,
                                selected = answer?.answerChoices ?: emptyList(),
                                onToggle = onChoice
                            )
                        QuestionType.TEXT_INPUT ->
                            TextInputWidget(
                                value = answer?.answerText ?: "",
                                onValue = onText,
                                placeholder = "Type your answer…",
                                maxLines = 4
                            )
                        QuestionType.COMMENT_BOX ->
                            TextInputWidget(
                                value = answer?.answerText ?: "",
                                onValue = onText,
                                placeholder = "Leave a comment (optional)…",
                                maxLines = 6
                            )
                    }

                    // Optional comment box (for yes_no / multiple_choice with hasComment)
                    if (question.hasComment && question.type != QuestionType.COMMENT_BOX) {
                        Text("Add a comment (optional)",
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.6f))
                        TextInputWidget(
                            value = answer?.comment ?: "",
                            onValue = onComment,
                            placeholder = "Tell us more…",
                            maxLines = 3
                        )
                    }
                }
            }

            // ── Navigation buttons ─────────────────────────────────────────────
            Surface(
                shadowElevation = 8.dp,
                color = MaterialTheme.colorScheme.surface
            ) {
                Row(
                    Modifier.fillMaxWidth().padding(horizontal = 24.dp, vertical = 16.dp),
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    if (state.currentQuestionIndex > 0) {
                        OutlinedButton(onClick = onBack, modifier = Modifier.weight(1f)) {
                            Icon(Icons.Default.ArrowBack, contentDescription = null,
                                modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(4.dp))
                            Text("Back")
                        }
                    } else {
                        Spacer(Modifier.weight(1f))
                    }

                    Button(
                        onClick = onNext,
                        modifier = Modifier.weight(1f),
                        enabled = state.canProceed && !state.isSubmitting
                    ) {
                        if (state.isSubmitting) {
                            CircularProgressIndicator(
                                modifier = Modifier.size(16.dp),
                                color = MaterialTheme.colorScheme.onPrimary,
                                strokeWidth = 2.dp
                            )
                        } else {
                            Text(if (state.isLastQuestion) "Submit" else "Next")
                            Spacer(Modifier.width(4.dp))
                            Icon(
                                if (state.isLastQuestion) Icons.Default.Check else Icons.Default.ArrowForward,
                                contentDescription = null, modifier = Modifier.size(16.dp)
                            )
                        }
                    }
                }
            }
        }
    }
}

// ── Rating Scale Widget ───────────────────────────────────────────────────────
@Composable
fun RatingScaleWidget(currentRating: Int, onRating: (Int) -> Unit) {
    Column(
        modifier = Modifier.fillMaxWidth(),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Row(
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            (1..5).forEach { star ->
                val selected = star <= currentRating
                IconButton(
                    onClick = { onRating(star) },
                    modifier = Modifier.size(52.dp)
                ) {
                    Icon(
                        if (selected) Icons.Default.Star else Icons.Default.StarBorder,
                        contentDescription = "$star stars",
                        tint = if (selected) Color(0xFFFFB300) else MaterialTheme.colorScheme.onSurface.copy(alpha = 0.3f),
                        modifier = Modifier.size(40.dp)
                    )
                }
            }
        }
        if (currentRating > 0) {
            Spacer(Modifier.height(8.dp))
            Text(
                text = when (currentRating) {
                    1 -> "1 star — Very dissatisfied"
                    2 -> "2 stars — Dissatisfied"
                    3 -> "3 stars — Neutral"
                    4 -> "4 stars — Satisfied"
                    5 -> "5 stars — Very satisfied"
                    else -> ""
                },
                style = MaterialTheme.typography.bodyMedium,
                color = Color(0xFFFFB300),
                fontWeight = FontWeight.Medium
            )
        }
    }
}

// ── Yes/No Widget ─────────────────────────────────────────────────────────────
@Composable
fun YesNoWidget(current: Boolean?, onSelect: (Boolean) -> Unit) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        listOf(true to "Yes", false to "No").forEach { (value, label) ->
            val selected = current == value
            val color = if (value) Color(0xFF4CAF50) else Color(0xFFF44336)
            OutlinedButton(
                onClick = { onSelect(value) },
                modifier = Modifier.weight(1f).height(56.dp),
                colors = ButtonDefaults.outlinedButtonColors(
                    containerColor = if (selected) color.copy(alpha = 0.1f) else Color.Transparent
                ),
                border = BorderStroke(
                    width = if (selected) 2.dp else 1.dp,
                    color = if (selected) color else MaterialTheme.colorScheme.outline
                )
            ) {
                Icon(
                    if (value) Icons.Default.ThumbUp else Icons.Default.ThumbDown,
                    contentDescription = null,
                    tint = if (selected) color else MaterialTheme.colorScheme.onSurface.copy(alpha = 0.5f),
                    modifier = Modifier.size(18.dp)
                )
                Spacer(Modifier.width(8.dp))
                Text(label,
                    color = if (selected) color else MaterialTheme.colorScheme.onSurface,
                    fontWeight = if (selected) FontWeight.Bold else FontWeight.Normal)
            }
        }
    }
}

// ── Multiple Choice Widget ────────────────────────────────────────────────────
@Composable
fun MultipleChoiceWidget(
    options: List<String>,
    selected: List<String>,
    onToggle: (String) -> Unit
) {
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        options.forEach { option ->
            val isSelected = selected.contains(option)
            Surface(
                onClick = { onToggle(option) },
                shape = RoundedCornerShape(10.dp),
                color = if (isSelected) MaterialTheme.colorScheme.primaryContainer
                else MaterialTheme.colorScheme.surfaceVariant,
                border = if (isSelected) BorderStroke(2.dp, MaterialTheme.colorScheme.primary) else null,
                modifier = Modifier.fillMaxWidth()
            ) {
                Row(
                    Modifier.padding(horizontal = 16.dp, vertical = 14.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Box(
                        modifier = Modifier.size(20.dp)
                            .clip(CircleShape)
                            .background(
                                if (isSelected) MaterialTheme.colorScheme.primary
                                else MaterialTheme.colorScheme.outline.copy(alpha = 0.3f)
                            ),
                        contentAlignment = Alignment.Center
                    ) {
                        if (isSelected) {
                            Icon(Icons.Default.Check, contentDescription = null,
                                tint = MaterialTheme.colorScheme.onPrimary,
                                modifier = Modifier.size(12.dp))
                        }
                    }
                    Spacer(Modifier.width(12.dp))
                    Text(
                        text = option,
                        style = MaterialTheme.typography.bodyMedium,
                        color = if (isSelected) MaterialTheme.colorScheme.onPrimaryContainer
                        else MaterialTheme.colorScheme.onSurface,
                        fontWeight = if (isSelected) FontWeight.SemiBold else FontWeight.Normal
                    )
                }
            }
        }
    }
}

// ── Text Input Widget ─────────────────────────────────────────────────────────
@Composable
fun TextInputWidget(
    value: String,
    onValue: (String) -> Unit,
    placeholder: String,
    maxLines: Int = 4
) {
    OutlinedTextField(
        value = value,
        onValueChange = onValue,
        modifier = Modifier.fillMaxWidth(),
        placeholder = { Text(placeholder, fontStyle = FontStyle.Italic) },
        minLines = 3,
        maxLines = maxLines,
        shape = RoundedCornerShape(10.dp)
    )
}

// ── Snooze Picker Bottom Sheet ────────────────────────────────────────────────
@Composable
fun SnoozePicker(
    onSnooze: (SnoozeDuration) -> Unit,
    onDismiss: () -> Unit,
    onCancel: () -> Unit
) {
    Dialog(
        onDismissRequest = onCancel,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Surface(
            shape = RoundedCornerShape(topStart = 20.dp, topEnd = 20.dp),
            modifier = Modifier.fillMaxWidth().wrapContentHeight().padding(top = 300.dp)
        ) {
            Column(Modifier.padding(24.dp)) {
                Text("Remind me later?",
                    style = MaterialTheme.typography.titleLarge,
                    fontWeight = FontWeight.Bold)
                Text("We'll ask you again after your chosen time.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.6f))
                Spacer(Modifier.height(20.dp))

                SnoozeDuration.entries.forEach { duration ->
                    OutlinedButton(
                        onClick = { onSnooze(duration) },
                        modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp)
                    ) {
                        Icon(Icons.Default.Schedule, contentDescription = null,
                            modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(8.dp))
                        Text("Remind me in ${duration.label}")
                    }
                }

                Spacer(Modifier.height(8.dp))

                TextButton(onClick = onDismiss, modifier = Modifier.fillMaxWidth()) {
                    Text("Don't ask again for this survey",
                        color = MaterialTheme.colorScheme.error)
                }
                TextButton(onClick = onCancel, modifier = Modifier.fillMaxWidth()) {
                    Text("Cancel")
                }
            }
        }
    }
}

// ── Completion Screen ─────────────────────────────────────────────────────────
@Composable
fun QuestionnaireCompletionOverlay() {
    Dialog(
        onDismissRequest = {},
        properties = DialogProperties(usePlatformDefaultWidth = false, dismissOnClickOutside = false)
    ) {
        Surface(
            modifier = Modifier.fillMaxSize(),
            color = MaterialTheme.colorScheme.background
        ) {
            Column(
                Modifier.fillMaxSize().padding(32.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.Center
            ) {
                Box(
                    Modifier.size(96.dp).clip(CircleShape).background(Color(0xFF4CAF50)),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(Icons.Default.Check, contentDescription = null,
                        tint = Color.White, modifier = Modifier.size(56.dp))
                }
                Spacer(Modifier.height(24.dp))
                Text("Thank you!",
                    style = MaterialTheme.typography.headlineLarge,
                    fontWeight = FontWeight.ExtraBold)
                Spacer(Modifier.height(8.dp))
                Text("Your feedback helps us improve Sellora for everyone.",
                    style = MaterialTheme.typography.bodyLarge,
                    textAlign = TextAlign.Center,
                    color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.7f))
            }
        }
    }
}

// ── Inline Questionnaire Banner (non-full-screen option) ──────────────────────
@Composable
fun QuestionnaireBanner(
    title: String,
    description: String?,
    onTakeSurvey: () -> Unit,
    onDismiss: () -> Unit
) {
    Card(
        modifier = Modifier.fillMaxWidth().padding(16.dp),
        shape = RoundedCornerShape(12.dp),
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.secondaryContainer
        )
    ) {
        Row(Modifier.padding(16.dp), verticalAlignment = Alignment.CenterVertically) {
            Icon(Icons.Default.QuestionAnswer, contentDescription = null,
                tint = MaterialTheme.colorScheme.secondary,
                modifier = Modifier.size(32.dp))
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                Text(title, fontWeight = FontWeight.Bold,
                    style = MaterialTheme.typography.bodyLarge)
                description?.let {
                    Text(it, style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSecondaryContainer.copy(alpha = 0.7f))
                }
            }
            Spacer(Modifier.width(8.dp))
            Column(horizontalAlignment = Alignment.End) {
                Button(
                    onClick = onTakeSurvey,
                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp)
                ) {
                    Text("Take Survey", fontSize = 12.sp)
                }
                TextButton(
                    onClick = onDismiss,
                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 2.dp)
                ) {
                    Text("Later", fontSize = 11.sp,
                        color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.5f))
                }
            }
        }
    }
}
