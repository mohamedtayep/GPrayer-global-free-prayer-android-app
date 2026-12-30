package com.gprayer.app.core

import android.content.Context
import android.media.AudioAttributes
import android.media.MediaPlayer

/**
 * The live Quran radio from Cairo, played straight from its own stream.
 * Nothing is downloaded or stored; stopping the player ends the connection.
 */
object RadioPlayer {

    /** Verified live stream of إذاعة القرآن الكريم من القاهرة (MP3, 64 kbps). */
    const val STREAM_URL = "https://stream.radiojar.com/8s5u5tpdtwzuv"

    private var player: MediaPlayer? = null
    var isPlaying: Boolean = false
        private set

    fun toggle(context: Context, onError: (Boolean) -> Unit): Boolean {
        if (isPlaying) {
            stop()
            return false
        }
        return try {
            val mp = MediaPlayer()
            mp.setAudioAttributes(
                AudioAttributes.Builder()
                    .setUsage(AudioAttributes.USAGE_MEDIA)
                    .setContentType(AudioAttributes.CONTENT_TYPE_MUSIC)
                    .build()
            )
            mp.setDataSource(STREAM_URL)
            mp.setOnPreparedListener {
                it.start()
                isPlaying = true
            }
            mp.setOnErrorListener { _, _, _ ->
                stop()
                onError(true)
                true
            }
            mp.setOnCompletionListener { stop() }
            mp.prepareAsync()
            player = mp
            true
        } catch (e: Exception) {
            stop()
            onError(true)
            false
        }
    }

    fun stop() {
        try {
            player?.let {
                if (it.isPlaying) it.stop()
                it.release()
            }
        } catch (e: Exception) {
            // Already released or never prepared.
        }
        player = null
        isPlaying = false
    }
}
