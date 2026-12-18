package com.misterio.curakid.feature.development

import androidx.annotation.StringRes
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.DirectionsRun
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Lightbulb
import androidx.compose.material.icons.filled.People
import androidx.compose.material.icons.filled.Psychology
import androidx.compose.material.icons.filled.RecordVoiceOver
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import com.misterio.core.domain.model.Question
import com.misterio.core.ui.theme.CurakidTheme

enum class MilestoneCategory(
    @param:StringRes val labelRes: Int,
    val getIconBg: @Composable () -> Color,
    val getIconTint: @Composable () -> Color
) {
    MOTOR(
        labelRes = R.string.milestone_motor,
        getIconBg = { CurakidTheme.colors.primaryContainer },
        getIconTint = { CurakidTheme.colors.primary }
    ),
    SPEECH(
        labelRes = R.string.milestone_speech,
        getIconBg = { CurakidTheme.colors.tertiaryContainer },
        getIconTint = { CurakidTheme.colors.tertiary }
    ),
    COGNITION(
        labelRes = R.string.milestone_cognition,
        getIconBg = { CurakidTheme.colors.secondaryContainer },
        getIconTint = { CurakidTheme.colors.secondary }
    ),
    SOCIAL(
        labelRes = R.string.milestone_social,
        getIconBg = { CurakidTheme.colors.tertiaryContainer },
        getIconTint = { CurakidTheme.colors.tertiary }
    ),
    SENSORY(
        labelRes = R.string.milestone_sensory,
        getIconBg = { CurakidTheme.colors.errorContainer },
        getIconTint = { CurakidTheme.colors.error }
    ),
    SELF_CARE(
        labelRes = R.string.milestone_self_care,
        getIconBg = { CurakidTheme.colors.secondaryContainer },
        getIconTint = { CurakidTheme.colors.secondary }
    );

    val icon: ImageVector
        get() = when (this) {
            MOTOR -> Icons.AutoMirrored.Filled.DirectionsRun
            SPEECH -> Icons.Default.RecordVoiceOver
            COGNITION -> Icons.Default.Psychology
            SOCIAL -> Icons.Default.People
            SENSORY -> Icons.Default.Lightbulb
            SELF_CARE -> Icons.Default.Check
        }

    companion object {
        fun fromDomain(domain: String): MilestoneCategory = when (domain.uppercase()) {
            "MOTOR_GROSS", "MOTOR_FINE" -> MOTOR
            "SPEECH" -> SPEECH
            "COGNITIVE" -> COGNITION
            "SOCIAL_EMOTIONAL" -> SOCIAL
            "SENSORY" -> SENSORY
            "SELF_CARE" -> SELF_CARE
            else -> MOTOR
        }
    }
}

@Immutable
data class MilestoneSummary(
    val totalQuestions: Int,
    val answeredYes: Int,
    val answeredPartial: Int,
    val answeredNo: Int
) {
    val completed get() = answeredYes + answeredPartial + answeredNo
    val progressFraction get() = if (totalQuestions == 0) 0f else completed.toFloat() / totalQuestions
}

fun List<Question>.toSummary(answers: List<AnswerUI>): MilestoneSummary = MilestoneSummary(
    totalQuestions = size,
    answeredYes = count { q -> answers.any { it.questionId == q.id && (it.option?.value == 100.0) } },
    answeredPartial = count { q -> answers.any { it.questionId == q.id && (it.option?.value == 50.0) } },
    answeredNo = count { q -> answers.any { it.questionId == q.id && (it.option?.value == 0.0) } }
)
