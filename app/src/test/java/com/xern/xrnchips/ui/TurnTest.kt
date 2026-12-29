package com.xern.xrnchips.ui

import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.runtime.snapshots.SnapshotStateObserver
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class TurnTest {
    /** One second of the pulse at 120 frames a second, as rememberPulse runs it: how often what [read] looks at asks to be drawn again. */
    private fun drawn(read: (breath: () -> Float) -> () -> Unit): Int {
        val pulse = mutableFloatStateOf(0.7f)
        val draw = read { pulse.floatValue }
        var count = 0
        val observer = SnapshotStateObserver { it() }
        val changed = { _: Unit -> count++; Unit }
        observer.start()
        observer.observeReads(Unit, changed, draw)
        for (frame in 1..120) {
            val at = frame / 120f / 0.7f
            pulse.floatValue = 0.7f + 0.3f * FastOutSlowInEasing.transform(if (at <= 1f) at else 2f - at)
            Snapshot.sendApplyNotifications()
            observer.observeReads(Unit, changed, draw)
        }
        observer.stop()
        return count
    }

    @Test
    fun aSeatWhoseTurnItIsIsDrawnOnlyWhenItLooksDifferent() {
        val before = drawn { breath -> { check(breath() > 0) } }
        assertTrue("$before", before >= 115)
        val calm = drawn { breath ->
            val look by derivedStateOf { outline(breath()) }
            ({ look })
        }
        assertTrue("$calm", calm in 10..30)
    }

    @Test
    fun theOutlineIsNeverHalfAStepOff() {
        for (step in 0..300) {
            val breath = 0.7f + step / 1000f
            val (glow, ring) = outline(breath)
            assertEquals(0.07f * breath * 255, glow.toFloat(), 0.501f)
            assertEquals((0.85f + 0.15f * breath) * 255, ring.toFloat(), 0.501f)
        }
    }
}
