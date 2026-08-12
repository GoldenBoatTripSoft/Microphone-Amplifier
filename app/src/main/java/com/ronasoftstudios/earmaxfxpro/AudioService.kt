package com.ronasoftstudios.earmaxfxpro

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.os.Build
import android.os.IBinder
import androidx.core.app.NotificationCompat
import com.ronasoftstudios.earmaxfxpro.util.Logger

/**
 * Foreground service that keeps the mic loop alive when the user leaves the screen.
 *
 * The sample declares the same thing (`com.ronasoftstudios.earmaxfxpro.AudioService` +
 * FOREGROUND_SERVICE_MICROPHONE). The service owns no audio state itself — [AudioEngine] does — it
 * exists so Android does not kill capture in the background.
 */
class AudioService : Service() {

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        // A null intent means Android restarted us on its own after the process died. There is
        // nothing to keep alive in that case — AudioEngine lives in the process that just went away,
        // so the new one has no capture loop and no Activity. Worse, re-entering startForeground with
        // type=microphone from a cold background process is exactly what Android refuses: if the user
        // revoked RECORD_AUDIO in the meantime (or we are simply not in an eligible state to start a
        // mic FGS from the background) it throws SecurityException and the app dies with no UI on
        // screen. Stop instead — the Activity restarts us when the user presses LISTEN again.
        if (intent == null) {
            Logger.w("SERVICE_RESTART_IGNORED", "reason=null_intent")
            stopSelf(startId)
            return START_NOT_STICKY
        }

        val recording = intent.getBooleanExtra(EXTRA_RECORDING, false)
        Logger.d("SERVICE_START", "recording=$recording")
        // Guarded for the same reason: startForeground with a mic type is a permission-checked call,
        // and an uncaught throw here is a crash rather than a failed feature.
        runCatching { startForeground(NOTIF_ID, buildNotification(recording)) }
            .onFailure {
                Logger.e("SERVICE_FOREGROUND_FAIL", "recording=$recording", it)
                stopSelf(startId)
            }
        return START_NOT_STICKY
    }

    override fun onDestroy() {
        super.onDestroy()
        Logger.d("SERVICE_STOP")
    }

    private fun buildNotification(recording: Boolean): Notification {
        val nm = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            nm.createNotificationChannel(
                NotificationChannel(CHANNEL, getString(R.string.notif_channel_audio), NotificationManager.IMPORTANCE_LOW)
            )
        }
        val open = PendingIntent.getActivity(
            this, 0, Intent(this, MainActivity::class.java),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )
        return NotificationCompat.Builder(this, CHANNEL)
            .setContentTitle(getString(R.string.app_name))
            .setContentText(getString(if (recording) R.string.notif_recording else R.string.notif_listening))
            .setSmallIcon(R.mipmap.ic_record)
            .setContentIntent(open)
            .setOngoing(true)
            .build()
    }

    companion object {
        private const val CHANNEL = "mic_amp_audio"
        private const val NOTIF_ID = 1001
        private const val EXTRA_RECORDING = "recording"

        fun start(context: Context, recording: Boolean) {
            val i = Intent(context, AudioService::class.java).putExtra(EXTRA_RECORDING, recording)
            context.startForegroundService(i)
        }

        fun stop(context: Context) {
            context.stopService(Intent(context, AudioService::class.java))
        }
    }
}
