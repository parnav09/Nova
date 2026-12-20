package com.example

import com.example.domain.TrackingEngine
import com.example.ui.design.NovaHaptics
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class TrackingStatusAndHapticsUnitTest {

    @Test
    fun completedDecrement_revertsBackToWatching() {
        val res = TrackingEngine.step(
            currentStatus = "completed",
            currentProgress = 500,
            targetProgress = 499,
            total = 500,
            isOngoing = false
        )
        assertEquals(499, res.nextProgress)
        assertEquals(-1, res.delta)
        assertTrue(res.revertedFromCompleted)
        assertTrue(res.movedToWatching)
        assertFalse(res.completedNow)
        assertFalse(res.movedToWatchlist)
        assertEquals("correction", res.ledgerKind)
    }

    @Test
    fun watchingAndCompletedDecrementToZero_revertsToWatchlist() {
        val fromWatching = TrackingEngine.step(
            currentStatus = "watching",
            currentProgress = 1,
            targetProgress = 0,
            total = 12,
            isOngoing = false
        )
        assertEquals(0, fromWatching.nextProgress)
        assertTrue(fromWatching.movedToWatchlist)
        assertFalse(fromWatching.movedToWatching)

        val fromCompletedSingle = TrackingEngine.step(
            currentStatus = "completed",
            currentProgress = 1,
            targetProgress = 0,
            total = 1,
            isOngoing = false
        )
        assertEquals(0, fromCompletedSingle.nextProgress)
        assertTrue(fromCompletedSingle.movedToWatchlist)
        assertFalse(fromCompletedSingle.movedToWatching)
    }

    @Test
    fun watchlistIncrement_movesToWatchingOrCompleted() {
        val toWatching = TrackingEngine.step(
            currentStatus = "watchlist",
            currentProgress = 0,
            targetProgress = 1,
            total = 12,
            isOngoing = false
        )
        assertTrue(toWatching.movedToWatching)
        assertFalse(toWatching.completedNow)

        val toCompleted = TrackingEngine.step(
            currentStatus = "watchlist",
            currentProgress = 0,
            targetProgress = 1,
            total = 1,
            isOngoing = false
        )
        assertTrue(toCompleted.completedNow)
        assertFalse(toCompleted.movedToWatching)
    }

    @Test
    fun finiteTotal_neverExceedsCap_andCompletionCapHelperWorks() {
        val capped = TrackingEngine.step(
            currentStatus = "watching",
            currentProgress = 500,
            targetProgress = 501,
            total = 500,
            isOngoing = false
        )
        assertEquals(500, capped.nextProgress)
        assertEquals(0, capped.delta)
        assertTrue(capped.rubberBandedAtLimit)

        assertTrue(TrackingEngine.isAtCompletionCap("completed", 499, 500, false))
        assertTrue(TrackingEngine.isAtCompletionCap("watching", 500, 500, false))
        assertFalse(TrackingEngine.isAtCompletionCap("watching", 499, 500, false))
        assertFalse(TrackingEngine.isAtCompletionCap("watching", 1100, 1100, true))
    }

    @Test
    fun onHoldAndDropped_preserveManualStatusUnlessCompleted() {
        val onHoldStep = TrackingEngine.step(
            currentStatus = "onhold",
            currentProgress = 4,
            targetProgress = 3,
            total = 12,
            isOngoing = false
        )
        assertFalse(onHoldStep.movedToWatching)
        assertFalse(onHoldStep.movedToWatchlist)
        assertFalse(onHoldStep.completedNow)

        val droppedComplete = TrackingEngine.step(
            currentStatus = "dropped",
            currentProgress = 11,
            targetProgress = 12,
            total = 12,
            isOngoing = false
        )
        assertTrue(droppedComplete.completedNow)
    }

    @Test
    fun hapticsCooldown_throttlesRapidTapsAt40ms() {
        var now = 1_000L
        val haptics = NovaHaptics(context = null, clockMs = { now })

        assertTrue(haptics.tryConsumeMicroSlot(NovaHaptics.TICK_COOLDOWN_MS))
        now += 20L
        assertFalse(haptics.tryConsumeMicroSlot(NovaHaptics.TICK_COOLDOWN_MS))
        now += 19L
        assertFalse(haptics.tryConsumeMicroSlot(NovaHaptics.TICK_COOLDOWN_MS))
        now += 1L // exactly 40ms
        assertTrue(haptics.tryConsumeMicroSlot(NovaHaptics.TICK_COOLDOWN_MS))
    }
}
