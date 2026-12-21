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
    fun coldStartGate_playsOncePerFreshProcess() {
        assertTrue(SplashColdStartGate.shouldShowSplash(hasSavedInstanceState = false))
        assertFalse(SplashColdStartGate.shouldShowSplash(hasSavedInstanceState = true))

        SplashColdStartGate.markCompleted()

        assertFalse(SplashColdStartGate.shouldShowSplash(hasSavedInstanceState = false))
        assertFalse(SplashColdStartGate.shouldShowSplash(hasSavedInstanceState = true))
    }

    @Test
    fun fullTimeline_matches800msChoreographyAndStages() {
        assertEquals(800, SplashTimeline.COLD_START_DURATION_MS)
        assertEquals(480, SplashTimeline.SIMPLIFIED_DURATION_MS)

        val start = SplashTimeline.sample(0f, isSimplified = false)
        assertEquals(1.0f, start.backdropAlpha, 0.001f)
        assertEquals(0.0f, start.logoAlpha, 0.001f)
        assertEquals(0.0f, start.sweepAlpha, 0.001f)
        assertEquals(0.985f, start.homeScale, 0.001f)
        assertFalse(start.isInteractivePassThrough)
        assertFalse(start.isFinished)

        // Stage 1 settled & Stage 2 diagonal glass light sweep active at midpoint
        val midSweep = SplashTimeline.sample(0.475f, isSimplified = false)
        assertTrue(midSweep.logoAlpha > 0.99f)
        assertTrue(midSweep.haloAlpha > 0.85f)
        assertTrue(midSweep.sweepProgress in 0.3f..0.7f)
        assertTrue(midSweep.sweepAlpha > 0.20f)
        assertFalse(midSweep.isInteractivePassThrough)

        // Just before Stage 3 dissolve
        val preExit = SplashTimeline.sample(0.69f, isSimplified = false)
        assertFalse(preExit.isInteractivePassThrough)
        assertEquals(1.0f, preExit.backdropAlpha, 0.001f)

        // Stage 3 dissolve in progress — touch pass-through open & Home settling toward 1.0
        val midExit = SplashTimeline.sample(0.85f, isSimplified = false)
        assertTrue(midExit.isInteractivePassThrough)
        assertTrue(midExit.backdropAlpha in 0.1f..0.9f)
        assertTrue(midExit.logoScale > 1.00f && midExit.logoScale < 1.06f)
        assertTrue(midExit.homeScale in 0.985f..1.00f)

        // Final frame completely dissolved
        val end = SplashTimeline.sample(1.0f, isSimplified = false)
        assertEquals(0.0f, end.backdropAlpha, 0.001f)
        assertEquals(0.0f, end.logoAlpha, 0.001f)
        assertEquals(0.0f, end.haloAlpha, 0.001f)
        assertEquals(1.0f, end.homeScale, 0.001f)
        assertTrue(end.isInteractivePassThrough)
        assertTrue(end.isFinished)
    }

    @Test
    fun simplifiedTimeline_skipsSweepAndRespectsReducedMotion() {
        val mid = SplashTimeline.sample(0.45f, isSimplified = true)
        assertEquals(0.0f, mid.sweepAlpha, 0.001f)
        assertEquals(0.0f, mid.sweepProgress, 0.001f)
        assertTrue(mid.logoAlpha > 0.9f)
        assertFalse(mid.isInteractivePassThrough)

        val exit = SplashTimeline.sample(0.82f, isSimplified = true)
        assertTrue(exit.isInteractivePassThrough)
        assertTrue(exit.backdropAlpha < 1.0f)

        val done = SplashTimeline.sample(1.0f, isSimplified = true)
        assertEquals(0.0f, done.logoAlpha, 0.001f)
        assertEquals(0.0f, done.backdropAlpha, 0.001f)
        assertTrue(done.isFinished)
    }

    @Test
    fun timeline_clampsOutOfRangeProgressSafely() {
        val under = SplashTimeline.sample(-0.5f, isSimplified = false)
        assertEquals(0.0f, under.rawProgress, 0.001f)
        assertFalse(under.isFinished)

        val over = SplashTimeline.sample(1.8f, isSimplified = false)
        assertEquals(1.0f, over.rawProgress, 0.001f)
        assertTrue(over.isFinished)
    }
}
