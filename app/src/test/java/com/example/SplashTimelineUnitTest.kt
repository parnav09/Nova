package com.example

import com.example.ui.splash.SplashColdStartGate
import com.example.ui.splash.SplashTimeline
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

class SplashTimelineUnitTest {

    @Before
    fun setUp() {
        SplashColdStartGate.resetForTesting()
    }

    @Test
    fun coldStartGate_showsOnceThenSkipsWarmLaunches() {
        assertTrue(SplashColdStartGate.shouldShowSplash(hasSavedInstanceState = false))
        assertFalse(SplashColdStartGate.shouldShowSplash(hasSavedInstanceState = true))

        SplashColdStartGate.markCompleted()

        assertFalse(SplashColdStartGate.shouldShowSplash(hasSavedInstanceState = false))
        assertFalse(SplashColdStartGate.shouldShowSplash(hasSavedInstanceState = true))
    }

    @Test
    fun fullTimeline_matchesFourStageChoreography() {
        val start = SplashTimeline.sample(0f, isSimplified = false)
        assertEquals(0f, start.ribbonDrawProgress, 0.001f)
        assertEquals(0f, start.wordmarkAlpha, 0.001f)
        assertEquals(1f, start.splashAlpha, 0.001f)
        assertFalse(start.isInteractivePassThrough)
        assertFalse(start.isFinished)

        // Stage 1 complete around 620ms (~0.44)
        val ignited = SplashTimeline.sample(0.45f, isSimplified = false)
        assertEquals(1f, ignited.ribbonDrawProgress, 0.01f)
        assertTrue(ignited.splashScale in 0.99f..1.01f)
        assertTrue(ignited.flareIntensity > 0f)

        // Stage 2 glow sweep & wisps active
        val sweep = SplashTimeline.sample(0.65f, isSimplified = false)
        assertTrue(sweep.energySweepPhase > 0.3f)
        assertTrue(sweep.wispProgress > 0.7f)
        assertTrue(sweep.dustAlpha > 0.5f)
        assertTrue(sweep.wordmarkAlpha > 0.4f)

        // Stage 3 wordmark settled just before exit
        val preExit = SplashTimeline.sample(0.79f, isSimplified = false)
        assertEquals(1f, preExit.wordmarkAlpha, 0.01f)
        assertEquals(0f, preExit.wordmarkOffsetFactor, 0.01f)
        assertFalse(preExit.isInteractivePassThrough)

        // Stage 4 portal dissolve active + touch pass-through enabled
        val midExit = SplashTimeline.sample(0.90f, isSimplified = false)
        assertTrue(midExit.isInteractivePassThrough)
        assertTrue(midExit.splashScale > 1.01f)
        assertTrue(midExit.splashAlpha in 0.05f..0.95f)
        assertTrue(midExit.homeScale in 0.97f..1.00f)

        // Complete at 1.0f
        val end = SplashTimeline.sample(1.0f, isSimplified = false)
        assertEquals(1.12f, end.splashScale, 0.001f)
        assertEquals(0f, end.splashAlpha, 0.001f)
        assertEquals(1f, end.homeScale, 0.001f)
        assertTrue(end.isInteractivePassThrough)
        assertTrue(end.isFinished)
    }

    @Test
    fun simplifiedTimeline_disablesHeavyEffectsAndCrossfadesCleanly() {
        val mid = SplashTimeline.sample(0.55f, isSimplified = true)
        assertEquals(0f, mid.flareIntensity, 0.0001f)
        assertEquals(0f, mid.wispProgress, 0.0001f)
        assertEquals(0f, mid.dustAlpha, 0.0001f)
        assertEquals(1f, mid.ribbonDrawProgress, 0.001f)

        val exit = SplashTimeline.sample(0.85f, isSimplified = true)
        assertTrue(exit.isInteractivePassThrough)
        assertTrue(exit.splashScale <= 1.02f)

        val done = SplashTimeline.sample(1f, isSimplified = true)
        assertTrue(done.isFinished)
        assertEquals(0f, done.splashAlpha, 0.0001f)
        assertEquals(1f, done.homeScale, 0.0001f)
    }

    @Test
    fun timeline_clampsOutOfRangeInputsSafely() {
        val under = SplashTimeline.sample(-0.5f, isSimplified = false)
        assertEquals(0f, under.rawProgress, 0.0001f)
        assertEquals(1f, under.splashAlpha, 0.0001f)

        val over = SplashTimeline.sample(1.8f, isSimplified = false)
        assertEquals(1f, over.rawProgress, 0.0001f)
        assertTrue(over.isFinished)
        assertEquals(0f, over.splashAlpha, 0.0001f)
    }
}
