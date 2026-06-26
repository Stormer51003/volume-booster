package com.stormer.volumebooster

import android.app.*
import android.content.Context
import android.content.Intent
import android.os.Build
import android.os.IBinder
import androidx.core.app.NotificationCompat

/**
 * Foreground service that owns the AudioEngine so the boost keeps working
 * when the app is in the background or closed. Settings are read from
 * SharedPreferences and re-applied whenever the service (re)starts.
 */
class BoosterService : Service() {

    companion object {
        const val CHANNEL_ID = "booster_channel"
        const val NOTIF_ID = 4201
        const val ACTION_START = "com.stormer.volumebooster.START"
        const val ACTION_STOP = "com.stormer.volumebooster.STOP"
        const val ACTION_REFRESH = "com.stormer.volumebooster.REFRESH"

        @Volatile var running = false
            private set

        fun start(ctx: Context) {
            val i = Intent(ctx, BoosterService::class.java).setAction(ACTION_START)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) ctx.startForegroundService(i)
            else ctx.startService(i)
        }
        fun stop(ctx: Context) {
            ctx.startService(Intent(ctx, BoosterService::class.java).setAction(ACTION_STOP))
        }
        fun refresh(ctx: Context) {
            if (running) ctx.startService(Intent(ctx, BoosterService::class.java).setAction(ACTION_REFRESH))
        }
    }

    private val engine = AudioEngine()

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            ACTION_STOP -> {
                stopBoost()
                return START_NOT_STICKY
            }
            ACTION_REFRESH -> {
                applySettings()
                return START_STICKY
            }
            else -> {
                startBoost()
                return START_STICKY
            }
        }
    }

    private fun startBoost() {
        createChannel()
        startForeground(NOTIF_ID, buildNotification())
        if (!engine.initialized) engine.init()
        applySettings()
        running = true
    }

    private fun stopBoost() {
        engine.release()
        running = false
        stopForeground(STOP_FOREGROUND_REMOVE)
        stopSelf()
    }

    private fun applySettings() {
        val p = Prefs(this)
        if (!engine.initialized) engine.init()
        engine.setBoost(p.boost)
        engine.setBass(p.bass)
        engine.setVirtualizer(p.virtualizer)
        engine.setReverb(p.reverb)
        if (p.eqPresetActive) {
            EqPreset.entries[p.eqPreset].percents.forEachIndexed { i, pct ->
                engine.setEqBandPercent(i, pct)
            }
        } else {
            p.eqBands.forEachIndexed { i, pct -> engine.setEqBandPercent(i, pct) }
        }
    }

    override fun onDestroy() {
        super.onDestroy()
        engine.release()
        running = false
    }

    private fun createChannel() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val mgr = getSystemService(NotificationManager::class.java)
            if (mgr.getNotificationChannel(CHANNEL_ID) == null) {
                val ch = NotificationChannel(
                    CHANNEL_ID, "Volume Booster",
                    NotificationManager.IMPORTANCE_LOW
                ).apply { description = "Keeps the booster active in the background" }
                mgr.createNotificationChannel(ch)
            }
        }
    }

    private fun buildNotification(): Notification {
        val openIntent = PendingIntent.getActivity(
            this, 0, Intent(this, MainActivity::class.java),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )
        val stopIntent = PendingIntent.getService(
            this, 1, Intent(this, BoosterService::class.java).setAction(ACTION_STOP),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )
        return NotificationCompat.Builder(this, CHANNEL_ID)
            .setContentTitle("Volume Booster active")
            .setContentText("Boosting system audio")
            .setSmallIcon(R.drawable.ic_boost)
            .setOngoing(true)
            .setContentIntent(openIntent)
            .addAction(0, "Turn off", stopIntent)
            .setPriority(NotificationCompat.PRIORITY_LOW)
            .build()
    }
}
