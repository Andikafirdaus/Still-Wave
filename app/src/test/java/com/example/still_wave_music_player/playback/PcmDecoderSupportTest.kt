package com.example.still_wave_music_player.playback

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class PcmDecoderSupportTest {
    @Test
    fun directSourcesAreRecognized() {
        assertTrue(PcmDecoderSupport.canUseDirectPcmScheme("content"))
        assertTrue(PcmDecoderSupport.canUseDirectPcmScheme("file"))
        assertTrue(PcmDecoderSupport.canUseDirectPcmScheme("https"))
    }

    @Test
    fun youtubeResolverSourceIsNotClaimedAsPcm() {
        assertFalse(PcmDecoderSupport.canUseDirectPcmScheme("ytm"))
    }
}
