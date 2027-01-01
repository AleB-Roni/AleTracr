package com.aleb.aletracr.ui.partner

import android.content.Intent
import android.net.Uri
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Groups
import androidx.compose.material.icons.filled.Key
import androidx.compose.material.icons.filled.LinkOff
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.PersonAdd
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.filled.Storage
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.aleb.aletracr.data.Meal
import com.aleb.aletracr.data.PartnerRepository
import com.aleb.aletracr.data.Repository
import com.aleb.aletracr.data.UserSettings
import com.aleb.aletracr.remote.PartnerInvite
import com.aleb.aletracr.remote.SharedDay
import com.aleb.aletracr.remote.SharedProfile
import com.aleb.aletracr.ui.IconBadge
import com.aleb.aletracr.ui.MacroBar
import com.aleb.aletracr.ui.SoftCard
import com.aleb.aletracr.ui.Staggered
import com.aleb.aletracr.ui.theme.Gradients
import com.aleb.aletracr.ui.theme.MacroColors
import com.aleb.aletracr.util.gramText
import kotlinx.coroutines.launch
import java.time.LocalDate
import java.time.format.TextStyle
import java.util.Locale
import kotlin.math.roundToInt

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun PartnerScreen(repo: Repository, partners: PartnerRepository, inviteCode: String? = null) {
    val settings by repo.settingsRepo.settings.collectAsState(null)
    val list by partners.partners.collectAsState()
    val syncing by partners.syncing.collectAsState()
    val snackbar = remember { SnackbarHostState() }
    val scope = rememberCoroutineScope()
    val context = LocalContext.current
    var menu by remember { mutableStateOf(false) }
    var confirmLeave by remember { mutableStateOf(false) }
    val s = settings

    fun syncNow(showOk: Boolean = false) = scope.launch {
        try {
            partners.sync()
            if (showOk) snackbar.showSnackbar("Aktualisiert")
        } catch (e: Exception) {
            snackbar.showSnackbar(e.message ?: "Synchronisierung fehlgeschlagen")
        }
    }

    LaunchedEffect(s?.partnerConfigured) { if (s?.partnerConfigured == true) syncNow() }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("Partner") },
                actions = {
                    if (s != null && s.partnerConfigured) {
                        if (syncing) {
                            CircularProgressIndicator(Modifier.size(22.dp).padding(end = 4.dp), strokeWidth = 2.dp)
                        } else {
                            IconButton(onClick = { syncNow(showOk = true) }) { Icon(Icons.Filled.Refresh, "Aktualisieren") }
                        }
                        IconButton(onClick = {
                            val code = PartnerInvite(s.partnerRepo, s.partnerToken).encode()
                            val text = "Lass uns zusammen in AleTracr tracken! 💪\n" +
                                "Öffne AleTracr → Partner → „Einladungscode einfügen“ und füge diesen Code ein:\n\n$code"
                            context.startActivity(
                                Intent.createChooser(Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, text), "Freund einladen")
                            )
                        }) { Icon(Icons.Filled.PersonAdd, "Freund einladen") }
                        Box {
                            IconButton(onClick = { menu = true }) { Icon(Icons.Filled.MoreVert, "Mehr") }
                            DropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
                                DropdownMenuItem(
                                    text = { Text("Verbindung trennen") },
                                    leadingIcon = { Icon(Icons.Filled.LinkOff, null) },
                                    onClick = { menu = false; confirmLeave = true },
                                )
                            }
                        }
                    }
                },
            )
        },
        snackbarHost = { SnackbarHost(snackbar) },
    ) { padding ->
        when {
            s == null -> Unit
            !s.partnerConfigured -> SetupView(Modifier.padding(padding), partners, repo, s, inviteCode) { msg ->
                scope.launch { snackbar.showSnackbar(msg) }
            }
            else -> LazyColumn(
                Modifier.fillMaxSize().padding(padding),
                contentPadding = PaddingValues(16.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp),
            ) {
                item {
                    Text(
                        "Du teilst als „${s.userName.ifBlank { "Ich" }}“ · " +
                            if (s.lastSync > 0) "zuletzt synchronisiert ${ago(s.lastSync)}" else "noch nicht synchronisiert",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                if (list.isEmpty()) {
                    item {
                        SoftCard {
                            Column(Modifier.padding(20.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                                IconBadge(Icons.Filled.Groups, MaterialTheme.colorScheme.primary, size = 64.dp)
                                Spacer(Modifier.height(12.dp))
                                Text("Noch kein Partner verbunden", style = MaterialTheme.typography.titleMedium)
                                Text(
                                    "Tippe oben auf 👤+ und schick deinem Freund den Einladungscode. " +
                                        "Sobald er ihn in seiner App einfügt, seht ihr euch gegenseitig.",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                        }
                    }
                }
                items(list, key = { it.userId }) { p ->
                    Staggered(list.indexOf(p)) { PartnerCard(p) }
                }
            }
        }
    }

    if (confirmLeave) {
        AlertDialog(
            onDismissRequest = { confirmLeave = false },
            title = { Text("Verbindung trennen?") },
            text = { Text("Du siehst deinen Partner nicht mehr und deine Daten werden nicht mehr geteilt. Deine bereits geteilte Datei bleibt im Repo, bis du sie dort löschst.") },
            confirmButton = {
                TextButton(onClick = { confirmLeave = false; scope.launch { partners.leave() } }) {
                    Text("Trennen", color = MaterialTheme.colorScheme.error)
                }
            },
            dismissButton = { TextButton(onClick = { confirmLeave = false }) { Text("Abbrechen") } },
        )
    }
}

// ----------------------------------------------------------------------------- setup

@Composable
private fun SetupView(
    modifier: Modifier,
    partners: PartnerRepository,
    repo: Repository,
    s: UserSettings,
    inviteCode: String?,
    toast: (String) -> Unit,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var name by remember { mutableStateOf(s.userName) }
    var code by remember { mutableStateOf(inviteCode.orEmpty()) }
    var repoName by remember { mutableStateOf("") }
    var token by remember { mutableStateOf("") }
    var busy by remember { mutableStateOf(false) }
    var showOwn by remember { mutableStateOf(inviteCode == null) }

    fun connect(r: String, t: String) {
        if (name.isBlank()) { toast("Bitte gib deinen Namen ein."); return }
        busy = true
        scope.launch {
            try {
                partners.checkAccess(r, t)
                repo.settingsRepo.setPartner(r, t, name)
                partners.sync()
                toast("Verbunden 🎉")
            } catch (e: Exception) {
                toast(e.message ?: "Verbindung fehlgeschlagen")
            } finally {
                busy = false
            }
        }
    }
    fun open(url: String) = context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))

    LazyColumn(modifier.fillMaxSize(), contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
        item {
            Box(Modifier.fillMaxWidth().clip(MaterialTheme.shapes.large).background(Gradients.hero).padding(20.dp)) {
                Column {
                    Text("Gemeinsam tracken", color = Color.White, style = MaterialTheme.typography.titleLarge)
                    Spacer(Modifier.height(4.dp))
                    Text(
                        "Seht gegenseitig eure Kalorien, euer Eiweiß und was ihr gegessen habt. " +
                            "Gespeichert wird kostenlos in einem privaten GitHub-Repo – kein eigener Server nötig.",
                        color = Color.White.copy(alpha = 0.92f), style = MaterialTheme.typography.bodySmall,
                    )
                }
            }
        }
        item {
            OutlinedTextField(
                name, { name = it }, label = { Text("Dein Name (sieht dein Partner)") }, singleLine = true,
                shape = MaterialTheme.shapes.medium, modifier = Modifier.fillMaxWidth(),
            )
        }
        item {
            SoftCard {
                Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        IconBadge(Icons.Filled.Key, MaterialTheme.colorScheme.tertiary, size = 36.dp)
                        Spacer(Modifier.width(12.dp))
                        Text("Ich habe einen Einladungscode", style = MaterialTheme.typography.titleMedium)
                    }
                    OutlinedTextField(
                        code, { code = it.trim() }, label = { Text("Code einfügen (ALETRACR-…)") }, singleLine = true,
                        shape = MaterialTheme.shapes.medium, modifier = Modifier.fillMaxWidth(),
                    )
                    Button(
                        enabled = !busy && code.isNotBlank(),
                        onClick = {
                            val invite = PartnerInvite.decode(code)
                            if (invite == null) toast("Ungültiger Einladungscode") else connect(invite.repo, invite.token)
                        },
                        modifier = Modifier.fillMaxWidth(),
                    ) { Text(if (busy) "Verbinde …" else "Beitreten") }
                }
            }
        }
        item {
            SoftCard(Modifier.animateContentSize()) {
                Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        IconBadge(Icons.Filled.Storage, MaterialTheme.colorScheme.primary, size = 36.dp)
                        Spacer(Modifier.width(12.dp))
                        Text("Neu einrichten (einmalig)", style = MaterialTheme.typography.titleMedium, modifier = Modifier.weight(1f))
                        TextButton(onClick = { showOwn = !showOwn }) { Text(if (showOwn) "Weniger" else "Anzeigen") }
                    }
                    if (showOwn) {
                        Step(1, "Privates GitHub-Repo anlegen, z. B. „AleTracr-Share“.")
                        OutlinedButton(onClick = { open("https://github.com/new?name=AleTracr-Share&visibility=private") }, modifier = Modifier.fillMaxWidth()) {
                            Text("Repo auf GitHub erstellen")
                        }
                        Step(2, "Fine-grained Token erstellen: Repository access → „Only select repositories“ → AleTracr-Share. Permissions → Contents → „Read and write“.")
                        OutlinedButton(onClick = { open("https://github.com/settings/personal-access-tokens/new") }, modifier = Modifier.fillMaxWidth()) {
                            Text("Token auf GitHub erstellen")
                        }
                        Step(3, "Beides hier eintragen und verbinden. Danach oben mit 👤+ deinen Freund einladen.")
                        OutlinedTextField(
                            repoName, { repoName = it.trim() }, label = { Text("Repo (Besitzer/Name)") },
                            placeholder = { Text("AleB-Roni/AleTracr-Share") }, singleLine = true,
                            shape = MaterialTheme.shapes.medium, modifier = Modifier.fillMaxWidth(),
                        )
                        OutlinedTextField(
                            token, { token = it.trim() }, label = { Text("Token (github_pat_…)") }, singleLine = true,
                            visualTransformation = PasswordVisualTransformation(),
                            shape = MaterialTheme.shapes.medium, modifier = Modifier.fillMaxWidth(),
                        )
                        Button(
                            enabled = !busy && repoName.contains('/') && token.isNotBlank(),
                            onClick = { connect(repoName, token) },
                            modifier = Modifier.fillMaxWidth(),
                        ) { Text(if (busy) "Prüfe Zugriff …" else "Verbinden") }
                        Text(
                            "Der Token erlaubt nur den Zugriff auf dieses eine Repo. Wer den Einladungscode hat, kann eure geteilten Werte lesen – teile ihn nur mit Freunden.",
                            style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun Step(n: Int, text: String) {
    Row {
        Box(
            Modifier.size(22.dp).clip(CircleShape).background(MaterialTheme.colorScheme.primaryContainer),
            contentAlignment = Alignment.Center,
        ) { Text("$n", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onPrimaryContainer) }
        Spacer(Modifier.width(10.dp))
        Text(text, style = MaterialTheme.typography.bodySmall)
    }
}

// ----------------------------------------------------------------------------- partner view

@Composable
private fun PartnerCard(p: SharedProfile) {
    val today = LocalDate.now()
    var dayOffset by remember { mutableStateOf(0L) }
    val date = today.minusDays(dayOffset).toString()
    val day = p.days.firstOrNull { it.date == date }

    SoftCard(Modifier.animateContentSize()) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(
                    Modifier.size(44.dp).clip(CircleShape).background(Gradients.hero),
                    contentAlignment = Alignment.Center,
                ) { Text(p.name.take(1).uppercase(), color = Color.White, style = MaterialTheme.typography.titleMedium) }
                Spacer(Modifier.width(12.dp))
                Column(Modifier.weight(1f)) {
                    Text(p.name, style = MaterialTheme.typography.titleMedium)
                    Text("aktualisiert ${ago(p.updatedAt)}", style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                listOf(0L to "Heute", 1L to "Gestern", 2L to "Vorgestern").forEach { (off, label) ->
                    FilterChip(dayOffset == off, { dayOffset = off }, { Text(label) })
                }
            }
            AnimatedContent(day, label = "partnerDay") { d -> DayDetails(p, d) }
            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
            Text("Eiweiß – letzte 7 Tage", style = MaterialTheme.typography.labelLarge)
            WeekBars(p.days, p.proteinGoal, MacroColors.protein, unit = "g") { it.protein }
            Text("Kalorien – letzte 7 Tage", style = MaterialTheme.typography.labelLarge)
            WeekBars(p.days, p.kcalGoal.toDouble(), MaterialTheme.colorScheme.primary, unit = "kcal") { it.kcal }
        }
    }
}

@Composable
private fun DayDetails(p: SharedProfile, d: SharedDay?) {
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        if (d == null || d.entries.isEmpty()) {
            Text("An diesem Tag noch nichts eingetragen.", style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant)
            return@Column
        }
        Row(verticalAlignment = Alignment.Bottom) {
            Text("${d.kcal.roundToInt()}", style = MaterialTheme.typography.headlineMedium, color = MaterialTheme.colorScheme.primary)
            Spacer(Modifier.width(6.dp))
            Text("von ${p.kcalGoal} kcal", style = MaterialTheme.typography.bodyMedium, modifier = Modifier.padding(bottom = 4.dp))
            Spacer(Modifier.weight(1f))
            val left = (p.kcalGoal - d.kcal).roundToInt()
            Text(if (left >= 0) "$left übrig" else "${-left} drüber", style = MaterialTheme.typography.labelLarge,
                color = if (left >= 0) MaterialTheme.colorScheme.onSurfaceVariant else MaterialTheme.colorScheme.error,
                modifier = Modifier.padding(bottom = 4.dp))
        }
        MacroBar("Eiweiß", d.protein, p.proteinGoal, MacroColors.protein)
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            MacroBar("Kohlenhydrate", d.carbs, p.carbsGoal, MacroColors.carbs, Modifier.weight(1f))
            MacroBar("Fett", d.fat, p.fatGoal, MacroColors.fat, Modifier.weight(1f))
        }
        if (d.waterMl > 0) {
            Text("💧 ${"%.2f".format(d.waterMl / 1000.0)} von ${"%.1f".format(p.waterGoalMl / 1000.0)} l Wasser",
                style = MaterialTheme.typography.bodySmall)
        }
        p.weightKg?.takeIf { it > 0 }?.let { kg ->
            Text("Eiweiß: ${"%.1f".format(Locale.GERMAN, d.protein / kg)} g pro kg Körpergewicht",
                style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        Meal.entries.forEach { meal ->
            val e = d.entries.filter { it.meal == meal.name }
            if (e.isNotEmpty()) {
                Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Row {
                        Text(meal.label, style = MaterialTheme.typography.titleSmall, modifier = Modifier.weight(1f))
                        Text("${e.sumOf { it.kcal }.roundToInt()} kcal · ${e.sumOf { it.protein }.gramText()} E",
                            style = MaterialTheme.typography.labelMedium)
                    }
                    e.forEach { item ->
                        Row {
                            Text(
                                "• " + item.name + (item.grams?.let { " (${it.roundToInt()} g)" } ?: ""),
                                style = MaterialTheme.typography.bodySmall, maxLines = 1, overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.weight(1f),
                            )
                            Text("${item.kcal.roundToInt()} · ${item.protein.gramText()} E", style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                    }
                }
            }
        }
    }
}

/** Seven small animated bars with the goal as a dashed reference. */
@Composable
private fun WeekBars(days: List<SharedDay>, goal: Double, color: Color, unit: String, value: (SharedDay) -> Double) {
    val today = LocalDate.now()
    val week = (6 downTo 0).map { today.minusDays(it.toLong()) }
    val values = week.map { d -> days.firstOrNull { it.date == d.toString() }?.let(value) ?: 0.0 }
    val max = maxOf(values.maxOrNull() ?: 0.0, goal * 1.15).coerceAtLeast(1.0)
    Row(Modifier.fillMaxWidth().height(86.dp), horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.Bottom) {
        week.forEachIndexed { i, d ->
            val h by animateFloatAsState((values[i] / max).toFloat(), tween(800, delayMillis = i * 50), label = "bar")
            Column(Modifier.weight(1f).fillMaxHeight(), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Bottom) {
                Text(if (values[i] > 0) "${values[i].roundToInt()}" else "", style = MaterialTheme.typography.labelSmall, maxLines = 1)
                Box(
                    Modifier.fillMaxWidth().fillMaxHeight(h.coerceIn(0.02f, 1f) * 0.62f)
                        .clip(RoundedCornerShape(topStart = 6.dp, topEnd = 6.dp))
                        .background(if (values[i] >= goal) color else color.copy(alpha = 0.45f))
                )
                Text(d.dayOfWeek.getDisplayName(TextStyle.SHORT, Locale.GERMAN), style = MaterialTheme.typography.labelSmall)
            }
        }
    }
    Text("Ziel ${goal.roundToInt()} $unit · kräftige Balken = Ziel erreicht", style = MaterialTheme.typography.labelSmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant)
}

private fun ago(time: Long): String {
    val min = (System.currentTimeMillis() - time) / 60_000
    return when {
        min < 1 -> "gerade eben"
        min < 60 -> "vor $min Min."
        min < 24 * 60 -> "vor ${min / 60} Std."
        else -> "vor ${min / (24 * 60)} Tagen"
    }
}
