package com.xern.xrnchips.ui

import com.xern.xrnchips.data.SavedGame
import com.xern.xrnchips.domain.GameSetup
import com.xern.xrnchips.domain.GameState
import com.xern.xrnchips.domain.Phase
import com.xern.xrnchips.domain.SetupPlayer
import com.xern.xrnchips.domain.newGame
import com.xern.xrnchips.domain.withDealer
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class ContinueTest {
    private val playing = newGame(GameSetup(players = listOf(SetupPlayer(0, "Ann"), SetupPlayer(4, "Bob")))).withDealer(0)
    private val over = playing.copy(phase = Phase.GAME_OVER, winner = 0)

    private fun auto(state: GameState) = SavedGame("autosave", 2_000L, auto = true, state = state)
    private fun byHand(state: GameState) = SavedGame("save-1000", 1_000L, state = state)

    @Test
    fun continueOpensTheAutosaveOfAGameStillBeingPlayed() {
        assertEquals(auto(playing), continuable(listOf(auto(playing), byHand(playing))))
    }

    @Test
    fun aFinishedGameIsNotOfferedByContinue() {
        // "Ann wins!", then Exit: Continue opened the winner dialog again.
        assertNull(continuable(listOf(auto(over))))
        // Nor does it fall back to a game saved by hand: that one is under Load.
        assertNull(continuable(listOf(auto(over), byHand(playing))))
    }

    @Test
    fun withoutAnAutosaveThereIsNoContinue() {
        assertNull(continuable(listOf(byHand(playing))))
        assertNull(continuable(emptyList()))
    }
}
