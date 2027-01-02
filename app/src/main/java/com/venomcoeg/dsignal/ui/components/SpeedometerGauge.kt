package com.venomcoeg.dsignal.ui.components

import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.venomcoeg.dsignal.model.SpeedTestPhase
import com.venomcoeg.dsignal.ui.theme.AccentCyan
import com.venomcoeg.dsignal.ui.theme.BorderDark
import com.venomcoeg.dsignal.ui.theme.SignalGreen
import com.venomcoeg.dsignal.ui.theme.TextPrimary
import com.venomcoeg.dsignal.ui.theme.TextSecondary
import com.venomcoeg.dsignal.ui.theme.TrackDark
import java.util.Locale
import kotlin.math.cos
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.math.sin

/** Speedtest.net-inspired dark cyber-tech gradients. */
private val NeonGreen = Color(0xFF00E676)
private val NeonCyan = Color(0xFF00E5FF)
private val NeonViolet = Color(0xFF7C4DFF)

private const val START_ANGLE = 150f
private const val SWEEP_ANGLE = 240f

private data class GaugePalette(
    val start: Color,
    val end: Color,
    val phaseColor: Color,
    val phaseLabel: String,
)

private val SCALE_LABELS = listOf(
    0f to "0",
    5f to "5",
    10f to "10",
    25f to "25",
    50f to "50",
    100f to "100",
    150f to "150",
    200f to "200+",
)

/**
 * Non-linear value → arc fraction anchors. 0-10 Mbps gets ~21% of the sweep,
 * 10-100 Mbps ~51% and 100-200+ Mbps the last ~28%, so low speeds and 100 Mbps+
 * connections both remain readable and proportional.
 */
private val MAP_ANCHORS = listOf(
    0f to 0f,
    1f to 0.05f,
    5f to 0.13f,
    10f to 0.21f,
    25f to 0.35f,
    50f to 0.50f,
    100f to 0.72f,
    150f to 0.87f,
    200f to 1f,
)

private val MINOR_TICK_VALUES = listOf(
    1f, 2.5f, 5f, 7.5f, 10f, 15f, 20f, 25f, 35f, 42.5f, 50f, 65f, 75f, 87.5f,
    100f, 112.5f, 125f, 137.5f, 150f, 162.5f, 175f, 187.5f, 200f,
)

private fun speedToFraction(speedMbps: Float): Float {
    val value = speedMbps.coerceAtLeast(0f)
    if (value >= MAP_ANCHORS.last().first) return 1f
    for (index in 0 until MAP_ANCHORS.size - 1) {
        val (v0, f0) = MAP_ANCHORS[index]
        val (v1, f1) = MAP_ANCHORS[index + 1]
        if (value <= v1) {
            val t = if (v1 > v0) ((value - v0) / (v1 - v0)).coerceIn(0f, 1f) else 0f
            return f0 + (f1 - f0) * t
        }
    }
    return 1f
}

/**
 * Neon speedometer gauge (~240° arc) with non-linear Mbps scale, glowing progress arc,
 * animated needle indicator and live phase label (PING / DOWNLOAD / UPLOAD / SELESAI).
 */
@Composable
fun SpeedometerGauge(
    speedMbps: Double,
    phase: SpeedTestPhase,
    pingMs: Double? = null,
    modifier: Modifier = Modifier,
) {
    val animatedSpeed by animateFloatAsState(
        targetValue = speedMbps.toFloat().coerceAtLeast(0f),
        animationSpec = tween(durationMillis = 180, easing = FastOutSlowInEasing),
        label = "gaugeSpeed",
    )
    val fraction = speedToFraction(animatedSpeed)

    val palette = when (phase) {
        SpeedTestPhase.PING -> GaugePalette(
            start = NeonCyan,
            end = NeonCyan,
            phaseColor = NeonCyan,
            phaseLabel = "PING",
        )
        SpeedTestPhase.DOWNLOAD -> GaugePalette(
            start = NeonGreen,
            end = NeonCyan,
            phaseColor = NeonGreen,
            phaseLabel = "DOWNLOAD",
        )
        SpeedTestPhase.UPLOAD -> GaugePalette(
            start = NeonCyan,
            end = NeonViolet,
            phaseColor = NeonViolet,
            phaseLabel = "UPLOAD",
        )
        SpeedTestPhase.DONE -> GaugePalette(
            start = NeonGreen,
            end = NeonCyan,
            phaseColor = NeonCyan,
            phaseLabel = "SELESAI",
        )
        SpeedTestPhase.IDLE -> GaugePalette(
            start = NeonCyan,
            end = NeonCyan,
            phaseColor = TextSecondary,
            phaseLabel = "SIAP",
        )
    }

    val textMeasurer = rememberTextMeasurer()
    val labelStyle = TextStyle(fontSize = 10.sp, fontWeight = FontWeight.SemiBold)

    Box(
        modifier = modifier
            .fillMaxWidth()
            .aspectRatio(1.42f),
        contentAlignment = Alignment.Center,
    ) {
        Canvas(modifier = Modifier.fillMaxSize()) {
            val width = size.width
            val height = size.height
            val center = Offset(width / 2f, height * 0.65f)
            val strokePx = 12.dp.toPx()
            val radius = min(width * 0.36f, height * 0.52f)
            val arcSize = Size(radius * 2f, radius * 2f)
            val arcTopLeft = Offset(center.x - radius, center.y - radius)

            // Subtle outer glow + dark arc track.
            drawArc(
                color = BorderDark.copy(alpha = 0.35f),
                startAngle = START_ANGLE,
                sweepAngle = SWEEP_ANGLE,
                useCenter = false,
                topLeft = arcTopLeft,
                size = arcSize,
                style = Stroke(width = strokePx * 1.9f, cap = StrokeCap.Round),
            )
            drawArc(
                color = TrackDark,
                startAngle = START_ANGLE,
                sweepAngle = SWEEP_ANGLE,
                useCenter = false,
                topLeft = arcTopLeft,
                size = arcSize,
                style = Stroke(width = strokePx, cap = StrokeCap.Round),
            )

            // Major + minor ticks.
            val tickOuter = radius - strokePx / 2f - 2.dp.toPx()
            val majorLen = 8.dp.toPx()
            val minorLen = 4.dp.toPx()
            MINOR_TICK_VALUES.forEach { value ->
                val isMajor = SCALE_LABELS.any { it.first == value }
                val tickFraction = speedToFraction(value)
                val angleRad = Math.toRadians((START_ANGLE + SWEEP_ANGLE * tickFraction).toDouble())
                val dir = Offset(cos(angleRad).toFloat(), sin(angleRad).toFloat())
                val tickInner = tickOuter - if (isMajor) majorLen else minorLen
                val lit = tickFraction <= fraction + 0.001f
                val tickColor = if (lit) {
                    lerp(palette.start, palette.end, tickFraction)
                } else {
                    TextSecondary.copy(alpha = if (isMajor) 0.6f else 0.28f)
                }
                drawLine(
                    color = tickColor,
                    start = center + dir * tickInner,
                    end = center + dir * tickOuter,
                    strokeWidth = if (isMajor) 2.dp.toPx() else 1.dp.toPx(),
                    cap = StrokeCap.Round,
                )
            }

            // Non-linear scale labels around the outside of the arc.
            val labelRadius = radius + 18.dp.toPx()
            SCALE_LABELS.forEach { (value, text) ->
                val labelFraction = if (value >= 200f) 1f else speedToFraction(value)
                val angleRad =
                    Math.toRadians((START_ANGLE + SWEEP_ANGLE * labelFraction).toDouble())
                val position = Offset(
                    center.x + cos(angleRad).toFloat() * labelRadius,
                    center.y + sin(angleRad).toFloat() * labelRadius,
                )
                val lit = labelFraction <= fraction + 0.001f
                val color = if (lit) {
                    lerp(palette.start, palette.end, labelFraction)
                } else {
                    TextSecondary.copy(alpha = 0.7f)
                }
                val layout = textMeasurer.measure(
                    text = text,
                    style = labelStyle.copy(color = color),
                )
                drawText(
                    textLayoutResult = layout,
                    topLeft = Offset(
                        position.x - layout.size.width / 2f,
                        position.y - layout.size.height / 2f,
                    ),
                )
            }

            // Active progress arc with neon glow layers.
            if (fraction > 0.001f) {
                val sweep = SWEEP_ANGLE * fraction
                val tailFraction = (START_ANGLE + SWEEP_ANGLE - 360f) / 360f // 30° / 360°
                val startFraction = START_ANGLE / 360f // 150° / 360°
                val wrapColor = lerp(palette.start, palette.end, 0.875f)

                fun arcBrush(alpha: Float): Brush = Brush.sweepGradient(
                    0f to wrapColor.copy(alpha = alpha),
                    tailFraction to palette.end.copy(alpha = alpha),
                    startFraction to palette.start.copy(alpha = alpha),
                    1f to wrapColor.copy(alpha = alpha),
                    center = center,
                )

                drawArc(
                    brush = arcBrush(0.12f),
                    startAngle = START_ANGLE,
                    sweepAngle = sweep,
                    useCenter = false,
                    topLeft = arcTopLeft,
                    size = arcSize,
                    style = Stroke(width = strokePx * 1.9f, cap = StrokeCap.Round),
                )
                drawArc(
                    brush = arcBrush(0.28f),
                    startAngle = START_ANGLE,
                    sweepAngle = sweep,
                    useCenter = false,
                    topLeft = arcTopLeft,
                    size = arcSize,
                    style = Stroke(width = strokePx * 1.45f, cap = StrokeCap.Round),
                )
                drawArc(
                    brush = arcBrush(1f),
                    startAngle = START_ANGLE,
                    sweepAngle = sweep,
                    useCenter = false,
                    topLeft = arcTopLeft,
                    size = arcSize,
                    style = Stroke(width = strokePx, cap = StrokeCap.Round),
                )
            }

            // Glowing needle / indicator at the active arc position.
            val tipAngleRad = Math.toRadians((START_ANGLE + SWEEP_ANGLE * fraction).toDouble())
            val tipDir = Offset(cos(tipAngleRad).toFloat(), sin(tipAngleRad).toFloat())
            val tipCenter = center + tipDir * radius
            val tipColor = lerp(palette.start, palette.end, fraction)
            drawCircle(
                color = tipColor.copy(alpha = 0.18f),
                radius = strokePx * 1.35f,
                center = tipCenter,
            )
            drawCircle(
                color = tipColor.copy(alpha = 0.42f),
                radius = strokePx * 0.92f,
                center = tipCenter,
            )
            drawCircle(
                color = Color.White.copy(alpha = 0.95f),
                radius = strokePx * 0.42f,
                center = tipCenter,
            )
            drawCircle(
                color = tipColor,
                radius = strokePx * 0.26f,
                center = tipCenter,
            )
            drawLine(
                color = tipColor.copy(alpha = 0.85f),
                start = center + tipDir * (radius - strokePx * 2.15f),
                end = center + tipDir * (radius - strokePx * 0.45f),
                strokeWidth = 3.dp.toPx(),
                cap = StrokeCap.Round,
            )
        }

        // Center readout: big Mbps value + active phase label.
        Column(
            modifier = Modifier
                .align(Alignment.Center)
                .offset(y = 14.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Row(verticalAlignment = Alignment.Bottom) {
                Text(
                    text = String.format(Locale.US, "%.1f", animatedSpeed),
                    color = TextPrimary,
                    fontSize = 42.sp,
                    fontWeight = FontWeight.ExtraBold,
                    letterSpacing = (-1).sp,
                    maxLines = 1,
                    softWrap = false,
                    style = TextStyle(fontFeatureSettings = "tnum"),
                )
                Spacer(modifier = Modifier.width(5.dp))
                Text(
                    text = "Mbps",
                    color = TextSecondary,
                    fontSize = 12.sp,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                    softWrap = false,
                    modifier = Modifier.padding(bottom = 8.dp),
                )
            }
            Spacer(modifier = Modifier.height(2.dp))
            Box(
                modifier = Modifier
                    .clip(RoundedCornerShape(999.dp))
                    .background(palette.phaseColor.copy(alpha = 0.14f))
                    .border(
                        width = 1.dp,
                        color = palette.phaseColor.copy(alpha = 0.45f),
                        shape = RoundedCornerShape(999.dp),
                    )
                    .padding(horizontal = 12.dp, vertical = 3.dp),
            ) {
                Text(
                    text = palette.phaseLabel,
                    color = palette.phaseColor,
                    fontSize = 11.sp,
                    fontWeight = FontWeight.Bold,
                    letterSpacing = 1.1.sp,
                    maxLines = 1,
                    softWrap = false,
                )
            }
            if (pingMs != null) {
                Spacer(modifier = Modifier.height(4.dp))
                Text(
                    text = "PING ${pingMs.roundToInt()} ms",
                    color = TextSecondary,
                    fontSize = 10.sp,
                    fontWeight = FontWeight.SemiBold,
                    letterSpacing = 0.8.sp,
                    maxLines = 1,
                    softWrap = false,
                )
            }
        }
    }
}
