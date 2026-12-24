package dev.powerfocus.reminders

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.media.AudioAttributes
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import android.util.Log
import java.util.Locale

/**
 * Foreground mediaPlayback service that speaks a strong reminder over the Android alarm audio
 * stream (`USAGE_ALARM`) and stops itself immediately when finished or cancelled.
 */
class AlarmTtsService : Service() {
    private var tts: TextToSpeech? = null
    private val mainHandler = Handler(Looper.getMainLooper())
    private val safetyStop = Runnable { stopSelf() }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.action == ACTION_STOP) {
            stopSelf()
            return START_NOT_STICKY
        }
        val text = intent?.getStringExtra(EXTRA_SCRIPT).orEmpty().trim()
        if (text.isEmpty()) {
            stopSelf()
            return START_NOT_STICKY
        }
        startForegroundSafely(text)
        mainHandler.removeCallbacks(safetyStop)
        mainHandler.postDelayed(safetyStop, 25_000L)

        tts?.shutdown()
        tts = TextToSpeech(applicationContext) { status ->
            if (status != TextToSpeech.SUCCESS) {
                Log.w(TAG, "TTS init failed: $status")
                stopSelf()
                return@TextToSpeech
            }
            val engine = tts ?: return@TextToSpeech
            val langResult = engine.setLanguage(Locale.SIMPLIFIED_CHINESE)
            if (langResult == TextToSpeech.LANG_MISSING_DATA || langResult == TextToSpeech.LANG_NOT_SUPPORTED) {
                engine.setLanguage(Locale.getDefault())
            }
            engine.setAudioAttributes(
                AudioAttributes.Builder()
                    .setUsage(AudioAttributes.USAGE_ALARM)
                    .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH)
                    .build()
            )
            engine.setOnUtteranceProgressListener(object : UtteranceProgressListener() {
                override fun onStart(utteranceId: String?) = Unit
                override fun onDone(utteranceId: String?) {
                    mainHandler.post { stopSelf() }
                }

                @Deprecated("Deprecated in Java")
                override fun onError(utteranceId: String?) {
                    mainHandler.post { stopSelf() }
                }

                override fun onError(utteranceId: String?, errorCode: Int) {
                    mainHandler.post { stopSelf() }
                }
            })
            val params = Bundle().apply {
                putFloat(TextToSpeech.Engine.KEY_PARAM_VOLUME, 1.0f)
            }
            engine.speak(text, TextToSpeech.QUEUE_FLUSH, params, UTTERANCE_ID)
        }
        return START_NOT_STICKY
    }

    private fun startForegroundSafely(script: String) {
        val manager = getSystemService(NotificationManager::class.java)
        manager?.createNotificationChannel(
            NotificationChannel(
                CHANNEL_TTS,
                "强提醒语音播报",
                NotificationManager.IMPORTANCE_LOW
            ).apply { description = "闹钟流 TTS 播报期间的短暂前台提示，播完自动消失" }
        )
        val notification = Notification.Builder(this, CHANNEL_TTS)
            .setSmallIcon(android.R.drawable.ic_lock_silent_mode_off)
            .setContentTitle("正在语音播报强提醒")
            .setContentText(script.take(80))
            .setOngoing(true)
            .build()
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            startForeground(
                NOTIFICATION_ID,
                notification,
                ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PLAYBACK
            )
        } else {
            startForeground(NOTIFICATION_ID, notification)
        }
    }

    override fun onDestroy() {
        mainHandler.removeCallbacks(safetyStop)
        runCatching {
            tts?.stop()
            tts?.shutdown()
        }
        tts = null
        super.onDestroy()
    }

    companion object {
        private const val TAG = "PowerFocusTts"
        private const val CHANNEL_TTS = "powerfocus_tts"
        private const val NOTIFICATION_ID = 9412
        private const val UTTERANCE_ID = "powerfocus_alarm_tts"
        const val ACTION_SPEAK = "dev.powerfocus.action.SPEAK_REMINDER"
        const val ACTION_STOP = "dev.powerfocus.action.STOP_TTS"
        const val EXTRA_SCRIPT = "script"

        fun speak(context: Context, script: String) {
            if (script.isBlank()) return
            val intent = Intent(context, AlarmTtsService::class.java).apply {
                action = ACTION_SPEAK
                putExtra(EXTRA_SCRIPT, script)
            }
            runCatching {
                context.startForegroundService(intent)
            }.onFailure { err ->
                Log.w(TAG, "Unable to start AlarmTtsService", err)
            }
        }

        fun stop(context: Context) {
            runCatching {
                context.stopService(Intent(context, AlarmTtsService::class.java))
            }
        }
    }
}
