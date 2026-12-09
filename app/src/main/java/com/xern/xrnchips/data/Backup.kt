package com.xern.xrnchips.data

import com.xern.xrnchips.domain.GameState
import com.xern.xrnchips.domain.KNOWN_PLAYERS
import com.xern.xrnchips.domain.MAX_STRUCTURES
import com.xern.xrnchips.domain.SEATS
import com.xern.xrnchips.domain.Structure
import kotlinx.serialization.Serializable
import java.io.ByteArrayOutputStream
import java.io.IOException
import java.io.InputStream

/*
 * One file with every saved game, the player list and the saved structures, written and read
 * through Android's file picker, so the games survive a reset and move to another phone. The app
 * keeps no backup of its own (allowBackup is off) and never touches the network.
 */

const val BACKUP_APP = "xrnchips"

/** The backup file. Fields added later are skipped by the versions before them, as in every file the app writes. */
@Serializable
data class Backup(
    /** Always "xrnchips": a JSON file from anything else is refused. */
    val app: String = "",
    val version: Int = 1,
    val exportedAt: Long = 0,
    val saves: List<SavedGame> = emptyList(),
    val players: List<String> = emptyList(),
    val structures: List<Structure> = emptyList(),
)

/**
 * The largest file an import reads, and so the largest an export writes. A save at a full table
 * with its 40 states of history comes to about 150 KB, so some 400 of those fit.
 */
const val BACKUP_LIMIT = 64 * 1024 * 1024

/** What an export came to. */
sealed interface Exported {
    /** The file was written, with this many games. */
    data class Written(val games: Int) : Exported

    /** The file would be over [BACKUP_LIMIT], which an import refuses: nothing was written. */
    data object TooLarge : Exported

    /** The file could not be written. */
    data object Failed : Exported
}

/** Whether a game read from a file can go on the table without breaking it. */
internal fun GameState.usable(): Boolean =
    setup.levels.isNotEmpty() && setup.startingChips > 0 &&
        players.all { it.seat in 0 until SEATS } && players.distinctBy { it.seat }.size == players.size

internal fun SavedGame.usable(): Boolean = state.usable() && history.all { it.usable() }

/** A saved game's own name, which is also its file's: "save-" and its time. */
private val SAVE_ID = Regex("save-[0-9]+a?")

/**
 * The games of [incoming] that this phone lacks, each as a game saved by hand: an autosave from
 * the file must not replace the game on this phone's table, so it is named by its time with an
 * "a". A name that is not one the app gives is replaced, as it becomes a file name. A game already
 * here (by name, or saved at the same moment in the same state) and one that would break the
 * table are left out.
 */
fun importable(existing: List<SavedGame>, incoming: List<SavedGame>): List<SavedGame> =
    incoming.filter { it.usable() }
        .map { game ->
            val id = when {
                game.auto -> "save-${game.savedAt}a"
                SAVE_ID.matches(game.id) -> game.id
                else -> "save-${game.savedAt}"
            }
            game.copy(id = id, auto = false)
        }
        .distinctBy { it.id }
        .filter { game -> existing.none { it.id == game.id || (it.savedAt == game.savedAt && it.state == game.state) } }

/** The player list with the names from a backup that it lacks added after its own. */
@JvmName("joiningNames")
fun List<String>.joining(names: List<String>): List<String> =
    (this + names.map { it.trim() }.filter { it.isNotEmpty() }).distinctBy { it.lowercase() }.take(KNOWN_PLAYERS)

/**
 * The saved structures with those from a backup whose names are new, while there is room for them
 * ([MAX_STRUCTURES]). One already here stays as it is, and so does every one this phone saved: a
 * full list takes nothing in, as dropping the oldest to make room would lose the phone's own.
 */
fun List<Structure>.joining(incoming: List<Structure>): List<Structure> =
    incoming.filter { it.name.isNotBlank() && it.levels.isNotEmpty() }
        .fold(this) { kept, structure ->
            if (kept.size >= MAX_STRUCTURES || kept.any { it.name.equals(structure.name, ignoreCase = true) }) kept else kept + structure
        }

/** All of [input] as text, refusing anything over [limit] bytes. */
internal fun readLimited(input: InputStream, limit: Int = BACKUP_LIMIT): String {
    val out = ByteArrayOutputStream()
    val buffer = ByteArray(64 * 1024)
    while (true) {
        val n = input.read(buffer)
        if (n < 0) break
        out.write(buffer, 0, n)
        if (out.size() > limit) throw IOException("too large")
    }
    return out.toString(Charsets.UTF_8.name())
}
