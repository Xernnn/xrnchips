package com.xern.xrnchips.data

import com.xern.xrnchips.domain.GameSetup
import com.xern.xrnchips.domain.Phase
import com.xern.xrnchips.domain.Player
import com.xern.xrnchips.domain.SetupPlayer
import com.xern.xrnchips.domain.newGame
import com.xern.xrnchips.domain.structure
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File
import java.io.IOException
import java.util.concurrent.Executor

class StoreTest {
    @get:Rule val folder = TemporaryFolder()

    /** Runs what it is given only when told to, as the disk thread would, later. */
    private class Later : Executor {
        val waiting = ArrayDeque<Runnable>()
        override fun execute(command: Runnable) {
            waiting += command
        }
        fun runAll() {
            while (waiting.isNotEmpty()) waiting.removeFirst().run()
        }
    }

    private val game = newGame(GameSetup(players = listOf(SetupPlayer(0, "Ann"), SetupPlayer(4, "Bob"))))

    @Test
    fun aSaveIsOnTheDiskBeforeItIsReportedSaved() {
        val disk = Later()
        val synced = mutableListOf<String>()
        val store = Store(folder.root, disk, sync = { synced += "synced" })
        var said: Boolean? = null
        store.save(game, emptyList()) { ok ->
            // "Game saved." came as the save was queued: a power cut then could leave an empty file.
            assertEquals(listOf("synced"), synced)
            said = ok
        }
        assertNull(said)
        disk.runAll()
        assertEquals(true, said)
        val files = File(folder.root, "saves").listFiles().orEmpty().map { it.name }
        assertEquals(1, files.size)
        assertTrue(files.single().endsWith(".json"))
    }

    @Test
    fun aMoveIsNotHeldUpByTurningTheGameIntoText() {
        var read = 0
        val counted = object : AbstractList<Player>() {
            override val size get() = game.players.size
            override fun get(index: Int) = game.players[index].also { read++ }
        }
        val disk = Later()
        val store = Store(folder.root, disk)
        disk.runAll()
        store.autosave(game.copy(players = counted), emptyList())
        // The game and up to 40 earlier states were written out on the main thread, after every move.
        assertEquals(0, read)
        disk.runAll()
        assertEquals(game, store.saves.value.single().state.copy(players = game.players))
        assertTrue(read > 0)
    }

    @Test
    fun aSaveThatCantReachTheDiskIsNotReportedSavedAndLeavesNothingHalfWritten() {
        val disk = Later()
        val store = Store(folder.root, disk, sync = { throw IOException("no space left") })
        var said: Boolean? = null
        store.save(game, emptyList()) { said = it }
        disk.runAll()
        assertEquals(false, said)
        assertEquals(emptyList<String>(), File(folder.root, "saves").listFiles().orEmpty().map { it.name })
    }

    @Test
    fun savedGamesAreReadOffTheThreadThatOpensTheStore() {
        val disk = Later()
        Store(folder.root, disk).apply {
            save(game, emptyList())
            autosave(game, emptyList())
        }
        disk.runAll()

        val later = Later()
        val store = Store(folder.root, later)
        // Opening the app read every save, with up to 40 earlier states in each, before the first frame.
        assertEquals(emptyList<SavedGame>(), store.saves.value)
        later.runAll()
        assertEquals(listOf(true, false), store.saves.value.map { it.auto })
    }

    @Test
    fun whatHappensBeforeTheSavesAreReadIsKept() {
        val disk = Later()
        Store(folder.root, disk).apply {
            save(game, emptyList())
            autosave(game, emptyList())
        }
        disk.runAll()
        val later = Later()
        val store = Store(folder.root, later)
        store.delete("autosave")
        store.autosave(game.copy(hand = 7), emptyList())
        later.runAll()
        assertEquals(listOf(true to 7, false to 0), store.saves.value.map { it.auto to it.state.hand })
        val again = Later()
        Store(folder.root, again).also { again.runAll() }.saves.value.let { reread ->
            assertEquals(listOf(true to 7, false to 0), reread.map { it.auto to it.state.hand })
        }
    }

    @Test
    fun theAutosaveIsHandedOverOnceTheSavesHaveBeenRead() {
        val disk = Later()
        Store(folder.root, disk).autosave(game.copy(hand = 3), emptyList())
        disk.runAll()

        val later = Later()
        val store = Store(folder.root, later)
        var handed: SavedGame? = null
        // Asked as the app opens again, before the saves are read: it has to wait for them.
        store.autosaved { handed = it }
        later.runAll()
        assertEquals(3, handed?.state?.hand)
    }

    @Test
    fun onlyTheLastReplacedGameIsKeptAndNoneSavedAlready() {
        val disk = Later()
        val store = Store(folder.root, disk)
        fun dealt(hand: Int) = game.copy(phase = Phase.BETTING, hand = hand)
        fun hands() = disk.runAll().let { store.saves.value.map { it.auto to it.state.hand } }
        store.autosaveAnother(dealt(5), listOf(dealt(4)))
        assertEquals(listOf(true to 5), hands())
        store.autosaveAnother(dealt(1), emptyList())
        assertEquals(listOf(true to 1, false to 5), hands())
        // One dealt and not played is not kept, and doesn't push out the one that is.
        store.autosaveAnother(dealt(8), listOf(dealt(7)))
        assertEquals(listOf(true to 8, false to 5), hands())
        store.autosaveAnother(dealt(9), listOf(dealt(8)))
        assertEquals(listOf(true to 9, false to 8), hands())
        // Saved by hand as it stands: it is under Load already, whatever its clock says by now.
        store.save(dealt(9), listOf(dealt(8)))
        store.autosave(dealt(9).copy(secondsLeft = 30), listOf(dealt(8)))
        store.autosaveAnother(dealt(2), listOf(dealt(1)))
        assertEquals(setOf(true to 2, false to 8, false to 9), hands().toSet())
        assertEquals(3, store.saves.value.size)
        // The files say the same to the app opened again.
        val again = Later()
        Store(folder.root, again).also { again.runAll() }.saves.value.let { reread -> assertEquals(store.saves.value.toSet(), reread.toSet()) }
    }

    @Test
    fun aReplacedGameThatCantBeWrittenLeavesTheOneKeptBefore() {
        val disk = Later()
        var full = false
        val store = Store(folder.root, disk, sync = { if (full) throw IOException("no space left") })
        fun dealt(hand: Int) = game.copy(phase = Phase.BETTING, hand = hand)
        store.autosaveAnother(dealt(5), emptyList())
        store.autosaveAnother(dealt(6), emptyList())
        disk.runAll()
        full = true
        store.autosaveAnother(dealt(7), emptyList())
        disk.runAll()
        val again = Later()
        val reread = Store(folder.root, again).also { again.runAll() }.saves.value
        assertEquals(listOf(true to 6, false to 5), reread.map { it.auto to it.state.hand })
    }

    @Test
    fun thePlayerListIsKeptForTheNextTime() {
        val disk = Later()
        Store(folder.root, disk).apply {
            rememberPlayers(listOf("Ann", "Bob"))
            rememberPlayers(listOf("Cat", "ann"))
            forgetPlayer("BOB")
        }
        disk.runAll()
        val again = Later()
        assertEquals(listOf("Cat", "ann"), Store(folder.root, again).roster.value)
    }

    @Test
    fun savedStructuresAreKeptForTheNextTime() {
        val disk = Later()
        Store(folder.root, disk).apply {
            keepStructure(GameSetup().structure("Quick"))
            keepStructure(GameSetup(startingChips = 5000).structure("Deep"))
            dropStructure("quick")
        }
        disk.runAll()
        val again = Later()
        assertEquals(listOf("Deep" to 5000), Store(folder.root, again).structures.value.map { it.name to it.startingChips })
    }
}
