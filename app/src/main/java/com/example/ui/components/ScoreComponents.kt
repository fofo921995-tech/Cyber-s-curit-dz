package com.example.ui.components

import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.example.model.AuditSeverity
import com.example.ui.theme.JetBrainsMonoFontFamily
import com.example.ui.theme.WebGuardColors
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@Composable
fun gradeAccentColor(grade: String): Color {
    val semantic = WebGuardColors.semantic
    return when (grade) {
        "A+", "A" -> semantic.success
        "B" -> semantic.info
        "C", "D" -> semantic.warning
        else -> MaterialTheme.colorScheme.error
    }
}

@Composable
fun gradeContainerColor(grade: String): Color {
    val semantic = WebGuardColors.semantic
    return when (grade) {
        "A+", "A" -> semantic.successContainer
        "B" -> semantic.infoContainer
        "C", "D" -> semantic.warningContainer
        else -> MaterialTheme.colorScheme.errorContainer
    }
}

@Composable
fun severityColors(severity: AuditSeverity): Pair<Color, Color> {
    val semantic = WebGuardColors.semantic
    return when (severity) {
        AuditSeverity.PASS -> semantic.success to semantic.successContainer
        AuditSeverity.LOW -> semantic.info to semantic.infoContainer
        AuditSeverity.MEDIUM -> semantic.warning to semantic.warningContainer
        AuditSeverity.HIGH, AuditSeverity.CRITICAL ->
            MaterialTheme.colorScheme.error to MaterialTheme.colorScheme.errorContainer
    }
}

@Composable
fun SecurityScoreGauge(
    score: Int,
    grade: String,
    modifier: Modifier = Modifier,
    size: Dp = 148.dp
) {
    var targetProgress by remember(score) { mutableStateOf(0f) }
    LaunchedEffect(score) {
        targetProgress = (score.coerceIn(0, 100) / 100f)
    }
    val animatedProgress by animateFloatAsState(
        targetValue = targetProgress,
        animationSpec = tween(durationMillis = 850, easing = FastOutSlowInEasing),
        label = "score_gauge_progress"
    )

    val accent = gradeAccentColor(grade)
    val trackColor = MaterialTheme.colorScheme.outlineVariant

    Box(
        modifier = modifier.size(size),
        contentAlignment = Alignment.Center
    ) {
        Canvas(modifier = Modifier.fillMaxSize()) {
            val strokeWidth = 12.dp.toPx()
            val inset = strokeWidth / 2f + 2.dp.toPx()
            val arcSize = Size(this.size.width - inset * 2f, this.size.height - inset * 2f)
            val topLeft = Offset(inset, inset)

            drawArc(
                color = trackColor,
                startAngle = 140f,
                sweepAngle = 260f,
                useCenter = false,
                topLeft = topLeft,
                size = arcSize,
                style = Stroke(width = strokeWidth, cap = StrokeCap.Round)
            )
            drawArc(
                brush = Brush.sweepGradient(
                    colors = listOf(accent.copy(alpha = 0.65f), accent, accent)
                ),
                startAngle = 140f,
                sweepAngle = 260f * animatedProgress,
                useCenter = false,
                topLeft = topLeft,
                size = arcSize,
                style = Stroke(width = strokeWidth, cap = StrokeCap.Round)
            )
        }
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Text(
                text = grade,
                style = MaterialTheme.typography.displayMedium,
                color = accent
            )
            Text(
                text = "$score / 100",
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}

@Composable
fun GradeBadge(
    grade: String,
    modifier: Modifier = Modifier,
    size: Dp = 46.dp
) {
    val accent = gradeAccentColor(grade)
    val bg = gradeContainerColor(grade)
    Surface(
        modifier = modifier.size(size),
        shape = RoundedCornerShape(14.dp),
        color = bg,
        border = BorderStroke(1.dp, accent.copy(alpha = 0.45f))
    ) {
        Box(contentAlignment = Alignment.Center) {
            Text(
                text = grade,
                style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.Bold),
                color = accent
            )
        }
    }
}

@Composable
fun SeverityChip(
    severity: AuditSeverity,
    modifier: Modifier = Modifier
) {
    val (fg, bg) = severityColors(severity)
    Surface(
        modifier = modifier,
        shape = RoundedCornerShape(8.dp),
        color = bg
    ) {
        Text(
            text = severity.labelFr,
            style = MaterialTheme.typography.labelMedium,
            color = fg,
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
        )
    }
}

@Composable
fun CodeSnippetBox(
    code: String,
    modifier: Modifier = Modifier,
    label: String? = null,
    testTag: String = "copy_snippet_button"
) {
    @Suppress("DEPRECATION")
    val clipboard = LocalClipboardManager.current
    val scope = rememberCoroutineScope()
    var copied by remember { mutableStateOf(false) }

    Surface(
        modifier = modifier.fillMaxWidth(),
        shape = RoundedCornerShape(12.dp),
        color = MaterialTheme.colorScheme.background,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
    ) {
        Column(modifier = Modifier.fillMaxWidth()) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(MaterialTheme.colorScheme.surfaceContainer)
                    .padding(start = 12.dp, end = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Text(
                    text = label ?: "Configuration",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                IconButton(
                    onClick = {
                        clipboard.setText(AnnotatedString(code))
                        copied = true
                        scope.launch {
                            delay(1800)
                            copied = false
                        }
                    },
                    modifier = Modifier.testTag(testTag)
                ) {
                    Icon(
                        imageVector = if (copied) Icons.Rounded.Check else Icons.Rounded.ContentCopy,
                        contentDescription = if (copied) "Copié" else "Copier le code",
                        tint = if (copied) WebGuardColors.semantic.success else MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(18.dp)
                    )
                }
            }
            Text(
                text = code,
                style = MaterialTheme.typography.labelSmall.copy(
                    fontFamily = JetBrainsMonoFontFamily,
                    lineHeight = MaterialTheme.typography.bodySmall.lineHeight
                ),
                color = MaterialTheme.colorScheme.onSurface,
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(12.dp)
            )
        }
    }
}

fun formatAuditTimestamp(timestampMs: Long): String {
    val formatter = SimpleDateFormat("dd MMM · HH:mm", Locale.FRANCE)
    return formatter.format(Date(timestampMs))
}
