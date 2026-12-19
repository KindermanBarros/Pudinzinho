package com.kinderman.pudinzinho.ui.home

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.TextAutoSize
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.kinderman.pudinzinho.R
import com.kinderman.pudinzinho.core.Couple
import com.kinderman.pudinzinho.core.ListeningRank
import com.kinderman.pudinzinho.core.MonthlyListeningTrend
import com.kinderman.pudinzinho.core.Partner
import com.kinderman.pudinzinho.core.WeeklyListeningTrend
import com.kinderman.pudinzinho.core.WeeklyRecap
import com.kinderman.pudinzinho.core.WeeklyRecapComparison
import com.kinderman.pudinzinho.ui.components.memoryFrost
import com.kinderman.pudinzinho.ui.theme.Pixelify
import java.text.NumberFormat
import java.time.format.TextStyle
import java.util.Locale

private val BarRoseDark = Color(0xFFF06292)
private val BarRoseLight = Color(0xFFD84374)
private val BarCoralDark = Color(0xFFFF8F5C)
private val BarCoralLight = Color(0xFFE06434)
private val BarOrchidDark = Color(0xFFA778E8)
private val BarOrchidLight = Color(0xFF7B4AC2)
private val BarMintDark = Color(0xFF4CD995)
private val BarMintLight = Color(0xFF229964)

private val PtBrLocale = Locale.forLanguageTag("pt-BR")

/** Glowing hero card for observed listening minutes, inspired by Spotify Wrapped's Minutes Listened. */
@Composable
internal fun HeroMinutesCard(
    eyebrow: String,
    comparison: WeeklyRecapComparison,
    peerName: String?,
    hasData: Boolean,
    modifier: Modifier = Modifier,
) {
    val dark = MaterialTheme.colorScheme.background.luminance() < 0.5f
    val primary = MaterialTheme.colorScheme.primary
    val warmGlow = if (dark) Color(0xFFFF9A8B) else primary
    val coolGlow = if (dark) BarOrchidDark else MaterialTheme.colorScheme.secondary
    val numberText = remember(comparison.minutes.self) {
        NumberFormat.getIntegerInstance(PtBrLocale).format(comparison.minutes.self)
    }

    Column(
        modifier = modifier
            .fillMaxWidth()
            .memoryFrost(RoundedCornerShape(28.dp), primary)
            .drawBehind {
                drawRect(
                    Brush.radialGradient(
                        colors = listOf(
                            warmGlow.copy(alpha = if (dark) 0.34f else 0.18f),
                            Color.Transparent,
                        ),
                        center = Offset(size.width * 0.5f, size.height * 0.44f),
                        radius = size.maxDimension * 0.65f,
                    ),
                )
                drawRect(
                    Brush.radialGradient(
                        colors = listOf(
                            coolGlow.copy(alpha = if (dark) 0.22f else 0.12f),
                            Color.Transparent,
                        ),
                        center = Offset(size.width * 0.85f, size.height * 0.88f),
                        radius = size.maxDimension * 0.55f,
                    ),
                )
            }
            .padding(horizontal = 22.dp, vertical = 24.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Text(
            text = eyebrow,
            style = MaterialTheme.typography.labelMedium.copy(
                letterSpacing = 2.sp,
                fontWeight = FontWeight.Bold,
            ),
            color = if (dark) Color(0xFFFFB5A7) else primary,
            textAlign = TextAlign.Center,
        )
        if (!hasData) {
            Text(
                text = "0",
                style = MaterialTheme.typography.displaySmall.copy(
                    fontFamily = Pixelify,
                    fontWeight = FontWeight.Bold,
                    fontSize = 56.sp,
                ),
                color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.45f),
            )
            Text(
                text = stringResource(R.string.sdk_stats_empty),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center,
            )
        } else {
            Text(
                text = numberText,
                style = MaterialTheme.typography.displaySmall.copy(
                    fontFamily = Pixelify,
                    fontWeight = FontWeight.Bold,
                    fontSize = 64.sp,
                    lineHeight = 68.sp,
                    letterSpacing = (-1.5).sp,
                ),
                color = if (dark) Color(0xFFFFC1B6) else primary,
                maxLines = 1,
            )
            Text(
                text = stringResource(R.string.home_minutes_unit),
                style = MaterialTheme.typography.labelLarge,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Spacer(Modifier.height(2.dp))
            val delta = comparison.minutes.percentDelta
            val caption = when {
                comparison.hasPeerData && peerName != null && delta != null && delta > 0 ->
                    stringResource(R.string.home_minutes_compare_ahead, delta, peerName)
                comparison.hasPeerData && peerName != null && delta != null && delta < 0 ->
                    stringResource(R.string.home_minutes_compare_behind, peerName, -delta)
                comparison.hasPeerData && peerName != null && delta == 0 ->
                    stringResource(R.string.home_minutes_compare_tied, peerName)
                else -> stringResource(
                    R.string.home_minutes_solo_summary,
                    comparison.activeDays.self.toInt(),
                    comparison.peakHour,
                )
            }
            Text(
                text = caption,
                style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.Medium),
                color = MaterialTheme.colorScheme.onSurface,
                textAlign = TextAlign.Center,
            )
            if (comparison.hasPeerData && comparison.combinedMinutes > 0) {
                Box(
                    Modifier
                        .padding(top = 4.dp)
                        .clip(RoundedCornerShape(50))
                        .background(primary.copy(alpha = if (dark) 0.18f else 0.12f))
                        .border(1.dp, primary.copy(alpha = 0.28f), RoundedCornerShape(50))
                        .padding(horizontal = 12.dp, vertical = 5.dp),
                ) {
                    Text(
                        text = stringResource(R.string.home_minutes_combined, comparison.combinedMinutes),
                        style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold),
                        color = primary,
                    )
                }
            }
        }
    }
}

private fun comparisonColors(dark: Boolean): List<Color> = if (dark) {
    listOf(BarRoseDark, BarCoralDark, BarOrchidDark, BarMintDark)
} else {
    listOf(BarRoseLight, BarCoralLight, BarOrchidLight, BarMintLight)
}

@Composable
internal fun WeeklyListeningChart(trend: WeeklyListeningTrend, modifier: Modifier = Modifier) {
    val colors = MaterialTheme.colorScheme
    val accents = comparisonColors(colors.background.luminance() < 0.5f)
    val numbers = remember { NumberFormat.getIntegerInstance(PtBrLocale) }
    val metrics = listOf(
        R.string.home_weekly_plays to trend.plays,
        R.string.home_weekly_tracks to trend.uniqueTracks,
        R.string.home_weekly_artists to trend.uniqueArtists,
        R.string.home_weekly_albums to trend.uniqueAlbums,
    )
    val maxCount = metrics.maxOf { (_, metric) -> maxOf(metric.self, metric.peer ?: 0) }
        .coerceAtLeast(1)

    Column(
        modifier.fillMaxWidth()
            .memoryFrost(RoundedCornerShape(28.dp), colors.primary)
            .padding(vertical = 20.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Column(Modifier.padding(horizontal = 20.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text(stringResource(R.string.home_weekly_comparison), style = MaterialTheme.typography.headlineSmall)
            Text(
                stringResource(R.string.home_weekly_comparison_period),
                style = MaterialTheme.typography.labelMedium,
                color = colors.onSurfaceVariant,
            )
        }
        metrics.forEachIndexed { index, (label, metric) ->
            val count = numbers.format(metric.self)
            val delta = metric.percentDelta
            val stamp = if (delta == null) count else signedPercent(delta, numbers)
            Row(
                modifier = Modifier.fillMaxWidth().padding(end = 16.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                ListeningFigureBar(stamp, accents[index], 0.22f + 0.44f * metric.self / maxCount)
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                    Text(
                        text = stringResource(label, count),
                        style = MaterialTheme.typography.titleSmall,
                        color = colors.onSurface,
                    )
                    val previous = metric.peer
                    if (previous != null) {
                        Text(
                            stringResource(R.string.home_weekly_previous, numbers.format(previous)),
                            style = MaterialTheme.typography.labelSmall,
                            color = colors.onSurfaceVariant,
                        )
                    }
                    if (delta != null) {
                        Text(stamp, style = MaterialTheme.typography.labelSmall, color = colors.onSurfaceVariant)
                    }
                }
            }
        }
        if (trend.plays.peer == null) {
            Text(
                stringResource(R.string.home_weekly_no_baseline),
                modifier = Modifier.padding(horizontal = 20.dp),
                style = MaterialTheme.typography.bodySmall,
                color = colors.onSurfaceVariant,
            )
        }
    }
}

@Composable
private fun signedPercent(change: Int, numbers: NumberFormat): String {
    val value = numbers.format(change)
    return stringResource(R.string.home_monthly_percent, if (change > 0) "+$value" else value)
}

@Composable
private fun ListeningFigureBar(stamp: String, color: Color, fraction: Float) {
    Box(
        modifier = Modifier.fillMaxWidth(fraction)
            .height(52.dp)
            .clip(RoundedCornerShape(topEnd = 10.dp, bottomEnd = 10.dp))
            .background(color)
            .clearAndSetSemantics {},
        contentAlignment = Alignment.CenterStart,
    ) {
        Text(
            text = stamp,
            style = MaterialTheme.typography.displaySmall.copy(
                fontFamily = Pixelify,
                fontWeight = FontWeight.Bold,
                letterSpacing = (-1).sp,
                lineHeight = TextUnit.Unspecified,
            ),
            color = Color(0xFF1A1015).copy(alpha = 0.78f),
            maxLines = 1,
            autoSize = TextAutoSize.StepBased(minFontSize = 10.sp, maxFontSize = 42.sp),
            modifier = Modifier.padding(horizontal = 6.dp),
        )
    }
}

/** Monthly minutes with the oversized Pixelify figures from the Home comparison design. */
@Composable
internal fun MonthlyListeningChart(
    trend: MonthlyListeningTrend,
    partner: Partner?,
    modifier: Modifier = Modifier,
) {
    val dark = MaterialTheme.colorScheme.background.luminance() < 0.5f
    val colors = MaterialTheme.colorScheme
    val barColors = comparisonColors(dark)
    val months = trend.months.mapNotNull { month -> month.minutes?.let { month to it } }.asReversed()
    val maxMinutes = (months.maxOfOrNull { it.second } ?: 0L).coerceAtLeast(1L)
    val numbers = remember { NumberFormat.getIntegerInstance(PtBrLocale) }
    val name = when (partner) {
        Couple.lyndsay -> stringResource(R.string.home_monthly_marina)
        null -> stringResource(R.string.sdk_you)
        else -> partner.name
    }

    Column(
        modifier = modifier
            .fillMaxWidth()
            .memoryFrost(RoundedCornerShape(28.dp), colors.primary)
            .padding(vertical = 20.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Column(
            modifier = Modifier.padding(horizontal = 20.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            Text(
                stringResource(R.string.home_monthly_title, name),
                style = MaterialTheme.typography.headlineSmall,
            )
            Text(
                stringResource(R.string.home_monthly_period, trend.year.toString()),
                style = MaterialTheme.typography.labelMedium,
                color = colors.onSurfaceVariant,
            )
        }
        months.forEachIndexed { index, (point, minutes) ->
            val duration = numbers.format(minutes)
            val delta = point.percentChange
            val comparisonDays = point.comparisonDays
            val change = when {
                delta == null -> stringResource(R.string.home_monthly_no_baseline)
                delta > 0 -> stringResource(R.string.home_delta_up, numbers.format(delta))
                delta < 0 -> stringResource(R.string.home_delta_down, numbers.format(-delta))
                else -> stringResource(R.string.home_delta_even)
            }
            val stamp = if (delta == null) duration else signedPercent(delta, numbers)
            val color = barColors[index % barColors.size]
            val fraction = 0.22f + (minutes.toFloat() / maxMinutes) * 0.44f
            Row(
                modifier = Modifier.fillMaxWidth().padding(end = 16.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                ListeningFigureBar(stamp, color, fraction)
                Column(
                    modifier = Modifier.weight(1f),
                    verticalArrangement = Arrangement.spacedBy(3.dp),
                ) {
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        itemVerticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(
                            stringResource(R.string.home_monthly_minutes, duration),
                            style = MaterialTheme.typography.titleMedium.copy(fontFamily = Pixelify),
                            color = colors.onSurface,
                        )
                        Text(
                            change,
                            style = MaterialTheme.typography.labelSmall,
                            color = if (dark && delta != null) color else colors.onSurfaceVariant,
                        )
                    }
                    Text(
                        point.month.month.getDisplayName(TextStyle.FULL, PtBrLocale).uppercase(PtBrLocale),
                        style = MaterialTheme.typography.labelSmall,
                        color = colors.onSurfaceVariant,
                    )
                    if (delta != null && comparisonDays != null) {
                        Text(
                            stringResource(R.string.home_monthly_comparison_days, comparisonDays),
                            style = MaterialTheme.typography.labelSmall,
                            color = colors.onSurfaceVariant,
                        )
                    }
                }
            }
        }
        Text(
            text = stringResource(
                if (months.isEmpty()) R.string.home_monthly_empty else R.string.home_monthly_coverage,
            ),
            style = MaterialTheme.typography.bodySmall,
            color = colors.onSurfaceVariant,
            modifier = Modifier.padding(horizontal = 20.dp),
        )
    }
}

/** Seven-day vertical pill equalizer chart with active days and peak hour badges. */
@Composable
internal fun WeeklyRhythmEqualizerCard(
    dailyPlays: List<Int>,
    peakHour: Int,
    modifier: Modifier = Modifier,
) {
    val dark = MaterialTheme.colorScheme.background.luminance() < 0.5f
    val primary = MaterialTheme.colorScheme.primary
    val activeDays = dailyPlays.count { it > 0 }
    val maxDay = (dailyPlays.maxOrNull() ?: 0).coerceAtLeast(1)

    Column(
        modifier = modifier
            .fillMaxWidth()
            .memoryFrost(RoundedCornerShape(26.dp), primary)
            .padding(20.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        Row(
            Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Text(
                text = stringResource(R.string.home_rhythm_title),
                style = MaterialTheme.typography.titleMedium.copy(fontFamily = Pixelify),
                modifier = Modifier.weight(1f),
            )
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                StatChip(stringResource(R.string.home_rhythm_active_days, activeDays), primary, dark)
                StatChip(stringResource(R.string.home_rhythm_peak_hour, peakHour), MaterialTheme.colorScheme.secondary, dark)
            }
        }
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.Bottom,
        ) {
            dailyPlays.forEachIndexed { index, count ->
                val daysAgo = dailyPlays.lastIndex - index
                val isToday = daysAgo == 0
                val dayLabel = when (daysAgo) {
                    0 -> stringResource(R.string.home_day_short_today)
                    1 -> stringResource(R.string.home_day_short_yesterday)
                    else -> stringResource(R.string.home_day_short_ago, daysAgo)
                }
                val fraction = if (count > 0) (0.16f + (count.toFloat() / maxDay) * 0.84f) else 0f
                Column(
                    modifier = Modifier.weight(1f),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    Text(
                        text = if (count > 0) "$count" else "",
                        style = MaterialTheme.typography.labelSmall.copy(
                            fontFamily = Pixelify,
                            fontWeight = if (isToday) FontWeight.Bold else FontWeight.Normal,
                        ),
                        color = if (isToday) primary else MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(84.dp)
                            .clip(RoundedCornerShape(12.dp))
                            .background(MaterialTheme.colorScheme.onSurface.copy(alpha = if (dark) 0.08f else 0.06f)),
                        contentAlignment = Alignment.BottomCenter,
                    ) {
                        if (count > 0) {
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .fillMaxHeight(fraction)
                                    .clip(RoundedCornerShape(12.dp))
                                    .background(
                                        if (isToday) Brush.verticalGradient(listOf(BarRoseDark, primary))
                                        else Brush.verticalGradient(
                                            listOf(
                                                primary.copy(alpha = 0.72f),
                                                primary.copy(alpha = 0.35f),
                                            ),
                                        ),
                                    ),
                            )
                        } else {
                            Box(
                                Modifier
                                    .padding(bottom = 6.dp)
                                    .size(4.dp)
                                    .clip(CircleShape)
                                    .background(MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.35f)),
                            )
                        }
                    }
                    Text(
                        text = dayLabel,
                        style = MaterialTheme.typography.labelSmall,
                        color = if (isToday) primary else MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
        }
    }
}

/** Segmented podium card for Top Tracks, Artists and Albums. */
@Composable
internal fun SegmentedPodiumCard(
    title: String,
    tracks: List<ListeningRank>,
    artists: List<ListeningRank>,
    albums: List<ListeningRank>,
    modifier: Modifier = Modifier,
) {
    val tabs = listOf(
        stringResource(R.string.home_tab_tracks) to tracks,
        stringResource(R.string.home_tab_artists) to artists,
        stringResource(R.string.home_tab_albums) to albums,
    ).filter { it.second.isNotEmpty() }
    if (tabs.isEmpty()) return

    var selected by remember(tabs.size) { mutableIntStateOf(0) }
    val safeIndex = selected.coerceIn(0, tabs.lastIndex)
    val items = tabs[safeIndex].second
    val maxPlays = (items.maxOfOrNull { it.plays } ?: 1).coerceAtLeast(1)
    val dark = MaterialTheme.colorScheme.background.luminance() < 0.5f
    val primary = MaterialTheme.colorScheme.primary

    Column(
        modifier = modifier
            .fillMaxWidth()
            .memoryFrost(RoundedCornerShape(26.dp), primary)
            .padding(20.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        Text(
            text = title,
            style = MaterialTheme.typography.titleLarge.copy(fontFamily = Pixelify),
        )
        if (tabs.size > 1) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(50))
                    .background(MaterialTheme.colorScheme.onSurface.copy(alpha = if (dark) 0.08f else 0.06f))
                    .padding(4.dp),
                horizontalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                tabs.forEachIndexed { index, (label, _) ->
                    val active = index == safeIndex
                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .clip(RoundedCornerShape(50))
                            .background(if (active) primary else Color.Transparent)
                            .clickable { selected = index }
                            .padding(vertical = 8.dp),
                        contentAlignment = Alignment.Center,
                    ) {
                        Text(
                            text = label,
                            style = MaterialTheme.typography.labelMedium.copy(
                                fontWeight = if (active) FontWeight.Bold else FontWeight.Medium,
                            ),
                            color = if (active) MaterialTheme.colorScheme.onPrimary
                            else MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                        )
                    }
                }
            }
        }
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            items.forEachIndexed { index, item ->
                val fillFraction = (item.plays.toFloat() / maxPlays).coerceIn(0.12f, 1f)
                val isFirst = index == 0
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(if (isFirst) 18.dp else 14.dp))
                        .background(
                            if (isFirst) primary.copy(alpha = if (dark) 0.16f else 0.12f)
                            else MaterialTheme.colorScheme.onSurface.copy(alpha = if (dark) 0.05f else 0.04f),
                        )
                        .then(
                            if (isFirst) Modifier.border(
                                1.dp,
                                primary.copy(alpha = 0.35f),
                                RoundedCornerShape(18.dp),
                            ) else Modifier,
                        ),
                ) {
                    Box(
                        modifier = Modifier
                            .matchParentSize()
                            .fillMaxWidth(fillFraction)
                            .background(
                                primary.copy(
                                    alpha = when {
                                        isFirst && dark -> 0.18f
                                        isFirst -> 0.10f
                                        dark -> 0.09f
                                        else -> 0.06f
                                    },
                                ),
                            ),
                    )
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 14.dp, vertical = if (isFirst) 14.dp else 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        Box(
                            modifier = Modifier
                                .size(if (isFirst) 34.dp else 26.dp)
                                .clip(RoundedCornerShape(if (isFirst) 10.dp else 8.dp))
                                .background(
                                    if (isFirst) primary
                                    else MaterialTheme.colorScheme.surfaceVariant,
                                ),
                            contentAlignment = Alignment.Center,
                        ) {
                            Text(
                                text = "${index + 1}",
                                style = (if (isFirst) MaterialTheme.typography.titleMedium else MaterialTheme.typography.labelMedium)
                                    .copy(fontFamily = Pixelify, fontWeight = FontWeight.Bold),
                                color = if (isFirst) MaterialTheme.colorScheme.onPrimary
                                else MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                        Text(
                            text = item.name,
                            style = if (isFirst) MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold)
                            else MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurface,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f),
                        )
                        Text(
                            text = "${item.plays}×",
                            style = MaterialTheme.typography.labelLarge.copy(
                                fontFamily = Pixelify,
                                fontWeight = FontWeight.Bold,
                            ),
                            color = if (isFirst) primary else MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
            }
        }
    }
}

/** Clickable couple-comparison card on Home that opens the partner's dedicated weekly recap sub-screen. */
@Composable
internal fun PeerComparisonCard(
    selfName: String,
    peerName: String,
    comparison: WeeklyRecapComparison,
    peerHasData: Boolean,
    onOpenPeer: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val dark = MaterialTheme.colorScheme.background.luminance() < 0.5f
    val primary = MaterialTheme.colorScheme.primary
    val peerAccent = if (dark) BarCoralDark else BarCoralLight
    val selfShare = comparison.minutes.sharePercent ?: comparison.plays.sharePercent ?: 50
    val peerShare = (100 - selfShare).coerceIn(0, 100)

    Column(
        modifier = modifier
            .fillMaxWidth()
            .testTag("home-peer-comparison-card")
            .memoryFrost(RoundedCornerShape(26.dp), peerAccent)
            .clickable(onClick = onOpenPeer)
            .padding(20.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Row(
            Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(
                    text = stringResource(R.string.home_peer_card_eyebrow),
                    style = MaterialTheme.typography.labelSmall.copy(
                        letterSpacing = 1.6.sp,
                        fontWeight = FontWeight.Bold,
                    ),
                    color = peerAccent,
                )
                Text(
                    text = stringResource(R.string.home_peer_card_cta, peerName),
                    style = MaterialTheme.typography.titleLarge.copy(fontFamily = Pixelify),
                    color = MaterialTheme.colorScheme.onSurface,
                )
            }
            Box(
                modifier = Modifier
                    .size(36.dp)
                    .clip(CircleShape)
                    .background(peerAccent.copy(alpha = if (dark) 0.22f else 0.14f)),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    imageVector = Icons.AutoMirrored.Rounded.KeyboardArrowRight,
                    contentDescription = stringResource(R.string.home_peer_card_cta, peerName),
                    tint = peerAccent,
                )
            }
        }
        if (peerHasData) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(14.dp)
                    .clip(RoundedCornerShape(50))
                    .background(MaterialTheme.colorScheme.onSurface.copy(alpha = 0.08f)),
                horizontalArrangement = Arrangement.spacedBy(2.dp),
            ) {
                if (selfShare > 0) {
                    Box(
                        Modifier
                            .weight(selfShare.toFloat())
                            .fillMaxHeight()
                            .background(primary),
                    )
                }
                if (peerShare > 0) {
                    Box(
                        Modifier
                            .weight(peerShare.toFloat())
                            .fillMaxHeight()
                            .background(peerAccent),
                    )
                }
            }
            Text(
                text = stringResource(R.string.home_peer_card_share, selfName, selfShare, peerName, peerShare),
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurface,
            )
            Text(
                text = stringResource(R.string.home_peer_card_tap_hint),
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        } else {
            Text(
                text = stringResource(R.string.sdk_peer_empty),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

/** Dedicated full-screen sub-view showing the partner's weekly recap on demand. */
@Composable
internal fun PeerRecapDialog(
    selfName: String,
    peer: Partner,
    peerRecap: WeeklyRecap?,
    selfRecap: WeeklyRecap?,
    weeklyTrend: WeeklyListeningTrend?,
    monthlyTrend: MonthlyListeningTrend?,
    onDismiss: () -> Unit,
) {
    val peerName = peer.name
    val peerComparison = remember(peerRecap, selfRecap) {
        WeeklyRecapComparison.between(peerRecap, selfRecap)
    }
    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false),
    ) {
        Surface(
            modifier = Modifier
                .fillMaxSize()
                .testTag("home-peer-detail-screen"),
            color = MaterialTheme.colorScheme.background,
        ) {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .statusBarsPadding()
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = 24.dp, vertical = 12.dp),
                verticalArrangement = Arrangement.spacedBy(18.dp),
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    IconButton(onClick = onDismiss) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
                            contentDescription = stringResource(R.string.home_peer_detail_back),
                        )
                    }
                    Text(
                        text = stringResource(R.string.home_peer_detail_title, peerName),
                        style = MaterialTheme.typography.headlineSmall,
                        modifier = Modifier.weight(1f),
                    )
                }
                HeroMinutesCard(
                    eyebrow = stringResource(R.string.home_peer_minutes_eyebrow, peerName.uppercase(PtBrLocale)),
                    comparison = peerComparison,
                    peerName = selfName,
                    hasData = peerRecap != null && peerRecap.playCount > 0,
                )
                if (weeklyTrend != null) {
                    WeeklyListeningChart(weeklyTrend)
                }
                if (monthlyTrend != null) {
                    MonthlyListeningChart(monthlyTrend, peer)
                }
                if (peerRecap != null && peerRecap.playCount > 0) {
                    if (peerRecap.dailyPlays.any { it > 0 }) {
                        WeeklyRhythmEqualizerCard(peerRecap.dailyPlays, peerComparison.peakHour)
                    }
                    SegmentedPodiumCard(
                        title = stringResource(R.string.home_rankings_peer_title, peerName),
                        tracks = peerRecap.tracks,
                        artists = peerRecap.artists,
                        albums = peerRecap.albums,
                    )
                }
                Spacer(Modifier.height(16.dp))
            }
        }
    }
}

@Composable
internal fun StatChip(text: String, accent: Color, dark: Boolean, modifier: Modifier = Modifier) {
    Box(
        modifier = modifier
            .clip(RoundedCornerShape(50))
            .background(accent.copy(alpha = if (dark) 0.18f else 0.12f))
            .padding(horizontal = 10.dp, vertical = 4.dp),
    ) {
        Text(
            text = text,
            style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.SemiBold),
            color = accent,
            maxLines = 1,
        )
    }
}
