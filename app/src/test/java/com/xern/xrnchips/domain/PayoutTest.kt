package com.xern.xrnchips.domain

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class PayoutTest {
    /** Players P0 to P[n-1] in seats 0 up, 1,000 each at 10/5 except the short stacks given, paid 50/30/20. Seat 0 deals. */
    private fun table(players: Int, short: Map<Int, Int> = emptyMap(), payout: List<Int> = listOf(50, 30, 20)): GameState {
        val game = newGame(GameSetup(players = (0 until players).map { SetupPlayer(it, "P$it") }, payout = payout))
        return game.copy(players = game.players.map { it.copy(chips = short[it.seat] ?: it.chips) }).withDealer(0)
    }

    /** Everyone folds to the last one in, and the next hand is dealt. */
    private fun GameState.foldAround(): GameState {
        var s = this
        while (s.phase == Phase.BETTING) s = s.fold()
        return s.settled()
    }

    private fun GameState.seatOf(name: String) = players.first { it.name == name }.seat

    @Test
    fun placesFollowTheOrderPlayersWentOut() {
        var s = table(4)
        s = s.leave(3).foldAround()
        assertEquals(listOf("P3"), s.out)
        s = s.leave(2).foldAround()
        assertEquals(listOf("P3", "P2"), s.out)
        assertEquals(listOf(null, null, "P2", "P3"), s.places())

        // Heads-up, all in, and the bigger stack wins it all.
        val big = s.players.maxBy { it.chips }.seat
        s = s.raise(MAX_CHIPS).checkOrCall().settled()
        s = s.award(s.pots.map { listOf(big) }).advance()
        s = s.giveUp(s.players.first { it.seat != big }.seat)
        assertEquals(Phase.GAME_OVER, s.phase)
        val second = "P${1 - big}"
        assertEquals(listOf("P$big", second, "P2", "P3"), s.places())
    }

    @Test
    fun ofTwoOutInTheSameHandTheBiggerStackFinishesHigher() {
        // P2 starts the hand with 500, P1 with 1,000; P0 covers both and wins.
        var s = table(4, short = mapOf(2 to 500))
        assertEquals(3, s.active)
        s = s.fold().raise(MAX_CHIPS).checkOrCall().checkOrCall().settled()
        s = s.award(s.pots.map { listOf(0) }).advance()
        assertEquals(Phase.REBUY, s.phase)
        s = s.giveUp(2).giveUp(1)
        assertEquals(Phase.BETTING, s.phase)
        assertEquals(listOf("P2", "P1"), s.out)
        assertEquals(listOf(null, null, "P1", "P2"), s.places())

        // 4 buy-ins of 10: 40, paid 20, 12 and 8. Third place is settled already.
        assertEquals(listOf(Prize(1, null, 20), Prize(2, null, 12), Prize(3, "P1", 8)), s.prizes(10))
        assertNull(s.prizeResults(10)) // nothing to settle before the game is over
    }

    @Test
    fun aRebuyKeepsAPlayerInAndComingBackTakesThemOffTheList() {
        var s = table(3)
        s = s.leave(2).foldAround()
        assertEquals(listOf("P2"), s.out)
        s = s.addPlayer(2, "p2", 1000) // the same person, whatever the capitals
        assertEquals(emptyList<String>(), s.out)

        s = table(2)
        s = s.raise(MAX_CHIPS).checkOrCall().settled()
        s = s.award(s.pots.map { listOf(1) }).advance().rebuy(0, 1000)
        assertEquals(Phase.BETTING, s.phase)
        assertEquals(emptyList<String>(), s.out)
    }

    @Test
    fun theWinnerAndThePlacesPaidSettleUp() {
        var s = table(3, payout = listOf(65, 35))
        s = s.leave(2).foldAround() // P2 out first: third, unpaid
        s = s.raise(MAX_CHIPS).checkOrCall().settled()
        val big = s.players.maxBy { it.chips + it.total }.seat
        s = s.award(s.pots.map { listOf(big) }).advance().giveUp(1 - big)
        assertEquals(Phase.GAME_OVER, s.phase)

        // Three buy-ins of 20 make 60: 39 and 21.
        assertEquals(60, s.pool(20))
        assertEquals(listOf(Prize(1, "P$big", 39), Prize(2, "P${1 - big}", 21)), s.prizes(20))
        val results = s.prizeResults(20)!!.toMap()
        assertEquals(mapOf("P$big" to 19, "P${1 - big}" to 1, "P2" to -20), results)
        val payments = settle(results.toList())
        assertEquals(setOf(Transfer("P2", "P$big", 19), Transfer("P2", "P${1 - big}", 1)), payments.toSet())
    }

    @Test
    fun withoutPayoutsOrAPriceThereAreNoPrizes() {
        assertTrue(table(3, payout = emptyList()).prizes(10).isEmpty())
        assertTrue(table(3).prizes(0).isEmpty())
    }

    @Test
    fun thePoolIsSplitInWholeUnitsWithTheRestToTheWinner() {
        assertEquals(listOf(501, 300, 200), prizePool(1001, listOf(50, 30, 20), 5))
        // Two players for three places: 50 and 30 scaled up to the whole pool.
        assertEquals(listOf(625, 375), prizePool(1000, listOf(50, 30, 20), 2))
        assertEquals(listOf(100), prizePool(100, listOf(100), 4))
        assertEquals(listOf(34, 33, 33), prizePool(100, listOf(34, 33, 33), 3))
        assertTrue(prizePool(0, listOf(100), 4).isEmpty())
    }

    @Test
    fun aGameSavedBeforePayoutsReadsAsOneWithoutThem() {
        val json = Json { ignoreUnknownKeys = true }
        val now = table(3).leave(2).foldAround()
        val text = json.encodeToString(GameState.serializer(), now)
        // What an older version wrote: no finishing order, no stack at the deal, no payout.
        val old = json.parseToJsonElement(text).jsonObject.let { state ->
            JsonObject(
                state.filterKeys { it != "out" } +
                    ("players" to kotlinx.serialization.json.JsonArray(state.getValue("players").jsonArray.map { JsonObject(it.jsonObject.filterKeys { k -> k != "dealt" }) })) +
                    ("setup" to JsonObject(state.getValue("setup").jsonObject.filterKeys { it != "payout" })),
            )
        }
        val read = json.decodeFromString(GameState.serializer(), old.toString())
        assertEquals(emptyList<String>(), read.out)
        assertTrue(read.setup.payout.isEmpty())
        assertEquals(now.players.map { it.chips }, read.players.map { it.chips })
    }
}
