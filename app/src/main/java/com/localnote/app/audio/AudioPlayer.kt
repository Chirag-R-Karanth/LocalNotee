package com.localnote.app.audio

import android.content.Context
import android.media.AudioAttributes
import android.media.AudioFocusRequest
import android.media.AudioManager
import android.media.MediaPlayer
import android.os.Handler
import android.os.Looper
import com.localnote.app.data.AudioClipEntity
import kotlinx.coroutines.flow.MutableStateFlow

internal data class Playback(val clipId: String, val positionMs: Long)

internal class AudioPlayer(context: Context) {
    private val audio = context.getSystemService(AudioManager::class.java)
    private val handler = Handler(Looper.getMainLooper())
    private val attributes = AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_MEDIA)
        .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH).build()
    private val focus = AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN)
        .setAudioAttributes(attributes)
        .setOnAudioFocusChangeListener({ change -> if (change < 0) stop() }, handler)
        .build()
    private var player: MediaPlayer? = null
    private var focused = false
    val playback = MutableStateFlow<Playback?>(null)
    val error = MutableStateFlow<String?>(null)

    private val tick = object : Runnable {
        override fun run() {
            val active = player ?: return
            playback.value = playback.value?.copy(positionMs = active.currentPosition.toLong())
            handler.postDelayed(this, 80L)
        }
    }

    fun play(clip: AudioClipEntity, offset: Long = 0L) {
        stop()
        error.value = null
        val next = MediaPlayer()
        player = next
        try {
            next.setAudioAttributes(attributes)
            next.setDataSource(clip.filePath)
            next.setOnCompletionListener { if (player === it) stop() }
            next.setOnErrorListener { failed, _, _ ->
                if (player === failed) fail()
                true
            }
            next.setOnPreparedListener { prepared ->
                if (player === prepared) {
                    try {
                        focused = audio.requestAudioFocus(focus) == AudioManager.AUDIOFOCUS_REQUEST_GRANTED
                        if (!focused) fail()
                        else {
                            val position = offset.coerceIn(0L, (prepared.duration - 1).coerceAtLeast(0).toLong())
                            if (position == 0L) start(prepared, clip.id, position)
                            else {
                                prepared.setOnSeekCompleteListener { seeked ->
                                    if (player === seeked) start(seeked, clip.id, position)
                                }
                                prepared.seekTo(position, MediaPlayer.SEEK_CLOSEST)
                            }
                        }
                    } catch (_: RuntimeException) { fail() }
                }
            }
            next.prepareAsync()
        } catch (_: Exception) { fail() }
    }

    private fun start(prepared: MediaPlayer, id: String, position: Long) {
        try {
            prepared.start()
            playback.value = Playback(id, position)
            handler.post(tick)
        } catch (_: RuntimeException) { fail() }
    }

    private fun fail() {
        stop()
        error.value = "Couldn't play the audio."
    }

    fun stop() {
        handler.removeCallbacks(tick)
        player?.release()
        player = null
        playback.value = null
        if (focused) audio.abandonAudioFocusRequest(focus)
        focused = false
    }
}
