package com.xern.xrnchips.ui

import com.xern.xrnchips.domain.BlindLevel
import com.xern.xrnchips.domain.GameSetup
import com.xern.xrnchips.domain.SetupPlayer
import com.xern.xrnchips.domain.newGame
import com.xern.xrnchips.domain.withDealer
import org.junit.Assert.assertEquals
import org.junit.Test

class LoadFactsTest {
    /** A deep game: every amount on the card runs past a thousand. */
    private val game = newGame(
        GameSetup(
            startingChips = 25_000,
            levels = listOf(BlindLevel(2_000, 1_000, ante = 1_500)),
            players = listOf(SetupPlayer(0, "Ann"), SetupPlayer(4, "Bob")),
        ),
    ).withDealer(0)

    @Test
    fun aSavedGameShowsItsAmountsAsTheTableDoes() {
        // The table writes 1,037; the Load screen wrote 1037.
        assertEquals(
            listOf("Street" to "Preflop", "Pot" to "6,000", "BB" to "2,000", "SB" to "1,000", "Ante" to "1,500", "Hand" to "1"),
            handFacts(game),
        )
        assertEquals(listOf("Ann" to "22,500", "Bob" to "21,500"), stackFacts(game))
    }
}
