package com.localnote.app.audio

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.media.MediaRecorder
import android.os.Build
import android.os.IBinder
import android.os.SystemClock
import androidx.core.content.ContextCompat
import com.localnote.app.LocalNoteApplication
import com.localnote.app.MainActivity
import com.localnote.app.data.AudioClipEntity
import java.io.File
import java.util.UUID
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

internal data class Recording(val clip: AudioClipEntity, val startedElapsed: Long)

internal class RecordingService : Service() {
    private val app get() = application as LocalNoteApplication
    private var recorder: MediaRecorder? = null
    private var active: Recording? = null
    private var stopping = false

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.action == ACTION_STOP) {
            finishRecording()
        } else if (recorder == null && !stopping) {
            val notebook = intent?.getStringExtra(EXTRA_NOTEBOOK)
            if (notebook == null) stopSelf()
            else {
                try {
                    startForeground(42, notification())
                    begin(notebook)
                } catch (_: Exception) {
                    error.value = "Couldn't start microphone recording."
                    finishRecording()
                }
            }
        }
        return START_NOT_STICKY
    }

    @Suppress("DEPRECATION")
    private fun begin(notebook: String) {
        val id = UUID.randomUUID().toString()
        val file = File(filesDir, "audio/$id.m4a")
        check(file.parentFile?.let { it.isDirectory || it.mkdirs() } == true)
        val capture = if (Build.VERSION.SDK_INT >= 31) MediaRecorder(this) else MediaRecorder()
        recorder = capture
        try {
            capture.setAudioSource(MediaRecorder.AudioSource.MIC)
            capture.setOutputFormat(MediaRecorder.OutputFormat.MPEG_4)
            capture.setAudioEncoder(MediaRecorder.AudioEncoder.AAC)
            capture.setOutputFile(file.absolutePath)
            capture.setOnErrorListener { _, _, _ -> finishRecording() }
            capture.prepare()
            capture.start()
        } catch (failure: Exception) {
            recorder = null
            capture.release()
            file.delete()
            throw failure
        }
        val session = Recording(
            AudioClipEntity(id, notebook, file.absolutePath, System.currentTimeMillis(), 0L),
            SystemClock.elapsedRealtime(),
        )
        active = session
        app.audioScope.launch {
            try {
                app.repository.saveAudio(session.clip)
                if (active == session && !stopping) current.value = session
            } catch (_: Exception) {
                error.value = "Couldn't save the recording."
                if (active == session) finishRecording()
            }
        }
    }

    private fun finishRecording() {
        if (stopping) return
        stopping = true
        val session = active
        active = null
        current.value = null
        val capture = recorder
        recorder = null
        val valid = try {
            capture?.stop()
            capture != null
        } catch (_: RuntimeException) {
            false
        } finally {
            capture?.release()
        }
        if (session != null) {
            val duration = (SystemClock.elapsedRealtime() - session.startedElapsed).coerceAtLeast(1L)
            app.audioScope.launch {
                try {
                    if (valid) app.repository.saveAudio(session.clip.copy(durationMs = duration))
                    else {
                        app.strokeAutosave.awaitFlushed()
                        app.repository.deleteAudio(session.clip)
                        withContext(Dispatchers.IO) { File(session.clip.filePath).delete() }
                        error.value = "The recording was interrupted before audio could be saved."
                    }
                } catch (_: Exception) {
                    error.value = "Couldn't finalize the recording."
                } finally {
                    stopForeground(STOP_FOREGROUND_REMOVE)
                    stopSelf()
                }
            }
        } else {
            stopForeground(STOP_FOREGROUND_REMOVE)
            stopSelf()
        }
    }

    override fun onDestroy() {
        finishRecording()
        super.onDestroy()
    }

    private fun notification(): Notification {
        val manager = getSystemService(NotificationManager::class.java)
        manager.createNotificationChannel(NotificationChannel(CHANNEL, "Recording", NotificationManager.IMPORTANCE_LOW))
        val stop = PendingIntent.getService(this, 0, Intent(this, javaClass).setAction(ACTION_STOP), PendingIntent.FLAG_IMMUTABLE)
        val open = PendingIntent.getActivity(this, 0, Intent(this, MainActivity::class.java), PendingIntent.FLAG_IMMUTABLE)
        return Notification.Builder(this, CHANNEL)
            .setSmallIcon(android.R.drawable.ic_btn_speak_now)
            .setContentTitle("LocalNote is recording")
            .setContentIntent(open)
            .setOngoing(true)
            .addAction(Notification.Action.Builder(null, "Stop", stop).build())
            .build()
    }

    companion object {
        private const val CHANNEL = "note_recording"
        private const val EXTRA_NOTEBOOK = "notebook"
        private const val ACTION_STOP = "com.localnote.app.STOP_RECORDING"
        private val current = MutableStateFlow<Recording?>(null)
        val recording = current.asStateFlow()
        val error = MutableStateFlow<String?>(null)

        fun start(context: Context, notebook: String) {
            error.value = null
            ContextCompat.startForegroundService(
                context, Intent(context, RecordingService::class.java).putExtra(EXTRA_NOTEBOOK, notebook),
            )
        }

        fun stop(context: Context) {
            context.startService(Intent(context, RecordingService::class.java).setAction(ACTION_STOP))
        }
    }
}
