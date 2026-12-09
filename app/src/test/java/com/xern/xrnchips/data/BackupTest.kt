package com.xern.xrnchips.data

import com.xern.xrnchips.domain.GameSetup
import com.xern.xrnchips.domain.MAX_STRUCTURES
import com.xern.xrnchips.domain.SetupPlayer
import com.xern.xrnchips.domain.newGame
import com.xern.xrnchips.domain.structure
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.IOException
import java.io.InputStream
import java.util.concurrent.Executor

class BackupTest {
    @get:Rule val folder = TemporaryFolder()

    /** Runs everything at once: the disk thread with no waiting. */
    private val now = Executor { it.run() }

    private val game = newGame(GameSetup(players = listOf(SetupPlayer(0, "Ann"), SetupPlayer(4, "Bob"))))

    private fun phone(name: String) = Store(folder.newFolder(name), now)

    private fun Store.exported(): ByteArray {
        val file = ByteArrayOutputStream()
        var result: Exported? = null
        exportTo({ file }) { result = it }
        assertTrue(result is Exported.Written)
        return file.toByteArray()
    }

    private fun Store.imported(bytes: ByteArray): Int? {
        var count: Int? = -1
        importFrom({ ByteArrayInputStream(bytes) }) { count = it }
        return count
    }

    @Test
    fun everySaveThePlayersAndTheStructuresMoveToAnotherPhone() {
        val old = phone("old").apply {
            save(game.copy(hand = 4), emptyList())
            Thread.sleep(2) // two saves made in the same millisecond would share a name
            save(game.copy(hand = 9), listOf(game))
            autosave(game.copy(hand = 12), emptyList())
            rememberPlayers(listOf("Ann", "Bob"))
            keepStructure(GameSetup(startingChips = 5000).structure("Deep"))
        }
        val file = old.exported()

        val new = phone("new").apply {
            autosave(game.copy(hand = 2), emptyList()) // a game already on this phone's table
            rememberPlayers(listOf("Cat"))
            keepStructure(GameSetup().structure("Quick"))
        }
        assertEquals(3, new.imported(file))
        // The other phone's autosave comes in as a game saved by hand: this phone's own stays.
        assertEquals(listOf(true to 2, false to 12, false to 9, false to 4), new.saves.value.map { it.auto to it.state.hand })
        assertEquals(listOf(game), new.saves.value.first { it.state.hand == 9 }.history)
        assertEquals(listOf("Cat", "Ann", "Bob"), new.roster.value)
        assertEquals(listOf("Quick", "Deep"), new.structures.value.map { it.name })

        // On the disk too: a restart finds them.
        val reread = Store(folder.root.resolve("new"), now)
        assertEquals(4, reread.saves.value.size)
        assertEquals(listOf("Cat", "Ann", "Bob"), reread.roster.value)

        // Importing the same file again adds nothing.
        assertEquals(0, new.imported(file))
        assertEquals(4, new.saves.value.size)
    }

    @Test
    fun aFullListKeepsThisPhonesOwnStructuresOverABackups() {
        val mine = (1..MAX_STRUCTURES).map { GameSetup().structure("S$it") }
        val joined = mine.joining(listOf(GameSetup(startingChips = 5000).structure("Deep")))
        assertEquals(mine, joined)

        // With room, the new ones go in until the list is full; the rest are left out.
        val some = mine.take(MAX_STRUCTURES - 1)
        val incoming = listOf(GameSetup().structure("Deep"), GameSetup().structure("Turbo"))
        assertEquals(some.map { it.name } + "Deep", some.joining(incoming).map { it.name })
    }

    @Test
    fun importingAPhonesOwnBackupAddsNothing() {
        val store = phone("one").apply {
            save(game, emptyList())
            autosave(game.copy(hand = 3), emptyList())
        }
        assertEquals(0, store.imported(store.exported()))
        assertEquals(2, store.saves.value.size)
    }

    @Test
    fun aFileThatIsNotABackupIsRefusedAndChangesNothing() {
        val store = phone("one").apply { save(game, emptyList()) }
        assertNull(store.imported("not json".toByteArray()))
        assertNull(store.imported("""{"saves": []}""".toByteArray())) // JSON, but not from this app
        assertNull(store.imported("""{"app": "xrnchips", "saves": [{"id": 1}]}""".toByteArray()))
        assertEquals(1, store.saves.value.size)
    }

    @Test
    fun aGameThatWouldBreakTheTableIsLeftOut() {
        val broken = SavedGame("save-5", 5, state = game.copy(setup = game.setup.copy(levels = emptyList())))
        val seats = SavedGame("save-6", 6, state = game.copy(players = game.players.map { it.copy(seat = 0) }))
        val fine = SavedGame("save-7", 7, state = game)
        assertEquals(listOf("save-7"), importable(emptyList(), listOf(broken, seats, fine)).map { it.id })
    }

    @Test
    fun aNameThatIsNotTheAppsOwnIsReplacedBeforeItBecomesAFileName() {
        val odd = SavedGame("../../settings", 8, state = game)
        val auto = SavedGame("autosave", 8, auto = true, state = game.copy(hand = 2))
        assertEquals(listOf("save-8", "save-8a"), importable(emptyList(), listOf(odd, auto)).map { it.id })
    }

    @Test
    fun aFileTooLargeIsRefusedWithoutReadingItAll() {
        val store = phone("one")
        val endless = object : InputStream() {
            var read = 0L
            override fun read(): Int = if (read++ < 0) -1 else ' '.code
        }
        var count: Int? = -1
        store.importFrom({ endless }, limit = 1024) { count = it }
        assertNull(count)
        assertTrue(endless.read < 100_000)
    }

    @Test
    fun aFailedWriteIsReportedAsNotExported() {
        val store = phone("one").apply { save(game, emptyList()) }
        var result: Exported? = null
        store.exportTo({ throw IOException("no space left") }) { result = it }
        assertEquals(Exported.Failed, result)
    }

    /** An export that an import would refuse as too large isn't written: it would be a backup that can't come back. */
    @Test
    fun aBackupTooLargeToImportIsNotWritten() {
        val store = phone("one").apply { save(game, emptyList()) }
        val size = store.exported().size
        var opened = false
        var result: Exported? = null
        store.exportTo({ opened = true; ByteArrayOutputStream() }, limit = size - 1) { result = it }
        assertEquals(Exported.TooLarge, result)
        assertFalse(opened)
        // At the limit it goes, and comes back in on another phone under the same limit.
        val file = ByteArrayOutputStream()
        store.exportTo({ file }, limit = size) { result = it }
        assertEquals(Exported.Written(1), result)
        var count: Int? = -1
        phone("two").importFrom({ ByteArrayInputStream(file.toByteArray()) }, limit = size) { count = it }
        assertEquals(1, count)
    }
}
