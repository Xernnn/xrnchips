package com.xern.xrnchips.data

import com.xern.xrnchips.domain.GameSetup
import com.xern.xrnchips.domain.GameState
import com.xern.xrnchips.domain.Phase
import com.xern.xrnchips.domain.Structure
import com.xern.xrnchips.domain.forgetting
import com.xern.xrnchips.domain.keeping
import com.xern.xrnchips.domain.remembering
import com.xern.xrnchips.domain.tick
import com.xern.xrnchips.domain.without
import com.xern.xrnchips.domain.withLedger
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.serialization.KSerializer
import kotlinx.serialization.Serializable
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.builtins.serializer
import kotlinx.serialization.json.Json
import java.io.File
import java.io.FileOutputStream
import java.io.InputStream
import java.io.OutputStream
import java.util.concurrent.Executor
import java.util.concurrent.Executors

/** What the + and - buttons and the slider of the raise dialog move by. */
@Serializable
enum class Step { BB, SB, ONE }

@Serializable
data class Settings(
    val vibration: Boolean = true,
    val doubleTap: Boolean = false,
    val sound: Boolean = true,
    /** Tenths of a second an action button has to be held. Zero fires on touch. */
    val holdTenths: Int = 4,
    val sliderStep: Step = Step.BB,
    val buttonStep: Step = Step.BB,
    val felt: Int = 0,
    /** A soft note each time the turn passes to the next player. */
    val turnSound: Boolean = false,
    /** Stacks shown as a number of big blinds instead of chips. */
    val stacksInBlinds: Boolean = false,
    /** What a starting stack costs, for settling up. Zero while a game is only for chips. */
    val price: Int = 0,
) {
    companion object {
        const val MAX_HOLD_TENTHS = 20
    }
}

/** A game on disk. The history is what Undo can still step back through. */
@Serializable
data class SavedGame(
    val id: String,
    val savedAt: Long,
    val auto: Boolean = false,
    val state: GameState,
    val history: List<GameState> = emptyList(),
)

/** Whether there is a game here to lose: not one that is over, nor one dealt without a move made since. */
internal fun SavedGame.unfinished(): Boolean =
    state.phase != Phase.DEALER && state.phase != Phase.GAME_OVER && (history.isNotEmpty() || state.hand > 1)

/** The same table, whatever its clock says. */
private fun GameState.sameTable(other: GameState) = copy(secondsLeft = 0, paused = false) == other.copy(secondsLeft = 0, paused = false)

/**
 * The game as it stands [now]: its clock has run on by the time since it was written, as it runs
 * while the app is left with the table open. A phone clock set back counts no time.
 */
fun SavedGame.stateAt(now: Long): GameState {
    val away = (now - savedAt).coerceAtLeast(0) / 1000
    return state.withLedger().tick(away.coerceAtMost(Int.MAX_VALUE.toLong()).toInt())
}

/**
 * Everything the app keeps, as small JSON files in its private folder: the settings, the Play
 * screen as it was left, the player list, the saved blind structures, one autosave and the games saved by hand. Reads happen once at start, the
 * saved games' on [disk]; writes go to [disk], a single background thread, each to a temporary file
 * that then replaces the old one.
 */
class Store(
    private val dir: File,
    private val disk: Executor = Executors.newSingleThreadExecutor(),
    /** Waits until the file's bytes are on the disk itself, not in the system's cache. */
    private val sync: (FileOutputStream) -> Unit = { it.fd.sync() },
) {
    private val json = Json { ignoreUnknownKeys = true; encodeDefaults = true }
    private val nameList = ListSerializer(String.serializer())
    private val structureList = ListSerializer(Structure.serializer())
    private val saveDir = File(dir, "saves").apply { mkdirs() }

    private val _settings = MutableStateFlow(read(File(dir, SETTINGS), Settings.serializer()) ?: Settings())
    val settings: StateFlow<Settings> = _settings

    private val _setup = MutableStateFlow(read(File(dir, SETUP), GameSetup.serializer()) ?: GameSetup())
    val setup: StateFlow<GameSetup> = _setup

    /** Everyone who has played, newest first: the names a seat offers. */
    private val _roster = MutableStateFlow(read(File(dir, ROSTER), nameList) ?: emptyList())
    val roster: StateFlow<List<String>> = _roster

    /** The blind structures kept under a name, oldest first. */
    private val _structures = MutableStateFlow(read(File(dir, STRUCTURES), structureList) ?: emptyList())
    val structures: StateFlow<List<Structure>> = _structures

    /**
     * The autosave first, then the others from newest to oldest. Read on [disk], as each holds up to
     * 40 earlier states and the first frame waited on every one; changes to the list go there too, so
     * one made before the read is done lands after it.
     */
    private val _saves = MutableStateFlow<List<SavedGame>>(emptyList())
    val saves: StateFlow<List<SavedGame>> = _saves

    init {
        disk.execute { _saves.value = saveDir.listFiles().orEmpty().filter { it.name.endsWith(".json") }.mapNotNull { read(it, SavedGame.serializer()) }.ordered() }
    }

    fun updateSettings(change: (Settings) -> Settings) {
        _settings.value = change(_settings.value)
        write(File(dir, SETTINGS), Settings.serializer(), _settings.value)
    }

    fun updateSetup(change: (GameSetup) -> GameSetup) {
        val next = change(_setup.value)
        if (next == _setup.value) return
        _setup.value = next
        write(File(dir, SETUP), GameSetup.serializer(), next)
    }

    fun rememberPlayers(names: List<String>) = updateRoster { it.remembering(names) }

    fun forgetPlayer(name: String) = updateRoster { it.forgetting(name) }

    private fun updateRoster(change: (List<String>) -> List<String>) {
        val next = change(_roster.value)
        if (next == _roster.value) return
        _roster.value = next
        write(File(dir, ROSTER), nameList, next)
    }

    fun keepStructure(structure: Structure) = updateStructures { it.keeping(structure) }

    fun dropStructure(name: String) = updateStructures { it.without(name) }

    private fun updateStructures(change: (List<Structure>) -> List<Structure>) {
        val next = change(_structures.value)
        if (next == _structures.value) return
        _structures.value = next
        write(File(dir, STRUCTURES), structureList, next)
    }

    fun autosave(state: GameState, history: List<GameState>) = put(autosaveOf(state, history))

    private fun autosaveOf(state: GameState, history: List<GameState>) =
        SavedGame(AUTOSAVE, System.currentTimeMillis(), auto = true, state = state, history = history.takeLast(KEPT_HISTORY))

    /**
     * The first autosave of another game than the one the autosave holds. That one, if it is
     * [unfinished] and not already saved as it stands, stays as a game saved by hand would, so one
     * dealt or loaded over by mistake isn't lost. Only the last such is kept: the one before it goes,
     * once this one and the new autosave are on the disk.
     */
    fun autosaveAnother(state: GameState, history: List<GameState>) {
        val next = autosaveOf(state, history)
        disk.execute {
            val saves = _saves.value
            val replaced = saves.firstOrNull { it.auto }?.takeIf { old ->
                old.unfinished() && saves.none { !it.auto && it.state.sameTable(old.state) }
            }?.let { it.copy(id = "save-${it.savedAt}$REPLACED", auto = false) }
            val kept = replaced != null && putNow(replaced)
            putNow(next)
            if (kept) saves.filter { it.id.endsWith(REPLACED) && it.id != replaced?.id }.forEach { deleteNow(it.id) }
        }
    }

    /** Hands [done] the autosave on [disk], so one asked for as the app opens comes once the saves are read. */
    fun autosaved(done: (SavedGame?) -> Unit) = disk.execute { done(_saves.value.firstOrNull { it.auto }) }

    /** [done] is told on [disk] whether the game reached the disk, so "saved" is said only once it has. */
    fun save(state: GameState, history: List<GameState>, done: (Boolean) -> Unit = {}) {
        val now = System.currentTimeMillis()
        put(SavedGame("save-$now", now, state = state, history = history.takeLast(KEPT_HISTORY)), done)
    }

    /**
     * Writes every saved game, the player list and the saved structures to the stream [open]
     * gives, as one backup file, on [disk]. [done] is told there how many games went out, or why
     * none did. A file over [limit] bytes, which an import would refuse, is not written: the
     * stream isn't opened.
     */
    fun exportTo(open: () -> OutputStream?, limit: Int = BACKUP_LIMIT, done: (Exported) -> Unit) = disk.execute {
        val backup = Backup(BACKUP_APP, exportedAt = System.currentTimeMillis(), saves = _saves.value, players = _roster.value, structures = _structures.value)
        val bytes = json.encodeToString(Backup.serializer(), backup).toByteArray(Charsets.UTF_8)
        if (bytes.size > limit) {
            done(Exported.TooLarge)
            return@execute
        }
        done(runCatching { checkNotNull(open()).use { it.write(bytes) } }.fold({ Exported.Written(backup.saves.size) }, { Exported.Failed }))
    }

    /**
     * Reads a backup file from the stream [open] gives, on [disk], and adds what this phone lacks
     * (see [importable] and [joining]). [done] is told there how many games came in, or null when
     * the file is not a backup this app wrote, can't be read or is over [limit] bytes.
     */
    fun importFrom(open: () -> InputStream?, limit: Int = BACKUP_LIMIT, done: (Int?) -> Unit) = disk.execute {
        val backup = runCatching {
            json.decodeFromString(Backup.serializer(), checkNotNull(open()).use { readLimited(it, limit) })
        }.getOrNull()?.takeIf { it.app == BACKUP_APP }
        if (backup == null) {
            done(null)
            return@execute
        }
        val fresh = importable(_saves.value, backup.saves)
        val kept = fresh.filter { replace(File(saveDir, "${it.id}.json"), json.encodeToString(SavedGame.serializer(), it)) }
        _saves.value = (_saves.value + kept).ordered()
        updateRoster { it.joining(backup.players) }
        updateStructures { it.joining(backup.structures) }
        done(kept.size)
    }

    fun delete(id: String) = disk.execute { deleteNow(id) }

    /** On [disk] only. */
    private fun deleteNow(id: String) {
        _saves.value = _saves.value.filter { it.id != id }
        File(saveDir, "$id.json").delete()
    }

    fun deleteAll() = disk.execute {
        _saves.value = emptyList()
        saveDir.listFiles()?.forEach { it.delete() }
    }

    /** Turned into text on [disk] too: at a full table that is some 100 KB, after every move. */
    private fun put(game: SavedGame, done: (Boolean) -> Unit = {}) = disk.execute { done(putNow(game)) }

    /** On [disk] only. Whether [game] reached it. */
    private fun putNow(game: SavedGame): Boolean {
        _saves.value = (_saves.value.filter { it.id != game.id } + game).ordered()
        return replace(File(saveDir, "${game.id}.json"), json.encodeToString(SavedGame.serializer(), game))
    }

    private fun List<SavedGame>.ordered() = sortedWith(compareByDescending<SavedGame> { it.auto }.thenByDescending { it.savedAt })

    /** A file that is missing or no longer parses reads as nothing, and the caller falls back to defaults. */
    private fun <T> read(file: File, serializer: KSerializer<T>): T? =
        runCatching { json.decodeFromString(serializer, file.readText()) }.getOrNull()

    private fun <T> write(file: File, serializer: KSerializer<T>, value: T) {
        val text = json.encodeToString(serializer, value)
        disk.execute { replace(file, text) }
    }

    /**
     * On [disk] only. Whether [text] is on the disk: written to a temporary file and synced before
     * it replaces [file]. Unsynced, a power cut soon after could leave the renamed file empty, and
     * a save that won't parse reads as nothing.
     */
    private fun replace(file: File, text: String): Boolean {
        val temp = File(file.parentFile, file.name + ".tmp")
        return runCatching {
            writeSynced(temp, text)
            if (!temp.renameTo(file)) {
                writeSynced(file, text)
                temp.delete()
            }
        }.onFailure { temp.delete() }.isSuccess
    }

    private fun writeSynced(file: File, text: String) {
        FileOutputStream(file).use { out ->
            out.write(text.toByteArray(Charsets.UTF_8))
            out.flush()
            sync(out)
        }
    }

    private companion object {
        const val SETTINGS = "settings.json"
        const val SETUP = "setup.json"
        const val ROSTER = "players.json"
        const val STRUCTURES = "structures.json"
        const val AUTOSAVE = "autosave"
        const val KEPT_HISTORY = 40

        /** Ends the name of a save kept from the autosave when another game took its place. */
        const val REPLACED = "r"
    }
}
