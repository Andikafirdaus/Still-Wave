package com.example.still_wave_music_player.playback

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.abs

class AutoMixBassSwapMathTest {

    @Test
    fun outgoingCurveStartsAtZeroEndsAtTargetAndNeverIncreases() {
        val target = -1000f
        assertEquals(0f, AutoMixBassSwap.levelMb(target, incoming = false, progress = 0f), 1e-4f)
        assertEquals(target, AutoMixBassSwap.levelMb(target, incoming = false, progress = 1f), 1e-4f)

        var prev = AutoMixBassSwap.levelMb(target, incoming = false, progress = 0f)
        for (i in 1..100) {
            val p = i / 100f
            val cur = AutoMixBassSwap.levelMb(target, incoming = false, progress = p)
            assertTrue("Outgoing increased at p=$p: $prev -> $cur", cur <= prev + 1e-4f)
            prev = cur
        }
    }

    @Test
    fun incomingCurveHoldsTargetThroughPointSixThenRisesSmoothlyToZero() {
        val target = -1000f
        for (p in listOf(0f, 0.1f, 0.3f, 0.5f, 0.6f)) {
            assertEquals(
                "Expected target at p=$p",
                target,
                AutoMixBassSwap.levelMb(target, incoming = true, progress = p),
                1e-4f
            )
        }
        assertEquals(0f, AutoMixBassSwap.levelMb(target, incoming = true, progress = 1f), 1e-4f)

        var prev = AutoMixBassSwap.levelMb(target, incoming = true, progress = 0.6f)
        for (i in 61..100) {
            val p = i / 100f
            val cur = AutoMixBassSwap.levelMb(target, incoming = true, progress = p)
            assertTrue("Incoming decreased at p=$p: $prev -> $cur", cur >= prev - 1e-4f)
            prev = cur
        }
    }

    @Test
    fun incomingCurveIsContinuousAtPointSix() {
        val before = AutoMixBassSwap.levelMb(-1000f, incoming = true, progress = 0.5999f)
        val after = AutoMixBassSwap.levelMb(-1000f, incoming = true, progress = 0.6001f)
        assertTrue("Discontinuity at 0.6: |${before} - ${after}|", abs(before - after) < 1f)
    }

    @Test
    fun stepJumpBoundedForTwelveAndThirtyTwoStepsAcrossAllTargets() {
        val targets = listOf(-1000f, -500f, -300f)
        val stepCounts = listOf(12, 32)
        for (target in targets) {
            val mag = abs(target)
            for (steps in stepCounts) {
                val maxInJump = mag / (0.4f * steps) + 1f
                val maxOutJump = mag / steps + 1f

                var prevIn = AutoMixBassSwap.levelMb(target, incoming = true, progress = 0f)
                var prevOut = AutoMixBassSwap.levelMb(target, incoming = false, progress = 0f)
                for (step in 1..steps) {
                    val p = step.toFloat() / steps
                    val curIn = AutoMixBassSwap.levelMb(target, incoming = true, progress = p)
                    val curOut = AutoMixBassSwap.levelMb(target, incoming = false, progress = p)
                    val jumpIn = abs(curIn - prevIn)
                    val jumpOut = abs(curOut - prevOut)
                    assertTrue(
                        "Incoming jump too big for target=$target steps=$steps step=$step: $jumpIn > $maxInJump",
                        jumpIn <= maxInJump
                    )
                    assertTrue(
                        "Outgoing jump too big for target=$target steps=$steps step=$step: $jumpOut > $maxOutJump",
                        jumpOut <= maxOutJump
                    )
                    prevIn = curIn
                    prevOut = curOut
                }
            }
        }
    }
}
