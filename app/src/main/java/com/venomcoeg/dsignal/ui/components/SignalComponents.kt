package com.venomcoeg.dsignal.ui.components

import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.venomcoeg.dsignal.model.MetricKind
import com.venomcoeg.dsignal.model.Quality
import com.venomcoeg.dsignal.ui.theme.AccentCyan
import com.venomcoeg.dsignal.ui.theme.BadRed
import com.venomcoeg.dsignal.ui.theme.BorderDark
import com.venomcoeg.dsignal.ui.theme.CardDark
import com.venomcoeg.dsignal.ui.theme.SignalGreen
import com.venomcoeg.dsignal.ui.theme.TextPrimary
import com.venomcoeg.dsignal.ui.theme.TextSecondary
import com.venomcoeg.dsignal.ui.theme.TrackDark
import com.venomcoeg.dsignal.ui.theme.WarnAmber
import java.util.Locale
import kotlin.math.roundToInt

fun qualityColor(quality: Quality): Color = when (quality) {
    Quality.EXCELLENT -> SignalGreen
    Quality.GOOD -> AccentCyan
    Quality.FAIR -> WarnAmber
    Quality.BAD -> BadRed
    Quality.NA -> TextSecondary
}

fun formatMetricValue(kind: MetricKind, value: Float?): String {
    if (value == null || value.isNaN()) return "--"
    return when (kind) {
        MetricKind.RSSI, MetricKind.RSRP -> value.roundToInt().toString()
        else -> String.format(Locale.US, "%.1f", value)
    }
}

/** Shared glass-style card used by every dashboard section. */
@Composable
fun GlassCard(
    modifier: Modifier = Modifier,
    containerColor: Color = CardDark,
    content: @Composable ColumnScope.() -> Unit,
) {
    Card(
        modifier = modifier.fillMaxWidth(),
        shape = RoundedCornerShape(18.dp),
        colors = CardDefaults.cardColors(containerColor = containerColor),
        border = androidx.compose.foundation.BorderStroke(1.dp, BorderDark),
        elevation = CardDefaults.cardElevation(defaultElevation = 0.dp),
        content = content,
    )
}

/** Small pill used for badges such as "4G+" or "B3". */
@Composable
fun Pill(
    text: String,
    modifier: Modifier = Modifier,
    foreground: Color = AccentCyan,
    background: Color = AccentCyan.copy(alpha = 0.12f),
    fontSize: TextUnit = TextUnit.Unspecified,
    horizontalPadding: Dp = 10.dp,
    overflow: TextOverflow = TextOverflow.Clip,
) {
    Box(
        modifier = modifier
            .clip(RoundedCornerShape(999.dp))
            .background(background)
            .padding(horizontal = horizontalPadding, vertical = 4.dp),
    ) {
        Text(
            text = text,
            color = foreground,
            style = MaterialTheme.typography.labelSmall,
            fontSize = fontSize,
            fontWeight = FontWeight.SemiBold,
            maxLines = 1,
            softWrap = false,
            overflow = overflow,
        )
    }
}

/** Animated 5-bar signal indicator. */
@Composable
fun SignalBars(
    level: Int,
    modifier: Modifier = Modifier,
    barColor: Color = SignalGreen,
) {
    Row(
        modifier = modifier,
        verticalAlignment = Alignment.Bottom,
        horizontalArrangement = Arrangement.spacedBy(5.dp),
    ) {
        for (index in 0 until 5) {
            val active = index < level
            val fraction by animateFloatAsState(
                targetValue = if (active) 1f else 0.16f,
                animationSpec = tween(
                    durationMillis = 420,
                    delayMillis = index * 70,
                    easing = FastOutSlowInEasing,
                ),
                label = "signalBar$index",
            )
            Box(
                modifier = Modifier
                    .width(11.dp)
                    .height(58.dp)
                    .clip(RoundedCornerShape(5.dp))
                    .background(TrackDark),
            ) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .fillMaxHeight(fraction)
                        .align(Alignment.BottomStart)
                        .background(
                            color = if (active) barColor else TextSecondary.copy(alpha = 0.22f),
                            shape = RoundedCornerShape(5.dp),
                        ),
                )
            }
        }
    }
}

/** One tile of the hero card footer (Cell ID / PCI / TAC / eNB). */
@Composable
fun RowScope.InfoTile(
    label: String,
    value: String?,
    weight: Float = 1f,
    valueColor: Color = TextPrimary,
) {
    Column(
        modifier = Modifier
            .weight(weight)
            .clip(RoundedCornerShape(12.dp))
            .background(TrackDark.copy(alpha = 0.55f))
            .padding(horizontal = 6.dp, vertical = 8.dp),
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall,
            color = TextSecondary,
            maxLines = 1,
            softWrap = false,
            overflow = TextOverflow.Ellipsis,
        )
        Spacer(modifier = Modifier.height(3.dp))
        Text(
            text = value ?: "--",
            fontSize = 12.sp,
            color = if (value == null) TextSecondary else valueColor,
            fontWeight = FontWeight.SemiBold,
            maxLines = 1,
            softWrap = false,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

/** One cell of the 2x2 metric grid with adaptive progress bar. */
@Composable
fun MetricCard(
    kind: MetricKind,
    value: Float?,
    modifier: Modifier = Modifier,
    labelOverride: String? = null,
) {
    val quality = kind.quality(value)
    val color = qualityColor(quality)

    GlassCard(modifier = modifier) {
        Column(modifier = Modifier.padding(8.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    text = labelOverride ?: kind.label,
                    style = MaterialTheme.typography.labelMedium,
                    color = TextSecondary,
                    modifier = Modifier.weight(1f),
                )
                Text(
                    text = quality.label,
                    style = MaterialTheme.typography.labelSmall,
                    color = color,
                    fontWeight = FontWeight.SemiBold,
                )
            }
            Spacer(modifier = Modifier.height(8.dp))
            Row(verticalAlignment = Alignment.Bottom) {
                Text(
                    text = formatMetricValue(kind, value),
                    fontSize = 13.sp,
                    fontWeight = FontWeight.Bold,
                    color = if (value == null) TextSecondary else TextPrimary,
                )
                Spacer(modifier = Modifier.width(4.dp))
                Text(
                    text = kind.unit,
                    style = MaterialTheme.typography.labelSmall,
                    color = TextSecondary,
                    modifier = Modifier.padding(bottom = 4.dp),
                )
            }
            Spacer(modifier = Modifier.height(10.dp))
            LinearProgressIndicator(
                progress = { kind.percent(value) / 100f },
                modifier = Modifier
                    .fillMaxWidth()
                    .height(7.dp)
                    .clip(RoundedCornerShape(4.dp)),
                color = color,
                trackColor = TrackDark,
            )
        }
    }
}

/** Amber guidance banner shown while the location toggle is off. */
@Composable
fun NoticeBanner(
    title: String,
    subtitle: String,
    actionLabel: String?,
    onAction: (() -> Unit)?,
    modifier: Modifier = Modifier,
) {
    Row(
        modifier = modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(16.dp))
            .background(WarnAmber.copy(alpha = 0.10f))
            .border(1.dp, WarnAmber.copy(alpha = 0.45f), RoundedCornerShape(16.dp))
            .padding(14.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = title,
                style = MaterialTheme.typography.titleSmall,
                color = WarnAmber,
                fontWeight = FontWeight.Bold,
            )
            Spacer(modifier = Modifier.height(3.dp))
            Text(
                text = subtitle,
                style = MaterialTheme.typography.bodySmall,
                color = TextPrimary.copy(alpha = 0.85f),
            )
        }
        if (actionLabel != null && onAction != null) {
            Spacer(modifier = Modifier.width(10.dp))
            Box(
                modifier = Modifier
                    .clip(RoundedCornerShape(10.dp))
                    .background(WarnAmber.copy(alpha = 0.18f))
                    .clickable(onClick = onAction)
                    .padding(horizontal = 12.dp, vertical = 8.dp),
            ) {
                Text(
                    text = actionLabel,
                    color = WarnAmber,
                    style = MaterialTheme.typography.labelMedium,
                    fontWeight = FontWeight.Bold,
                )
            }
        }
    }
}
