package com.xern.xrnchips.ui

import android.os.Handler
import android.provider.DocumentsContract
import android.os.Looper
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.ArrowForward
import androidx.compose.material.icons.automirrored.filled.MenuBook
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.FolderOpen
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Replay
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Upload
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.xern.xrnchips.BuildConfig
import com.xern.xrnchips.R
import com.xern.xrnchips.data.Exported
import com.xern.xrnchips.data.SavedGame
import com.xern.xrnchips.data.Settings
import com.xern.xrnchips.data.Step
import com.xern.xrnchips.data.Store
import com.xern.xrnchips.domain.GameState
import com.xern.xrnchips.domain.Phase
import com.xern.xrnchips.domain.grouped
import java.text.SimpleDateFormat
import java.time.LocalDate
import java.util.Date
import java.util.Locale

/**
 * The app icon as a tile, which stands for the app's name wherever the name would be a title. The
 * launcher layers keep their art in the middle two thirds, so they are drawn oversize and cropped.
 */
@Composable
fun AppMark(size: Dp, modifier: Modifier = Modifier) {
    Box(modifier.size(size).clip(RoundedCornerShape(size * 0.24f)).semantics { contentDescription = "xrnchips" }, contentAlignment = Alignment.Center) {
        Image(painterResource(R.drawable.ic_launcher_background), contentDescription = null, modifier = Modifier.requiredSize(size * 1.5f))
        Image(painterResource(R.drawable.ic_launcher_foreground), contentDescription = null, modifier = Modifier.requiredSize(size * 1.5f))
    }
}

/**
 * The game Continue opens: the autosave, unless that game is over. Its winner dialog is all that is
 * left of it, and it stays under Load.
 */
internal fun continuable(saves: List<SavedGame>): SavedGame? =
    saves.firstOrNull { it.auto }?.takeIf { it.state.phase != Phase.GAME_OVER }

/** [onContinue] is there while an unfinished game is waiting in the autosave. It goes straight back to the table. */
@Composable
fun StartScreen(onContinue: (() -> Unit)?, onPlay: () -> Unit, onLoad: () -> Unit, onSettings: () -> Unit, onAbout: () -> Unit) {
    Column(
        Modifier.fillMaxSize().systemBarsPadding().padding(horizontal = 28.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Spacer(Modifier.weight(1f))
        val pop = remember { Animatable(0.7f) }
        LaunchedEffect(Unit) { pop.animateTo(1f, spring(dampingRatio = 0.5f, stiffness = Spring.StiffnessLow)) }
        AppMark(116.dp, Modifier.scale(pop.value))
        Spacer(Modifier.weight(1f))
        if (onContinue != null) {
            PillButton("Continue", onContinue, Modifier.fillMaxWidth(), tone = Tone.ACCENT, icon = Icons.Filled.Replay, height = 60.dp)
            Spacer(Modifier.height(12.dp))
        }
        PillButton("Play", onPlay, Modifier.fillMaxWidth(), tone = Tone.PRIMARY, icon = Icons.Filled.PlayArrow, height = 60.dp)
        Spacer(Modifier.height(12.dp))
        PillButton("Load", onLoad, Modifier.fillMaxWidth(), icon = Icons.Filled.FolderOpen, height = 60.dp)
        Spacer(Modifier.height(12.dp))
        PillButton("Settings", onSettings, Modifier.fillMaxWidth(), icon = Icons.Filled.Settings, height = 60.dp)
        Spacer(Modifier.height(12.dp))
        PillButton("About", onAbout, Modifier.fillMaxWidth(), icon = Icons.Filled.Info, height = 60.dp)
        Spacer(Modifier.weight(1.2f))
    }
}

// ---- Settings ----

@Composable
fun SettingsScreen(store: Store, onBack: () -> Unit) {
    val settings by store.settings.collectAsStateWithLifecycle()
    Column(Modifier.fillMaxSize().systemBarsPadding()) {
        Header("Settings", onBack) {
            IconTap(Icons.Filled.Refresh, "Reset settings", { store.updateSettings { Settings() } }, enabled = settings != Settings())
        }
        Column(Modifier.verticalScroll(rememberScrollState())) {
            SwitchRow("Vibration", settings.vibration) { on ->
                store.updateSettings { it.copy(vibration = on) }
            }
            SwitchRow("Double tap", settings.doubleTap) { on ->
                store.updateSettings { it.copy(doubleTap = on) }
            }
            SwitchRow("Sound", settings.sound) { on ->
                store.updateSettings { it.copy(sound = on) }
            }
            SwitchRow("Turn sound", settings.turnSound) { on ->
                store.updateSettings { it.copy(turnSound = on) }
            }
            SwitchRow("Stacks in big blinds", settings.stacksInBlinds) { on ->
                store.updateSettings { it.copy(stacksInBlinds = on) }
            }
            Choice("Long press duration") {
                Stepper(
                    text = String.format(Locale.US, "%.1f", settings.holdTenths / 10f),
                    onMinus = { store.updateSettings { it.copy(holdTenths = it.holdTenths - 1) } },
                    onPlus = { store.updateSettings { it.copy(holdTenths = it.holdTenths + 1) } },
                    canMinus = settings.holdTenths > 0,
                    canPlus = settings.holdTenths < Settings.MAX_HOLD_TENTHS,
                )
            }
            Choice("Raise slider step size") {
                Segmented(
                    listOf("Big blind (BB)", "Small blind (SB)"),
                    selected = if (settings.sliderStep == Step.SB) 1 else 0,
                    onSelect = { i -> store.updateSettings { it.copy(sliderStep = if (i == 1) Step.SB else Step.BB) } },
                    modifier = Modifier.fillMaxWidth(),
                )
            }
            Choice("Raise +/− buttons amount") {
                Segmented(
                    listOf("BB", "SB", "1"),
                    selected = settings.buttonStep.ordinal,
                    onSelect = { i -> store.updateSettings { it.copy(buttonStep = Step.entries[i]) } },
                    modifier = Modifier.fillMaxWidth(),
                )
            }
            Choice("Table style", divider = false) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    RoundIcon(Icons.AutoMirrored.Filled.ArrowBack, "Previous", { store.updateSettings { it.copy(felt = (it.felt - 1).mod(felts.size)) } })
                    Spacer(Modifier.width(28.dp))
                    TableFelt(felt(settings.felt), Modifier.size(width = 124.dp, height = 210.dp))
                    Spacer(Modifier.width(28.dp))
                    RoundIcon(Icons.AutoMirrored.Filled.ArrowForward, "Next", { store.updateSettings { it.copy(felt = (it.felt + 1).mod(felts.size)) } })
                }
                Spacer(Modifier.height(12.dp))
                Text(felt(settings.felt).name, style = type(15, FontWeight.Medium, Ink.Dim))
                Spacer(Modifier.height(8.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    felts.indices.forEach { i ->
                        Box(Modifier.size(8.dp).clip(CircleShape).background(if (i == settings.felt.mod(felts.size)) Ink.White else Ink.Line))
                    }
                }
            }
            Spacer(Modifier.height(28.dp))
        }
    }
}

@Composable
private fun SwitchRow(title: String, checked: Boolean, onChange: (Boolean) -> Unit) {
    Row(Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 18.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(title, Modifier.weight(1f).padding(end = 16.dp), style = type(19, FontWeight.Bold))
        Toggle(checked, onChange)
    }
    HorizontalDivider(color = Ink.Raised, thickness = 2.dp)
}

@Composable
private fun Choice(title: String, divider: Boolean = true, control: @Composable () -> Unit) {
    Column(Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 18.dp)) {
        Text(title, style = type(19, FontWeight.Bold))
        Spacer(Modifier.height(16.dp))
        Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) { control() }
    }
    if (divider) HorizontalDivider(color = Ink.Raised, thickness = 2.dp)
}

// ---- About ----

@Composable
fun AboutScreen(onBack: () -> Unit, onLicenses: () -> Unit) {
    Column(Modifier.fillMaxSize().systemBarsPadding()) {
        Header("About", onBack)
        Column(
            Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(horizontal = 28.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Spacer(Modifier.height(24.dp))
            AppMark(88.dp)
            Spacer(Modifier.height(14.dp))
            Text("Version ${BuildConfig.VERSION_NAME}", style = type(15, color = Ink.Dim))
            Spacer(Modifier.height(26.dp))
            PillButton("Licenses", onLicenses, Modifier.fillMaxWidth(), icon = Icons.AutoMirrored.Filled.MenuBook, height = 60.dp)
            Spacer(Modifier.height(28.dp))
        }
    }
}

@Composable
fun LicensesScreen(onBack: () -> Unit) {
    val notices = listOf(
        "MiSans" to "The typeface is MiSans Latin by Xiaomi (hyperos.mi.com/font), included unmodified.",
        "Jetpack Compose and AndroidX" to "Copyright The Android Open Source Project. Licensed under the Apache License, Version 2.0.",
        "Material Icons" to "Copyright Google LLC. Licensed under the Apache License, Version 2.0.",
        "Kotlin, kotlinx.coroutines and kotlinx.serialization" to "Copyright JetBrains s.r.o. and contributors. Licensed under the Apache License, Version 2.0.",
        "Sound effects and artwork" to "Made for this app: the sounds are synthesised by a script in the project, and the table, chips and cards are drawn in code.",
    )
    Column(Modifier.fillMaxSize().systemBarsPadding()) {
        Header("Licenses", onBack)
        Column(Modifier.verticalScroll(rememberScrollState()).padding(horizontal = 20.dp)) {
            notices.forEach { (name, text) ->
                Spacer(Modifier.height(18.dp))
                Text(name, style = type(18, FontWeight.Bold))
                Text(text, style = type(15, color = Ink.Dim))
            }
            Spacer(Modifier.height(14.dp))
            Text("The Apache License 2.0 is at apache.org/licenses/LICENSE-2.0.", style = type(14, color = Ink.Faint))
            Spacer(Modifier.height(28.dp))
        }
    }
}

// ---- Load ----

@Composable
fun LoadScreen(store: Store, onBack: () -> Unit, onPlay: (SavedGame) -> Unit) {
    val saves by store.saves.collectAsStateWithLifecycle()
    var deleting by remember { mutableStateOf<String?>(null) }
    var deletingAll by remember { mutableStateOf(false) }

    // Every save in one file through Android's file picker, and back on another phone. The store
    // answers on its disk thread; the toast waits for the main one.
    val context = LocalContext.current
    val toast = LocalToast.current
    val main = remember { Handler(Looper.getMainLooper()) }
    val exporter = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/json")) { uri ->
        if (uri != null) {
            store.exportTo({ context.contentResolver.openOutputStream(uri, "wt") }) { result ->
                // The picker made the file already: one too large to write would stay behind empty.
                if (result == Exported.TooLarge) {
                    try {
                        DocumentsContract.deleteDocument(context.contentResolver, uri)
                    } catch (_: Exception) {
                        // A provider that can't delete keeps the empty file; nothing else to do.
                    }
                }
                main.post {
                    toast(when (result) {
                        is Exported.Written -> "${games(result.games)} exported."
                        Exported.TooLarge -> "Too large to export."
                        Exported.Failed -> "Not exported."
                    })
                }
            }
        }
    }
    val importer = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) {
            store.importFrom({ context.contentResolver.openInputStream(uri) }) { count ->
                main.post { toast(if (count == null) "Not a backup." else "${games(count)} imported.") }
            }
        }
    }

    Box(Modifier.fillMaxSize()) {
        Column(Modifier.fillMaxSize().systemBarsPadding()) {
            Header("Load", onBack) {
                Row {
                    IconTap(Icons.Filled.Download, "Import", { importer.launch(arrayOf("*/*")) })
                    IconTap(Icons.Filled.Upload, "Export", { exporter.launch("xrnchips-${LocalDate.now()}.json") })
                    IconTap(Icons.Filled.Delete, "Delete all", { deletingAll = true }, enabled = saves.isNotEmpty())
                }
            }
            if (saves.isEmpty()) {
                Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    Text("No saved games yet.", style = type(17, color = Ink.Dim))
                }
            } else {
                LazyColumn(Modifier.fillMaxSize()) {
                    items(saves, key = { it.id }) { save ->
                        SaveCard(save, onPlay = { onPlay(save) }, onDelete = { deleting = save.id })
                        HorizontalDivider(color = Ink.Raised, thickness = 2.dp)
                    }
                }
            }
        }
        deleting?.let { id ->
            Confirm(
                "Delete this saved game?",
                onConfirm = {
                    store.delete(id)
                    deleting = null
                },
                onClose = { deleting = null },
            )
        }
        if (deletingAll) {
            Confirm(
                "Delete all saved games?",
                onConfirm = {
                    store.deleteAll()
                    deletingAll = false
                },
                onClose = { deletingAll = false },
            )
        }
    }
}

internal fun games(count: Int): String = if (count == 1) "1 game" else "$count games"

/** What a saved game's card shows about the hand, as label and value, amounts grouped as on the table. */
internal fun handFacts(state: GameState): List<Pair<String, String>> = buildList {
    add("Street" to if (state.phase == Phase.GAME_OVER) "Finished" else streetTitle(state.street))
    add("Pot" to state.pot.grouped())
    add("BB" to state.level.big.grouped())
    add("SB" to state.level.small.grouped())
    if (state.level.ante > 0) add("Ante" to state.level.ante.grouped())
    add("Hand" to state.hand.grouped())
}

/** Every player's stack on a saved game's card. */
internal fun stackFacts(state: GameState): List<Pair<String, String>> = state.players.map { it.name to it.chips.grouped() }

/** When a game was saved: "Thu, Dec 31  21:40", with its year, "Thu, Dec 31 2026  21:40", when that isn't the year it is [now]. */
internal fun savedTime(at: Long, now: Long): String {
    fun written(pattern: String, millis: Long) = SimpleDateFormat(pattern, Locale.getDefault()).format(Date(millis))
    val day = if (written("yyyy", at) == written("yyyy", now)) "EEE, MMM d" else "EEE, MMM d yyyy"
    return written("$day  HH:mm", at)
}

@Composable
private fun SaveCard(save: SavedGame, onPlay: () -> Unit, onDelete: () -> Unit) {
    val state = save.state
    val time = remember(save.savedAt) { savedTime(save.savedAt, System.currentTimeMillis()) }
    Column(Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 20.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        if (save.auto) {
            Text("Autosave", style = type(23, FontWeight.Bold))
            Text(time, style = type(15, color = Ink.Dim))
        } else {
            Text(time, style = type(23, FontWeight.Bold))
        }
        Spacer(Modifier.height(12.dp))
        Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(18.dp)).background(Ink.Surface).padding(16.dp)) {
            Column(Modifier.weight(1f)) {
                handFacts(state).forEach { (label, value) -> Fact(label, value) }
            }
            Spacer(Modifier.width(30.dp))
            Column(Modifier.weight(1f)) {
                stackFacts(state).forEach { (name, chips) -> Fact(name, chips) }
            }
        }
        Spacer(Modifier.height(14.dp))
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(14.dp)) {
            PillButton("Play", onPlay, Modifier.weight(1f), tone = Tone.PRIMARY, icon = Icons.Filled.PlayArrow)
            PillButton("Delete", onDelete, Modifier.weight(1f), tone = Tone.DANGER)
        }
    }
}

@Composable
private fun Fact(label: String, value: String) {
    Row(Modifier.fillMaxWidth().padding(vertical = 1.dp)) {
        Text("$label:", style = type(16, FontWeight.Bold), maxLines = 1, modifier = Modifier.weight(1f))
        Text(value, style = type(16), maxLines = 1)
    }
}
