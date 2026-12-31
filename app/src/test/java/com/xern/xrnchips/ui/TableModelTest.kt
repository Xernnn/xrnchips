package com.xern.xrnchips.ui

import android.os.Looper
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.viewModelScope
import com.xern.xrnchips.ChipsApp
import com.xern.xrnchips.data.SavedGame
import com.xern.xrnchips.domain.BlindLevel
import com.xern.xrnchips.domain.DurationUnit
import com.xern.xrnchips.domain.GameSetup
import com.xern.xrnchips.domain.GameState
import com.xern.xrnchips.domain.Limit
import com.xern.xrnchips.domain.Phase
import com.xern.xrnchips.domain.SEATS
import com.xern.xrnchips.domain.SetupPlayer
import com.xern.xrnchips.domain.raiseSpec
import kotlinx.coroutines.cancel
import kotlinx.serialization.json.Json
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import java.io.File
import java.time.Duration
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import kotlin.random.Random

/** The table left while it plays a step out by itself. Time passes only when a test says so. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class TableModelTest {
    private val app get() = RuntimeEnvironment.getApplication() as ChipsApp
    private val main = shadowOf(Looper.getMainLooper())

    private fun table() = TableModel(app, SavedStateHandle())

    private fun TableModel.gone() = viewModelScope.cancel()

    /** What the disk has once everything asked of it is done. */
    private fun kept(): SavedGame {
        val done = CountDownLatch(1)
        app.store.autosaved { done.countDown() }
        assertTrue(done.await(10, TimeUnit.SECONDS))
        return Json.decodeFromString(SavedGame.serializer(), File(app.filesDir, "saves/autosave.json").readText())
    }

    private fun playOut(vararg tables: TableModel) {
        repeat(1000) {
            if (tables.none { it.busy }) return
            main.idleFor(Duration.ofMillis(250))
        }
        throw AssertionError("still playing out: ${tables.map { it.game?.phase }}")
    }

    @Test
    fun theLastMoveOfAHandIsKeptWhenTheAppIsLeftBeforeThePotIsPaid() {
        val before = table()
        before.start(GameSetup(players = listOf(SetupPlayer(0, "Ann"), SetupPlayer(4, "Bob"))))
        before.dealer(0)
        before.raise(100)
        before.fold()
        assertTrue(before.busy)
        val left = before.game!!
        before.flush()
        assertEquals(left, kept().state)

        // Android ends the app, and it is opened again.
        before.gone()
        app.onCreate()
        val after = table()
        val back = CountDownLatch(1)
        after.reopen { back.countDown() }
        while (!back.await(10, TimeUnit.MILLISECONDS)) main.idle()
        playOut(after)
        val game = after.game!!
        assertEquals(2, game.hand)
        // Bob folded his big blind to Ann; both have posted the next hand's.
        assertEquals(listOf(1010, 990), listOf(0, 4).map { game.player(it)!!.run { chips + total } })
        after.undo()
        assertEquals("the fold can be taken back", 1, after.game!!.hand)
        after.gone()
    }

    /** Every save under Load once the disk is done, the autosave first: who plays, and the hand it is in. */
    private fun saves(): List<Pair<String, Int>> {
        kept()
        return app.store.saves.value.map { save -> save.state.players.joinToString(" ") { it.name } to save.state.hand }
    }

    private fun TableModel.deal(vararg names: String) {
        start(GameSetup(players = names.mapIndexed { i, name -> SetupPlayer(i * 4, name) }))
        dealer(0)
    }

    /** One hand of two: the first raises, the other folds. */
    private fun TableModel.hand() {
        raise(100)
        fold()
        playOut(this)
    }

    @Test
    fun anUnfinishedGameDealtOverOrLoadedOverIsKeptAsOneSave() {
        val table = table()
        table.deal("Ann", "Bob")
        table.hand()
        table.save {}
        table.hand()
        table.close()
        assertEquals(listOf("Ann Bob" to 3, "Ann Bob" to 2), saves())
        val byHand = app.store.saves.value.last()

        // Play instead of Continue: the dealer pick leaves the game where it was, the first deal keeps it.
        table.deal("Cat", "Dan")
        assertEquals(listOf("Cat Dan" to 1, "Ann Bob" to 3, "Ann Bob" to 2), saves())
        val replaced = app.store.saves.value[1]
        assertFalse(replaced.auto)
        assertTrue("with its Undo", replaced.history.isNotEmpty())

        // Seen at once: the game just dealt holds nothing to keep, and the evening's is still there.
        table.close()
        table.resume(replaced)
        assertEquals(listOf("Ann Bob" to 3, "Ann Bob" to 3, "Ann Bob" to 2), saves())
        table.undo()
        assertEquals("the hand before it can still be undone", 2, table.game!!.hand)
        table.fold()
        playOut(table)
        table.hand()
        table.close()

        // Loading the game saved by hand over it keeps it as it now stands, and only it.
        table.resume(byHand)
        assertEquals(listOf("Ann Bob" to 2, "Ann Bob" to 4, "Ann Bob" to 2), saves())
        table.gone()
    }

    @Test
    fun continueKeepsNothingAndNorDoesAFinishedGame() {
        val table = table()
        table.deal("Ann", "Bob")
        table.hand()
        table.close()
        table.resume(app.store.saves.value.single())
        table.hand()
        assertEquals("the same game goes on", listOf("Ann Bob" to 3), saves())
        // All in, and the smaller stack loses and gives up.
        val (loser, winner) = table.game!!.players.sortedBy { it.chips + it.total }.map { it.seat }
        table.raise(table.game!!.raiseSpec()!!.max)
        table.checkOrCall()
        playOut(table)
        table.award(table.game!!.pots.map { listOf(winner) })
        playOut(table)
        table.giveUp(loser)
        assertEquals(Phase.GAME_OVER, table.game!!.phase)
        table.deal("Cat", "Dan")
        assertEquals(listOf("Cat Dan" to 1), saves())
        table.gone()
    }

    @Test
    fun aRestartKeepsTheGameItEnds() {
        val table = table()
        table.deal("Ann", "Bob")
        table.hand()
        table.restart()
        assertEquals("until a dealer is picked nothing has changed", listOf("Ann Bob" to 2), saves())
        table.dealer(4)
        assertEquals(listOf("Ann Bob" to 1, "Ann Bob" to 2), saves())
        table.gone()
    }

    private fun randomSetup(r: Random): GameSetup {
        val big = listOf(2, 10, 50).random(r)
        val byHands = r.nextBoolean()
        return GameSetup(
            startingChips = listOf(30, 100, 1000).random(r),
            levels = (0 until r.nextInt(1, 4)).map { i ->
                val b = big shl i
                BlindLevel(b, b / 2, ante = if (r.nextInt(3) == 0) r.nextInt(0, b + 1) else 0, duration = if (byHands) r.nextInt(1, 4) else 900)
            },
            unit = if (byHands) DurationUnit.HANDS else DurationUnit.MINUTES,
            players = (0 until SEATS).shuffled(r).take(r.nextInt(2, 6)).sorted().mapIndexed { i, seat -> SetupPlayer(seat, "P$i") },
            limit = if (r.nextInt(3) == 0) Limit.POT else Limit.NONE,
        )
    }

    private fun TableModel.move(r: Random) {
        val s = game!!
        when (s.phase) {
            Phase.BETTING -> {
                val spec = s.raiseSpec()
                when (r.nextInt(10)) {
                    0, 1, 2 -> fold()
                    3 -> leave(s.players.random(r).seat)
                    4, 5, 6 -> if (spec != null) raise(if (r.nextBoolean()) spec.max else r.nextInt(spec.min, spec.max + 1)) else checkOrCall()
                    else -> checkOrCall()
                }
            }
            Phase.SHOWDOWN -> award(s.pots.map { pot -> pot.eligible.shuffled(r).take(r.nextInt(1, pot.eligible.size + 1)) })
            Phase.REBUY -> s.players.first { it.broke }.seat.let { if (r.nextInt(4) == 0) giveUp(it) else rebuy(it, r.nextInt(1, 300)) }
            else -> error("no move in ${s.phase}")
        }
    }

    /** Every chip that was bought is at the table or was carried off. */
    private fun addsUp(s: GameState) {
        assertEquals(s.ledger.sumOf { it.paidIn }, s.players.sumOf { it.chips + it.total } + s.ledger.sumOf { it.cashedOut })
        if (s.phase == Phase.SHOWDOWN) assertEquals(s.pot, s.pots.sumOf { it.amount })
    }

    /** The two clocks were started at different moments. */
    private fun GameState.still() = copy(secondsLeft = 0)

    @Test
    fun aGameLeftInTheMiddleOfAStepComesToWhereTheTableWouldHaveCome() {
        val leftIn = HashMap<Phase, Int>()
        for (seed in 0 until 200) {
            val r = Random(seed)
            val stayed = table()
            stayed.start(randomSetup(r))
            stayed.dealer(stayed.game!!.players.random(r).seat)
            playOut(stayed)
            var moves = 0
            while (moves++ < 40 && stayed.game!!.phase != Phase.GAME_OVER) {
                stayed.move(r)
                // Somewhere between the move and the last thing it sets going.
                if (stayed.busy) main.idleFor(Duration.ofMillis(r.nextLong(0, 2500)))
                if (stayed.busy) {
                    stayed.flush()
                    val saved = kept()
                    val said = "seed $seed, move $moves, ${stayed.game!!.phase}"
                    assertEquals(said, stayed.game, saved.state)
                    leftIn.merge(saved.state.phase, 1, Int::plus)
                    addsUp(saved.state)
                    val opened = table()
                    opened.resume(saved)
                    playOut(stayed, opened)
                    assertEquals(said, stayed.game!!.still(), opened.game!!.still())
                    addsUp(opened.game!!)
                    assertEquals(said, stayed.canUndo, opened.canUndo)
                    opened.gone()
                }
                assertFalse(stayed.busy)
            }
            stayed.gone()
        }
        assertTrue("$leftIn", leftIn.getValue(Phase.ROUND_END) > 500 && leftIn.getValue(Phase.HAND_END) > 200)
    }
}
