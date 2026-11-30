package com.example.still_wave_music_player

import android.app.Application
import com.example.still_wave_music_player.data.remote.AppleMusicToken
import com.example.still_wave_music_player.data.remote.ArtistArtworkApi
import java.io.File

class MusikApp : Application() {
    override fun onCreate() {
        super.onCreate()
        val dir = File(cacheDir, "artist-artwork")
        AppleMusicToken.cacheDir = dir
        ArtistArtworkApi.cacheDir = dir
    }
}