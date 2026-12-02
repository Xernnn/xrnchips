package com.xern.xrnchips.domain

import org.junit.Test
import kotlin.random.Random

/**
 * Whole games of random play, from two to eight players with uneven stacks, antes, pot limit, the
 * big blind ante, a clock in hands or minutes, players leaving, buying in, topping up and buying
 * back in. After every step the rules that hold whatever was played are checked. A seed that
 * breaks one is named in the failure with its last moves, so it can be replayed by hand.
 */
class RandomPlayTest {
    private fun assertRule(holds: Boolean, what: () -> String) {
        if (!holds) throw AssertionError(what())
    }

    /** The rules that hold after any step. [bought] is every chip sold so far. */
    private fun checkRules(s: GameState, bought: Long) {
        for (p in s.players) assertRule(p.chips >= 0 && p.bet >= 0 && p.total >= p.bet + p.ante && p.dead <= p.total) { "a negative amount: $p" }
        val held = s.players.sumOf { (it.chips + it.total).toLong() } + s.ledger.sumOf { it.cashedOut.toLong() }
        assertRule(held == bought) { "chips made or lost: $held held, $bought sold" }
        assertRule(s.ledger.sumOf { it.paidIn.toLong() } == bought) { "the accounts don't hold every purchase" }
        assertRule(s.standings().sumOf { it.net.toLong() } == 0L) { "the results don't cancel out: ${s.standings()}" }
        when (s.phase) {
            Phase.BETTING -> {
                assertRule(s.activePlayer?.canAct == true) { "the turn is with seat ${s.active}, who can't act" }
                s.raiseSpec()?.let { assertRule(it.min in 1..it.max) { "the raise dialog can't be used: $it" } }
            }
            Phase.ROUND_END -> {
                // The betting closed: nobody who can still bet owes a chip or an answer.
                val live = s.players.filter { it.live }
                if (live.size > 1) {
                    for (p in live.filter { it.canAct }) {
                        val owed = minOf(s.currentBet, live.filter { it.seat != p.seat }.maxOf { it.bet + it.chips })
                        assertRule(p.bet >= owed && (p.acted || live.count { it.canAct } < 2)) { "the round closed with seat ${p.seat} still to act" }
                    }
                }
            }
            Phase.SHOWDOWN -> {
                assertRule(s.pots.isNotEmpty() && s.pots.sumOf { it.amount } == s.pot) { "the pots ${s.pots} don't make the pot ${s.pot}" }
                assertRule(s.pots.all { pot -> pot.eligible.isNotEmpty() && pot.eligible.all { s.player(it)?.live == true } }) { "a pot nobody live can win: ${s.pots}" }
            }
            Phase.GAME_OVER -> assertRule(s.player(s.winner) != null) { "a game over without a winner" }
            else -> {}
        }
    }

    private fun randomSetup(r: Random): GameSetup {
        val big = listOf(2, 10, 20, 50, 100).random(r)
        val seats = (0 until SEATS).shuffled(r).take(r.nextInt(2, SEATS + 1)).sorted()
        return GameSetup(
            startingChips = listOf(5, 30, 100, 1000).random(r),
            levels = (0 until r.nextInt(1, 5)).map { i ->
                val b = big shl i
                BlindLevel(b, if (r.nextBoolean()) b / 2 else b, ante = if (r.nextInt(3) == 0) r.nextInt(0, b + 1) else 0, duration = r.nextInt(1, 4))
            },
            unit = if (r.nextBoolean()) DurationUnit.HANDS else DurationUnit.MINUTES,
            players = seats.mapIndexed { i, seat -> SetupPlayer(seat, "P$i") },
            limit = if (r.nextInt(3) == 0) Limit.POT else Limit.NONE,
            anteStyle = if (r.nextInt(3) == 0) AnteStyle.BIG_BLIND else AnteStyle.EVERYONE,
        )
    }

    /** One move for the player to act, checked against what the rules allow. */
    private fun bet(s: GameState, r: Random): Pair<String, GameState> {
        val me = s.activePlayer!!
        val roll = r.nextInt(100)
        val spec = s.raiseSpec()
        if (roll < 18) return "seat ${me.seat} folds" to s.fold()
        if (roll < 60 || spec == null) {
            val others = s.players.filter { it.seat != me.seat && it.live }.maxOf { it.bet + it.chips }
            val next = s.checkOrCall()
            assertRule(next.player(me.seat)!!.bet <= maxOf(others, me.bet)) { "seat ${me.seat} was asked for more than anyone could match" }
            return "seat ${me.seat} checks or calls" to next
        }
        val asked = when (r.nextInt(4)) {
            0 -> spec.min
            1 -> spec.max
            2 -> spec.stack + r.nextInt(5)
            else -> r.nextInt(spec.min, spec.max + 1)
        }
        val next = s.raise(asked)
        val after = next.player(me.seat)!!
        val added = after.bet - me.bet - spec.toCall
        assertRule(added in spec.min..spec.max) { "seat ${me.seat} raised $added, outside ${spec.min} to ${spec.max}" }
        assertRule(after.chips == 0 || added >= s.minRaise || added == spec.max) { "seat ${me.seat} made a short raise of $added without being all in" }
        return "seat ${me.seat} raises $asked" to next
    }

    @Test
    fun randomGamesKeepEveryChipAndEveryRule() {
        for (seed in 0 until 1500) {
            val r = Random(seed)
            val setup = randomSetup(r)
            // Uneven stacks, each bought as it stands.
            var s = newGame(setup).let { game ->
                val stacks = game.players.map { if (r.nextInt(3) == 0) it.copy(chips = r.nextInt(1, setup.startingChips * 3 + 2)) else it }
                game.copy(players = stacks, ledger = stacks.map { Account(it.name, paidIn = it.chips) })
            }
            var bought = s.players.sumOf { it.chips.toLong() }
            s = s.withDealer(s.players.random(r).seat)
            var newcomers = 0
            val moves = ArrayDeque<String>()
            try {
                checkRules(s, bought)
                var steps = 0
                while (steps++ < 3000 && s.phase != Phase.GAME_OVER) {
                    if (r.nextInt(5) == 0) s = s.tick(r.nextInt(0, 400))
                    if (r.nextInt(50) == 0) s = s.togglePause()
                    val before = s
                    val move: String
                    when (s.phase) {
                        Phase.BETTING -> {
                            val roll = r.nextInt(100)
                            val seat = s.players.random(r).seat
                            val free = (0 until SEATS).filter { s.seatFree(it) }
                            when {
                                roll < 90 -> bet(s, r).let { (what, next) -> move = what; s = next }
                                roll < 94 -> { move = "seat $seat leaves"; s = s.leave(seat) }
                                roll < 97 -> {
                                    val chips = r.nextInt(1, 500)
                                    move = "seat $seat adds $chips"
                                    val next = s.addChips(seat, chips)
                                    if (next != s) bought += chips
                                    s = next
                                }
                                free.isNotEmpty() -> {
                                    val chips = r.nextInt(1, 500)
                                    // Sometimes someone who left comes back under their old name.
                                    val name = if (r.nextInt(4) == 0) s.ledger.random(r).name.lowercase() else "N${newcomers++}"
                                    move = "$name buys in for $chips"
                                    if (!s.nameTaken(name)) {
                                        s = s.addPlayer(free.random(r), name, chips)
                                        bought += chips
                                    }
                                }
                                else -> move = "nothing"
                            }
                        }
                        Phase.ROUND_END, Phase.HAND_END -> {
                            move = "the table moves on"
                            s = s.advance()
                            assertRule(s != before) { "the table is stuck at ${before.phase}" }
                        }
                        Phase.SHOWDOWN -> {
                            val winners = s.pots.map { pot -> pot.eligible.shuffled(r).take(r.nextInt(1, pot.eligible.size + 1)) }
                            move = "the table names $winners"
                            s = s.award(winners)
                        }
                        Phase.REBUY -> {
                            val broke = s.players.first { it.broke }
                            if (r.nextInt(3) == 0) {
                                move = "seat ${broke.seat} goes home"
                                s = s.giveUp(broke.seat)
                            } else {
                                val chips = r.nextInt(1, 300)
                                move = "seat ${broke.seat} buys back in for $chips"
                                s = s.rebuy(broke.seat, chips)
                                bought += chips
                            }
                            assertRule(s != before) { "seat ${broke.seat}'s answer changed nothing" }
                        }
                        else -> error("a game in ${s.phase} after the dealer was picked")
                    }
                    moves.addLast("$move: ${s.phase}, ${s.street}")
                    if (moves.size > 20) moves.removeFirst()
                    checkRules(s, bought)
                }
            } catch (e: Throwable) {
                throw AssertionError("seed $seed: ${e.message}\n" + moves.joinToString("\n"), e)
            }
        }
    }
}
