package com.aleb.aletracr.ui.stats

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.FitnessCenter
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.aleb.aletracr.data.DiaryEntry
import com.aleb.aletracr.data.Meal
import com.aleb.aletracr.data.Repository
import com.aleb.aletracr.data.UserSettings
import com.aleb.aletracr.ui.IconBadge
import com.aleb.aletracr.ui.MacroBar
import com.aleb.aletracr.ui.SoftCard
import com.aleb.aletracr.ui.theme.MacroColors
import com.aleb.aletracr.util.gramText
import java.time.LocalDate
import java.time.format.TextStyle
import java.util.Locale
import kotlin.math.roundToInt

/**
 * Detailed protein view: today vs. goal, g per kg body weight, share of calories,
 * protein per meal, 7-day history, best protein sources and protein density.
 */
@Composable
fun ProteinCard(repo: Repository) {
    val today = remember { LocalDate.now() }
    val from = today.minusDays(6)
    val entries by remember { repo.diary.entriesBetween(from.toString(), today.toString()) }.collectAsState(emptyList())
    val s by repo.settingsRepo.settings.collectAsState(UserSettings())
    val weights by repo.body.weights().collectAsState(emptyList())
    val kg = weights.lastOrNull()?.kg

    val todays = entries.filter { it.date == today.toString() }
    val protein = todays.sumOf { it.protein }
    val kcal = todays.sumOf { it.kcal }
    val goal = s.proteinGoalG
    val byDay = (0..6).map { i -> from.plusDays(i.toLong()) }.map { d -> d to entries.filter { it.date == d.toString() } }
    val loggedDays = byDay.filter { it.second.isNotEmpty() }
    val avg = if (loggedDays.isEmpty()) 0.0 else loggedDays.sumOf { (_, e) -> e.sumOf { it.protein } } / loggedDays.size
    val hit = loggedDays.count { (_, e) -> e.sumOf { it.protein } >= goal * 0.95 }

    SoftCard {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                IconBadge(Icons.Filled.FitnessCenter, MacroColors.protein)
                Spacer(Modifier.width(12.dp))
                Column(Modifier.weight(1f)) {
                    Text("Eiweiß", style = MaterialTheme.typography.titleMedium)
                    Text("Heute", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                Column(horizontalAlignment = Alignment.End) {
                    Text("${protein.roundToInt()} g", style = MaterialTheme.typography.headlineSmall, color = MacroColors.protein,
                        fontWeight = FontWeight.Bold)
                    Text("von ${goal.roundToInt()} g", style = MaterialTheme.typography.labelMedium)
                }
            }
            MacroBar("Tagesziel", protein, goal, MacroColors.protein)
            val left = (goal - protein).roundToInt()
            Text(
                if (left > 0) "Noch $left g Eiweiß bis zum Ziel" else "Ziel erreicht 💪 (+${-left} g)",
                style = MaterialTheme.typography.bodyMedium,
            )

            // Key figures
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Figure(kg?.let { "%.1f".format(Locale.GERMAN, protein / it) } ?: "–", "g pro kg", Modifier.weight(1f))
                Figure(if (kcal > 0) "${(protein * 4 / kcal * 100).roundToInt()} %" else "–", "der kcal", Modifier.weight(1f))
                Figure("${avg.roundToInt()} g", "Ø 7 Tage", Modifier.weight(1f))
                Figure("$hit/${loggedDays.size}", "Ziel-Tage", Modifier.weight(1f))
            }
            if (kg == null) {
                Text("Trage unten dein Gewicht ein, um g/kg zu sehen (Sportler: meist 1,6–2,2 g/kg).",
                    style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }

            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
            Text("Pro Mahlzeit heute", style = MaterialTheme.typography.labelLarge)
            val maxMeal = Meal.entries.maxOf { m -> todays.filter { it.meal == m }.sumOf { it.protein } }.coerceAtLeast(1.0)
            Meal.entries.forEach { m ->
                val p = todays.filter { it.meal == m }.sumOf { it.protein }
                MealProteinRow(m.label, p, maxMeal)
            }
            Text("Tipp: 20–40 g pro Mahlzeit verteilt wird am besten verwertet.",
                style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)

            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
            Text("Letzte 7 Tage", style = MaterialTheme.typography.labelLarge)
            ProteinWeek(byDay.map { (d, e) -> d to e.sumOf { it.protein } }, goal)

            val sources = topSources(entries)
            if (sources.isNotEmpty()) {
                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                Text("Deine besten Eiweißquellen (7 Tage)", style = MaterialTheme.typography.labelLarge)
                sources.forEach { src ->
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            Text(src.name, style = MaterialTheme.typography.bodyMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            Text(
                                "${src.count}× · " + (src.per100kcal?.let { "%.1f g Eiweiß je 100 kcal".format(Locale.GERMAN, it) } ?: ""),
                                style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                        Text(src.protein.gramText(), style = MaterialTheme.typography.titleSmall, color = MacroColors.protein)
                    }
                }
            }
        }
    }
}

private data class Source(val name: String, val protein: Double, val count: Int, val per100kcal: Double?)

private fun topSources(entries: List<DiaryEntry>): List<Source> =
    entries.filter { it.protein > 0 }.groupBy { it.name }.map { (name, e) ->
        val p = e.sumOf { it.protein }
        val k = e.sumOf { it.kcal }
        Source(name, p, e.size, if (k > 0) p / k * 100 else null)
    }.sortedByDescending { it.protein }.take(5)

@Composable
private fun Figure(value: String, label: String, modifier: Modifier) {
    Column(
        modifier.clip(MaterialTheme.shapes.small).background(MaterialTheme.colorScheme.surfaceContainer).padding(vertical = 8.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Text(value, style = MaterialTheme.typography.titleSmall, maxLines = 1)
        Text(label, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1)
    }
}

@Composable
private fun MealProteinRow(label: String, protein: Double, max: Double) {
    val p by animateFloatAsState((protein / max).toFloat(), tween(800), label = "mealProtein")
    Row(verticalAlignment = Alignment.CenterVertically) {
        Text(label, style = MaterialTheme.typography.bodySmall, modifier = Modifier.width(96.dp))
        Box(Modifier.weight(1f).height(10.dp).clip(RoundedCornerShape(50)).background(MaterialTheme.colorScheme.surfaceVariant)) {
            Box(Modifier.fillMaxWidth(p).height(10.dp).clip(RoundedCornerShape(50)).background(MacroColors.protein))
        }
        Text(protein.gramText(), style = MaterialTheme.typography.labelMedium, modifier = Modifier.width(52.dp).padding(start = 8.dp))
    }
}

@Composable
private fun ProteinWeek(days: List<Pair<LocalDate, Double>>, goal: Double) {
    val max = maxOf(days.maxOfOrNull { it.second } ?: 0.0, goal * 1.15).coerceAtLeast(1.0)
    Row(Modifier.fillMaxWidth().height(100.dp), horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.Bottom) {
        days.forEachIndexed { i, (d, v) ->
            val h by animateFloatAsState((v / max).toFloat(), tween(800, delayMillis = i * 60), label = "pw")
            Column(Modifier.weight(1f).fillMaxHeight(), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Bottom) {
                Text(if (v > 0) "${v.roundToInt()}" else "", style = MaterialTheme.typography.labelSmall, maxLines = 1)
                Box(
                    Modifier.fillMaxWidth().fillMaxHeight(h.coerceIn(0.02f, 1f) * 0.65f)
                        .clip(RoundedCornerShape(topStart = 6.dp, topEnd = 6.dp))
                        .background(if (v >= goal * 0.95) MacroColors.protein else MacroColors.protein.copy(alpha = 0.4f))
                )
                Text(d.dayOfWeek.getDisplayName(TextStyle.SHORT, Locale.GERMAN), style = MaterialTheme.typography.labelSmall)
            }
        }
    }
    Text("Ziel ${goal.roundToInt()} g · kräftige Balken = Ziel erreicht", style = MaterialTheme.typography.labelSmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant)
}
