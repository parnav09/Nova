package com.example

import com.example.domain.TrackingEngine
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class AiredEpisodeCapUnitTest {

    @Test
    fun effectiveAiredCount_prefersPositiveAiredCountThenNextAiringMinusOne() {
        assertEquals(8, TrackingEngine.effectiveAiredCount(airedCount = 8, nextAiringEp = 10, isOngoing = true))
        assertEquals(8, TrackingEngine.effectiveAiredCount(airedCount = null, nextAiringEp = 9, isOngoing = true))
        assertEquals(8, TrackingEngine.effectiveAiredCount(airedCount = 0, nextAiringEp = 9, isOngoing = true))
        assertNull(TrackingEngine.effectiveAiredCount(airedCount = null, nextAiringEp = 1, isOngoing = true))
        assertNull(TrackingEngine.effectiveAiredCount(airedCount = 8, nextAiringEp = 9, isOngoing = false))
        assertNull(TrackingEngine.effectiveAiredCount(airedCount = null, nextAiringEp = null, isOngoing = true))
    }

    @Test
    fun maxAllowed_strictlyCapsOngoingAtAiredCountEvenWithUnlockOrHigherTotal() {
        assertEquals(8, TrackingEngine.maxAllowed(total = null, isOngoing = true, unlockPlusOne = false, airedCount = 8))
        assertEquals(8, TrackingEngine.maxAllowed(total = null, isOngoing = true, unlockPlusOne = true, airedCount = 8))
        assertEquals(8, TrackingEngine.maxAllowed(total = 24, isOngoing = true, unlockPlusOne = true, airedCount = 8))
        assertEquals(24, TrackingEngine.maxAllowed(total = 24, isOngoing = true, unlockPlusOne = false, airedCount = null))
    }

    @Test
    fun step_clampsOngoingEpisodeExceedingAiredCountAndMarksRubberBand() {
        val result = TrackingEngine.step(
            currentStatus = "watching",
            currentProgress = 6,
            targetProgress = 12,
            total = null,
            isOngoing = true,
            unlockPlusOne = true,
            airedCount = 8
        )
        assertEquals(8, result.nextProgress)
        assertEquals(2, result.delta)
        assertTrue(result.rubberBandedAtLimit)
        assertFalse(result.completedNow)
    }

    @Test
    fun step_allowsDecrementFromAiredLimit() {
        val result = TrackingEngine.step(
            currentStatus = "watching",
            currentProgress = 8,
            targetProgress = 7,
            total = null,
            isOngoing = true,
            airedCount = 8
        )
        assertEquals(7, result.nextProgress)
        assertEquals(-1, result.delta)
        assertEquals("correction", result.ledgerKind)
        assertFalse(result.rubberBandedAtLimit)
    }

    @Test
    fun isAtAiredLimit_locksOnlyWhenOngoingAndAtOrAboveKnownAiredCount() {
        assertTrue(TrackingEngine.isAtAiredLimit(progress = 8, airedCount = 8, nextAiringEp = null, isOngoing = true))
        assertTrue(TrackingEngine.isAtAiredLimit(progress = 12, airedCount = 8, nextAiringEp = null, isOngoing = true))
        assertTrue(TrackingEngine.isAtAiredLimit(progress = 8, airedCount = null, nextAiringEp = 9, isOngoing = true))
        assertFalse(TrackingEngine.isAtAiredLimit(progress = 7, airedCount = 8, nextAiringEp = 9, isOngoing = true))
        assertFalse(TrackingEngine.isAtAiredLimit(progress = 8, airedCount = null, nextAiringEp = null, isOngoing = true))
        assertFalse(TrackingEngine.isAtAiredLimit(progress = 8, airedCount = 8, nextAiringEp = null, isOngoing = false))
    }

    @Test
    fun timeLeftAndToastMessages_matchExpectedAiredSemantics() {
        assertEquals(
            "2 to catch up · 48 min",
            TrackingEngine.formatTimeLeftLine(
                mediaType = "anime",
                progress = 6,
                total = null,
                airedCount = 8,
                isOngoing = true,
                runtimeMin = 24,
                runtimeSource = "provider",
                status = "watching"
            )
        )
        assertEquals(
            "Caught up",
            TrackingEngine.formatTimeLeftLine(
                mediaType = "anime",
                progress = 8,
                total = null,
                airedCount = 8,
                isOngoing = true,
                runtimeMin = 24,
                runtimeSource = "provider",
                status = "watching"
            )
        )
        assertEquals("All caught up. Next episode hasn't aired yet.", TrackingEngine.TOAST_CAUGHT_UP)
        assertEquals("Only 8 episodes have aired so far.", TrackingEngine.toastAiredLimit(8))
    }
}
