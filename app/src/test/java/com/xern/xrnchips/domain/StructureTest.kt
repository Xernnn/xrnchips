package com.xern.xrnchips.domain

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class StructureTest {
    private val deep = GameSetup(
        startingChips = 5000,
        unit = DurationUnit.HANDS,
        levels = listOf(BlindLevel(20, 10, duration = 8), BlindLevel(40, 20, ante = 5, duration = 8), BlindLevel(80, 40)),
        anteStyle = AnteStyle.BIG_BLIND,
        players = listOf(SetupPlayer(0, "Ann"), SetupPlayer(4, "Bob")),
        limit = Limit.POT,
    )

    @Test
    fun aStructureKeepsTheChipsAndLevelsButNotThePlayersOrTheLimit() {
        val saved = deep.structure(" Deep ")
        assertEquals("Deep", saved.name)
        val tonight = GameSetup(players = listOf(SetupPlayer(2, "Cat"), SetupPlayer(6, "Dan"))).with(saved)
        assertEquals(5000, tonight.startingChips)
        assertEquals(DurationUnit.HANDS, tonight.unit)
        assertEquals(deep.levels, tonight.levels)
        assertEquals(AnteStyle.BIG_BLIND, tonight.anteStyle)
        assertEquals(listOf("Cat", "Dan"), tonight.players.map { it.name })
        assertEquals(Limit.NONE, tonight.limit)
        assertTrue(tonight.follows(saved))
        assertFalse(tonight.withBig(0, 30).follows(saved))
    }

    @Test
    fun aStructureFromAnotherVersionCannotBreakThePlayScreen() {
        val odd = Structure("Odd", startingChips = 0, levels = emptyList())
        val setup = GameSetup().with(odd)
        assertEquals(1, setup.startingChips)
        assertEquals(listOf(BlindLevel()), setup.levels)
    }

    @Test
    fun savingUnderAnExistingNameReplacesItInPlace() {
        val quick = GameSetup().structure("Quick")
        val list = listOf(quick, deep.structure("Deep"))
        val faster = GameSetup().withDuration(0, 10).structure("QUICK")
        assertEquals(listOf("QUICK", "Deep"), list.keeping(faster).map { it.name })
        assertEquals(10, list.keeping(faster)[0].levels[0].duration)
        assertEquals(listOf("Deep"), list.without("quick").map { it.name })
    }

    @Test
    fun theOldestDropsOffOnceTheListIsFull() {
        val full = (1..MAX_STRUCTURES).map { GameSetup().structure("S$it") }
        val next = full.keeping(GameSetup().structure("New"))
        assertEquals(MAX_STRUCTURES, next.size)
        assertEquals("S2", next.first().name)
        assertEquals("New", next.last().name)
    }
}
