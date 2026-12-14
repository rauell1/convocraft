package com.convocraft.app.ui.screens

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Insights
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.convocraft.app.ai.ModelRouter
import com.convocraft.app.data.stats.ModelStats
import com.convocraft.app.data.stats.ModelStatsCalculator
import com.convocraft.app.data.stats.ModelStatsReport
import com.convocraft.app.viewmodel.ModelStatsUiState
import com.convocraft.app.viewmodel.StatsRange
import java.time.format.DateTimeFormatter
import java.util.Locale
import kotlin.math.roundToInt

/**
 * Chart colours, validated with the dataviz palette checker against this app's light
 * (#FFFFFF) and dark (#162222) surfaces. Models take slots in a fixed order (built-in
 * presets first), so a model keeps its colour across charts and filters. Light slots 2 to
 * 5 sit under 3:1 contrast, so every bar also carries a text label and there is a table.
 */
private object ChartColors {
    private val seriesLight = listOf(0xFF257DE0, 0xFFF47230, 0xFF00B894, 0xFFF2A600, 0xFFEE7FAC)
    private val seriesDark = listOf(0xFF338CED, 0xFFE76624, 0xFF00A888, 0xFFD28E05, 0xFFE24D8B)
    private const val OTHER_LIGHT = 0xFF8A8A8A
    private const val OTHER_DARK = 0xFF7A7A7A

    fun series(slot: Int, dark: Boolean): Color {
        val list = if (dark) seriesDark else seriesLight
        return Color(if (slot in list.indices) list[slot] else if (dark) OTHER_DARK else OTHER_LIGHT)
    }

    /** Polarity pair for liked (cool pole) and disliked (warm pole). */
    fun liked(dark: Boolean) = Color(if (dark) 0xFF338CED else 0xFF257DE0)
    fun disliked(dark: Boolean) = Color(if (dark) 0xFFEB6263 else 0xFFEC4647)
}

private fun friendlyName(model: String): String =
    ModelRouter.PRESETS.firstOrNull { it.id.equals(model, ignoreCase = true) }?.label
        ?: model.substringAfterLast('/').ifBlank { model }

private fun seconds(ms: Long?): String =
    if (ms == null) "n/a" else String.format(Locale.US, "%.1fs", ms / 1000.0)

private fun percent(value: Double?): String =
    if (value == null) "n/a" else "${(value * 100).roundToInt()}%"

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ModelStatsScreen(
    state: ModelStatsUiState,
    onRangeSelected: (StatsRange) -> Unit,
) {
    val dark = MaterialTheme.colorScheme.surface.luminance() < 0.5f
    val report = state.report
    val colorOf: (String) -> Color = { model ->
        val slot = report?.models?.indexOfFirst { it.model == model } ?: -1
        ChartColors.series(slot, dark)
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = {
                    Column {
                        Text("Models", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.SemiBold)
                        Text(
                            "How each model performs for you. Kept only on this phone.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                },
            )
        },
    ) { padding ->
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding),
            contentPadding = PaddingValues(horizontal = 16.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            item(key = "range") {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    StatsRange.entries.forEach { range ->
                        FilterChip(
                            selected = state.range == range,
                            onClick = { onRangeSelected(range) },
                            label = { Text(range.label) },
                        )
                    }
                }
            }

            if (report == null || report.isEmpty) {
                item(key = "empty") { EmptyStats(loading = report == null) }
                return@LazyColumn
            }

            item(key = "tiles") { SummaryTiles(report.totals) }
            item(key = "highlights") { HighlightsCard(report.highlights) }

            item(key = "usage") {
                ChartCard(
                    title = "Most used",
                    subtitle = "Answers each model gave",
                ) {
                    val max = report.models.maxOf { it.answers }.coerceAtLeast(1)
                    report.models.forEach { m ->
                        val share = if (report.totals.answeredTurns == 0) null else m.answers.toDouble() / report.models.sumOf { it.answers }.coerceAtLeast(1)
                        BarRow(
                            label = friendlyName(m.model),
                            fraction = m.answers.toFloat() / max,
                            valueText = "${m.answers} (${percent(share)})",
                            color = colorOf(m.model),
                        )
                    }
                }
            }

            item(key = "daily") {
                ChartCard(
                    title = "Daily answers",
                    subtitle = "By model, last ${report.daily.size} days. Tap a day for details.",
                ) {
                    DailyStackedChart(report.daily, report.models.map { it.model }, colorOf)
                    Legend(report.models.map { it.model }, colorOf)
                }
            }

            item(key = "speed") {
                ChartCard(
                    title = "Speed",
                    subtitle = "Typical time to answer (median). Shorter is better.",
                ) {
                    val withTime = report.models.filter { it.medianLatencyMs != null }
                    val max = withTime.maxOfOrNull { it.medianLatencyMs!! }?.coerceAtLeast(1L) ?: 1L
                    if (withTime.isEmpty()) NoData()
                    withTime.forEach { m ->
                        BarRow(
                            label = friendlyName(m.model),
                            fraction = m.medianLatencyMs!!.toFloat() / max,
                            valueText = "${seconds(m.medianLatencyMs)} (slowest 10%: ${seconds(m.p90LatencyMs)})",
                            color = colorOf(m.model),
                        )
                    }
                }
            }

            item(key = "reliability") {
                ChartCard(
                    title = "Reliability",
                    subtitle = "Share of requests answered cleanly",
                ) {
                    report.models.filter { it.attempts > 0 }.forEach { m ->
                        BarRow(
                            label = friendlyName(m.model),
                            fraction = (m.successRate ?: 0.0).toFloat(),
                            valueText = "${percent(m.successRate)} of ${m.attempts}",
                            color = colorOf(m.model),
                        )
                        if (m.failures.isNotEmpty()) {
                            Text(
                                text = m.failures.entries.sortedByDescending { it.value }
                                    .joinToString(", ") { "${it.value} ${it.key.label.lowercase()}" },
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.padding(start = 4.dp, bottom = 4.dp),
                            )
                        }
                    }
                }
            }

            item(key = "reactions") {
                ChartCard(
                    title = "Your reactions",
                    subtitle = "Thumbs up and down on each model's suggested replies",
                ) {
                    val rated = report.models.filter { it.rated > 0 }
                    if (rated.isEmpty()) {
                        NoData("Rate replies with 👍 or 👎 in the chat to see this.")
                    } else {
                        val max = rated.maxOf { maxOf(it.likes, it.dislikes) }.coerceAtLeast(1)
                        rated.forEach { m ->
                            Text(
                                text = "${friendlyName(m.model)}: ${percent(m.likeRate)} liked",
                                style = MaterialTheme.typography.labelLarge,
                                modifier = Modifier.padding(top = 4.dp),
                            )
                            BarRow("👍 Liked", m.likes.toFloat() / max, "${m.likes}", ChartColors.liked(dark))
                            BarRow("👎 Disliked", m.dislikes.toFloat() / max, "${m.dislikes}", ChartColors.disliked(dark))
                        }
                    }
                }
            }

            item(key = "used") {
                ChartCard(
                    title = "Replies you used",
                    subtitle = "Answers where you copied or shared a suggestion. Edits mean it needed fixing.",
                ) {
                    val answered = report.models.filter { it.answers > 0 }
                    answered.forEach { m ->
                        BarRow(
                            label = friendlyName(m.model),
                            fraction = (m.useRate ?: 0.0).toFloat(),
                            valueText = "${percent(m.useRate)} used, ${percent(m.editRate)} edited",
                            color = colorOf(m.model),
                        )
                    }
                }
            }

            item(key = "table") { StatsTable(report.models) }

            item(key = "note") {
                Text(
                    "\"Best\" picks need at least ${ModelStatsCalculator.MIN_RATINGS} ratings, " +
                        "${ModelStatsCalculator.MIN_ANSWERS} answers or ${ModelStatsCalculator.MIN_ATTEMPTS} requests. " +
                        "Times include the network and the model; fallback answers count for the model that answered.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(bottom = 16.dp),
                )
            }
        }
    }
}

@Composable
private fun EmptyStats(loading: Boolean) {
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        modifier = Modifier
            .fillMaxWidth()
            .padding(top = 48.dp),
    ) {
        Icon(Icons.Outlined.Insights, contentDescription = null, modifier = Modifier.size(40.dp))
        Spacer(Modifier.height(12.dp))
        Text(
            if (loading) "Loading..." else "No model activity in this period yet.",
            style = MaterialTheme.typography.titleMedium,
        )
        if (!loading) {
            Text(
                "Every reply the coach writes is logged here: which model answered, how fast, and how you rated it.",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(top = 6.dp, start = 24.dp, end = 24.dp),
            )
        }
    }
}

@Composable
private fun SummaryTiles(totals: ModelStatsReport.Totals) {
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            StatTile("Answers", "${totals.answeredTurns}", "of ${totals.requestedTurns} requests", Modifier.weight(1f))
            StatTile("Success rate", percent(totals.successRate), "turns that got replies", Modifier.weight(1f))
        }
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            StatTile("Typical speed", seconds(totals.medianLatencyMs), "median per answer", Modifier.weight(1f))
            StatTile("Fallback used", percent(totals.fallbackRate), "${totals.fallbackTurns} answers rescued", Modifier.weight(1f))
        }
    }
}

@Composable
private fun StatTile(label: String, value: String, caption: String, modifier: Modifier = Modifier) {
    Surface(
        shape = RoundedCornerShape(16.dp),
        color = MaterialTheme.colorScheme.surface,
        tonalElevation = 1.dp,
        modifier = modifier,
    ) {
        Column(modifier = Modifier.padding(14.dp)) {
            Text(label, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Text(value, style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.SemiBold)
            Text(caption, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

@Composable
private fun HighlightsCard(h: ModelStatsReport.Highlights) {
    val rows = listOf(
        "Most used" to h.mostUsed,
        "Most liked" to h.mostLiked,
        "Replies used most" to h.mostUsedReplies,
        "Fastest" to h.fastest,
        "Most reliable" to h.mostReliable,
    )
    ChartCard(title = "Best so far", subtitle = "Based on what you've done in this period") {
        rows.forEach { (label, model) ->
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(vertical = 3.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Text(label, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                Text(
                    model?.let(::friendlyName) ?: "Not enough data yet",
                    style = MaterialTheme.typography.bodyMedium,
                    fontWeight = if (model != null) FontWeight.SemiBold else FontWeight.Normal,
                    color = if (model != null) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }
}

@Composable
private fun ChartCard(title: String, subtitle: String, content: @Composable () -> Unit) {
    Surface(
        shape = RoundedCornerShape(20.dp),
        color = MaterialTheme.colorScheme.surface,
        tonalElevation = 1.dp,
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Text(title, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
            Text(subtitle, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Spacer(Modifier.height(4.dp))
            content()
        }
    }
}

@Composable
private fun NoData(text: String = "No data in this period.") {
    Text(text, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
}

/**
 * One horizontal bar: label above, a thin bar anchored at zero with a 4dp rounded end, and
 * its value in text ink (never the series colour) beside it.
 */
@Composable
private fun BarRow(label: String, fraction: Float, valueText: String, color: Color) {
    val f = fraction.coerceIn(0f, 1f)
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .semantics { contentDescription = "$label: $valueText" },
    ) {
        Text(label, style = MaterialTheme.typography.labelMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(
                modifier = Modifier
                    .weight(1f)
                    .height(12.dp),
            ) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(1.dp)
                        .align(Alignment.CenterStart)
                        .background(MaterialTheme.colorScheme.outlineVariant),
                )
                if (f > 0f) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth(f)
                            .height(12.dp)
                            .clip(RoundedCornerShape(topEnd = 4.dp, bottomEnd = 4.dp))
                            .background(color),
                    )
                }
            }
            Text(
                valueText,
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurface,
                modifier = Modifier
                    .padding(start = 8.dp)
                    .widthIn(min = 56.dp),
            )
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun Legend(models: List<String>, colorOf: (String) -> Color) {
    if (models.size < 2) return
    FlowRow(
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        verticalArrangement = Arrangement.spacedBy(4.dp),
        modifier = Modifier.padding(top = 6.dp),
    ) {
        models.forEach { model ->
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(
                    modifier = Modifier
                        .size(10.dp)
                        .clip(CircleShape)
                        .background(colorOf(model)),
                )
                Text(
                    friendlyName(model),
                    style = MaterialTheme.typography.labelSmall,
                    modifier = Modifier.padding(start = 4.dp),
                )
            }
        }
    }
}

/** Stacked columns per day, 2dp surface gaps between segments, rounded 4dp top. */
@Composable
private fun DailyStackedChart(
    days: List<ModelStatsReport.DayUsage>,
    order: List<String>,
    colorOf: (String) -> Color,
) {
    var selected by rememberSaveable { mutableStateOf(-1) }
    val maxTotal = days.maxOfOrNull { it.total }?.coerceAtLeast(1) ?: 1
    val baseline = MaterialTheme.colorScheme.outline
    val grid = MaterialTheme.colorScheme.outlineVariant
    val dayFormat = remember { DateTimeFormatter.ofPattern("MMM d", Locale.getDefault()) }

    val detail = days.getOrNull(selected)
    Text(
        text = if (detail == null) {
            "Peak: $maxTotal answers in a day"
        } else {
            "${detail.day.format(dayFormat)}: " + if (detail.total == 0) "no answers" else
                order.filter { (detail.answersByModel[it] ?: 0) > 0 }
                    .joinToString(", ") { "${friendlyName(it)} ${detail.answersByModel[it]}" }
        },
        style = MaterialTheme.typography.labelMedium,
    )
    Canvas(
        modifier = Modifier
            .fillMaxWidth()
            .height(140.dp)
            .pointerInput(days.size) {
                detectTapGestures { pos ->
                    val slot = size.width / days.size.coerceAtLeast(1)
                    val index = (pos.x / slot).toInt().coerceIn(0, days.lastIndex)
                    selected = if (selected == index) -1 else index
                }
            }
            .semantics { contentDescription = "Daily answers by model. Tap a day for its numbers." },
    ) {
        val gap = 2.dp.toPx()
        val slot = size.width / days.size.coerceAtLeast(1)
        val barWidth = (slot * 0.6f).coerceAtMost(28.dp.toPx())
        val radius = 4.dp.toPx()
        // Gridline at the peak, recessive.
        drawLine(grid, Offset(0f, 0f), Offset(size.width, 0f), strokeWidth = 1f)
        days.forEachIndexed { i, day ->
            val x = i * slot + (slot - barWidth) / 2f
            var top = size.height
            val segments = order.mapNotNull { m -> day.answersByModel[m]?.takeIf { it > 0 }?.let { m to it } }
            segments.forEachIndexed { s, (model, count) ->
                val h = size.height * count / maxTotal
                val isTop = s == segments.lastIndex
                val y = top - h
                val segHeight = (h - if (s > 0) gap else 0f).coerceAtLeast(1f)
                val alpha = if (selected == -1 || selected == i) 1f else 0.35f
                val path = Path().apply {
                    addRoundRect(
                        RoundRect(
                            left = x,
                            top = y,
                            right = x + barWidth,
                            bottom = y + segHeight,
                            topLeftCornerRadius = if (isTop) CornerRadius(radius) else CornerRadius.Zero,
                            topRightCornerRadius = if (isTop) CornerRadius(radius) else CornerRadius.Zero,
                            bottomLeftCornerRadius = CornerRadius.Zero,
                            bottomRightCornerRadius = CornerRadius.Zero,
                        ),
                    )
                }
                drawPath(path, colorOf(model).copy(alpha = alpha))
                top = y
            }
        }
        drawLine(baseline, Offset(0f, size.height), Offset(size.width, size.height), strokeWidth = 1.dp.toPx())
    }
    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
        listOfNotNull(days.firstOrNull(), days.getOrNull(days.size / 2), days.lastOrNull()).forEach { d ->
            Text(
                d.day.format(dayFormat),
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

@Composable
private fun StatsTable(models: List<ModelStats>) {
    var expanded by rememberSaveable { mutableStateOf(false) }
    ChartCard(title = "All numbers", subtitle = "The same data as a table") {
        TextButton(onClick = { expanded = !expanded }) { Text(if (expanded) "Hide table" else "Show table") }
        if (expanded) {
            val headers = listOf("Model", "Answers", "Success", "Median", "90%", "👍", "👎", "Used", "Edited")
            Column(modifier = Modifier.horizontalScroll(rememberScrollState())) {
                TableRow(headers, header = true)
                HorizontalDivider()
                models.forEach { m ->
                    TableRow(
                        listOf(
                            friendlyName(m.model),
                            "${m.answers}/${m.attempts}",
                            percent(m.successRate),
                            seconds(m.medianLatencyMs),
                            seconds(m.p90LatencyMs),
                            "${m.likes}",
                            "${m.dislikes}",
                            percent(m.useRate),
                            percent(m.editRate),
                        ),
                    )
                }
            }
        }
    }
}

@Composable
private fun TableRow(cells: List<String>, header: Boolean = false) {
    Row(modifier = Modifier.padding(vertical = 4.dp)) {
        cells.forEachIndexed { i, cell ->
            Text(
                cell,
                style = MaterialTheme.typography.labelMedium,
                fontWeight = if (header) FontWeight.SemiBold else FontWeight.Normal,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.width(if (i == 0) 150.dp else 64.dp),
            )
        }
    }
}
