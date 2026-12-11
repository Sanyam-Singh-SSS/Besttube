package com.example.player

import android.content.Context
import android.content.Intent
import androidx.annotation.OptIn
import androidx.media3.common.AudioAttributes
import androidx.media3.common.C
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.okhttp.OkHttpDataSource
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory
import com.example.data.youtube.InnerTubeClient

object PulsePlayerHolder {
    @Volatile
    private var exoPlayer: ExoPlayer? = null

    @OptIn(UnstableApi::class)
    fun getOrCreatePlayer(context: Context): ExoPlayer {
        return exoPlayer ?: synchronized(this) {
            exoPlayer ?: buildPlayer(context.applicationContext).also { exoPlayer = it }
        }
    }

    @OptIn(UnstableApi::class)
    fun createOkHttpDataSourceFactory(): OkHttpDataSource.Factory {
        return OkHttpDataSource.Factory(InnerTubeClient.defaultOkHttpClient())
            .setUserAgent(InnerTubeClient.ANDROID_VR_USER_AGENT)
            .setDefaultRequestProperties(
                mapOf(
                    "Origin" to "https://www.youtube.com",
                    "Referer" to "https://www.youtube.com/"
                )
            )
    }

    @OptIn(UnstableApi::class)
    private fun buildPlayer(appContext: Context): ExoPlayer {
        val audioAttributes = AudioAttributes.Builder()
            .setUsage(C.USAGE_MEDIA)
            .setContentType(C.AUDIO_CONTENT_TYPE_MOVIE)
            .build()

        val mediaSourceFactory = DefaultMediaSourceFactory(createOkHttpDataSourceFactory())

        return ExoPlayer.Builder(appContext)
            .setMediaSourceFactory(mediaSourceFactory)
            .setAudioAttributes(audioAttributes, true)
            .setHandleAudioBecomingNoisy(true)
            .setWakeMode(C.WAKE_MODE_NETWORK)
            .build()
    }

    fun ensurePlaybackServiceStarted(context: Context) {
        try {
            val intent = Intent(context.applicationContext, PulseMediaPlaybackService::class.java)
            context.applicationContext.startService(intent)
        } catch (_: Exception) {
            // Foreground promotion occurs automatically via MediaSessionService when playing
        }
    }

    fun release() {
        synchronized(this) {
            exoPlayer?.release()
            exoPlayer = null
        }
    }
}
