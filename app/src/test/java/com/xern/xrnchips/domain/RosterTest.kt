package com.xern.xrnchips.domain

import org.junit.Assert.assertEquals
import org.junit.Test

class RosterTest {
    @Test
    fun theLastGamesPlayersComeFirstAndNobodyTwice() {
        val before = listOf("Eve", "Ann", "Finn")
        // Ann played again as "ann": one person, the newest spelling.
        assertEquals(listOf("Bob", "ann", "Eve", "Finn"), before.remembering(listOf(" Bob ", "ann", "", "BOB")))
    }

    @Test
    fun theListStopsAtItsLengthDroppingTheOldest() {
        val full = (1..KNOWN_PLAYERS).map { "P$it" }
        val next = full.remembering(listOf("New"))
        assertEquals(KNOWN_PLAYERS, next.size)
        assertEquals("New", next.first())
        assertEquals("P${KNOWN_PLAYERS - 1}", next.last())
    }

    @Test
    fun forgettingIgnoresCapitals() {
        assertEquals(listOf("Ann", "Cat"), listOf("Ann", "Bob", "Cat").forgetting("bob"))
    }

    @Test
    fun aSeatIsOfferedTheNamesNotTakenThatStartWithWhatIsTyped() {
        val known = listOf("Ann", "Anna", "Bob", "Cat")
        val seated = setOf("cat")
        val taken = { name: String -> name.lowercase() in seated }
        assertEquals(listOf("Ann", "Anna", "Bob"), known.offered("", taken))
        assertEquals(listOf("Ann", "Anna"), known.offered("an", taken))
        // A name typed in full is not offered again; the longer one still is.
        assertEquals(listOf("Anna"), known.offered("Ann", taken))
        assertEquals(emptyList<String>(), known.offered("C", taken))
    }
}
