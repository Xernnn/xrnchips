package com.xern.xrnchips.domain

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** The last minute of a level on the clock: a sound and a buzz once, and the countdown in amber. */
class WarningTest {
    private val players = listOf(SetupPlayer(0, "Ann"), SetupPlayer(4, "Bob"))

    private fun dealt(vararg levels: BlindLevel, unit: DurationUnit = DurationUnit.MINUTES) =
        newGame(GameSetup(levels = levels.toList(), unit = unit, players = players)).withDealer(0)

    @Test
    fun theWarningComesOnceAsTheLastMinuteStarts() {
        var s = dealt(BlindLevel(10, 5, duration = 2), BlindLevel(20, 10))
        val early = s.tick(59)
        assertFalse(early.reachedWarning(s))
        assertFalse(early.blindsClose())
        s = early.tick(1)
        assertTrue(s.reachedWarning(early))
        assertTrue(s.blindsClose())
        // Already in the last minute: no second warning.
        assertFalse(s.tick(1).reachedWarning(s))
        assertTrue(s.tick(1).blindsClose())
    }

    @Test
    fun timeAwayThatLandsInTheLastMinuteWarnsButOneThatEndsTheLevelDoesNot() {
        val s = dealt(BlindLevel(10, 5, duration = 5), BlindLevel(20, 10))
        assertTrue(s.tick(270).reachedWarning(s))
        val over = s.tick(400)
        assertFalse(over.reachedWarning(s))
        // The level is used up: the blinds rise with the next deal, still in amber.
        assertTrue(over.blindsClose())
    }

    @Test
    fun aOneMinuteLevelDoesNotWarnAsItStarts() {
        val s = dealt(BlindLevel(10, 5, duration = 1), BlindLevel(20, 10))
        assertTrue(s.blindsClose())
        assertFalse(s.tick(1).reachedWarning(s))
    }

    @Test
    fun aPausedClockAndTheLastLevelNeverWarn() {
        val s = dealt(BlindLevel(10, 5, duration = 2), BlindLevel(20, 10)).tick(59)
        val paused = s.togglePause()
        assertFalse(paused.tick(10).reachedWarning(paused))
        val last = dealt(BlindLevel(10, 5, duration = 2))
        assertFalse(last.tick(70).reachedWarning(last))
        assertFalse(last.tick(70).blindsClose())
    }

    @Test
    fun levelsCountedInHandsAreAmberOnlyWhenTheBlindsRiseNextHand() {
        var s = dealt(BlindLevel(10, 5, duration = 2), BlindLevel(20, 10), unit = DurationUnit.HANDS)
        assertFalse(s.blindsClose()) // one more hand after this one
        s = s.fold().settled()
        assertTrue(s.blindsClose()) // the second and last hand of the level
        assertFalse(s.reachedWarning(s))
    }
}
