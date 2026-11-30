package com.example.still_wave_music_player.playback

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class PcmDualDeckMixerTest {
    private val mixer = PcmDualDeckMixer()

    @Test
    fun progressZeroUsesOutgoingDeck() {
        val result = mixer.mixEqualPower(
            outgoing = shortArrayOf(10_000, -10_000),
            incoming = shortArrayOf(-20_000, 20_000),
            progress = 0f
        )
        assertEquals(10_000, result[0].toInt())
        assertEquals(-10_000, result[1].toInt())
    }

    @Test
    fun progressOneUsesIncomingDeck() {
        val result = mixer.mixEqualPower(
            outgoing = shortArrayOf(10_000, -10_000),
            incoming = shortArrayOf(-20_000, 20_000),
            progress = 1f
        )
        assertEquals(-20_000, result[0].toInt())
        assertEquals(20_000, result[1].toInt())
    }

    @Test
    fun clippingIsPrevented() {
        val result = mixer.mixEqualPower(
            outgoing = shortArrayOf(Short.MAX_VALUE, Short.MAX_VALUE),
            incoming = shortArrayOf(Short.MAX_VALUE, Short.MAX_VALUE),
            progress = 0.5f
        )
        assertTrue(result.all { it == Short.MAX_VALUE })
    }
}
