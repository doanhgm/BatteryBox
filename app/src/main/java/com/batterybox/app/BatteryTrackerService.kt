package com.batterybox.app

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import kotlin.math.abs
import kotlin.math.max

class BatteryTrackerService : Service() {

    private val handler = Handler(Looper.getMainLooper())
    private var lastSampleMs: Long = 0L

    private val pollRunnable = object : Runnable {
        override fun run() {
            sampleOnce()
            handler.postDelayed(this, SAMPLE_INTERVAL_MS)
        }
    }

    override fun onCreate() {
        super.onCreate()
        isRunning = true
        createNotificationChannel()
        val notif = buildNotification("Đang khởi tạo bộ đo BatteryBox...")
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            startForeground(NOTIF_ID, notif, ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE)
        } else {
            startForeground(NOTIF_ID, notif)
        }
        lastSampleMs = System.currentTimeMillis()
        handler.post(pollRunnable)
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            ACTION_STOP -> {
                finalizeSessionIfValid(forceMinDelta = 10)
                stopSelf()
                return START_NOT_STICKY
            }
            ACTION_RESET_SESSION -> {
                val snap = BatteryReader.readSnapshot(this)
                activeSession = if (snap.isCharging || snap.isPlugged) {
                    newSessionFrom(snap)
                } else {
                    null
                }
            }
            ACTION_SAVE_SESSION -> {
                finalizeSessionIfValid(forceMinDelta = 5)
            }
        }
        return START_STICKY
    }

    override fun onDestroy() {
        handler.removeCallbacks(pollRunnable)
        isRunning = false
        super.onDestroy()
    }

    override fun onBind(intent: Intent?): IBinder? = null

    private fun sampleOnce() {
        val now = System.currentTimeMillis()
        val dtSec = ((now - lastSampleMs).coerceIn(500L, 10_000L)) / 1000.0
        lastSampleMs = now

        val snap = BatteryReader.readSnapshot(this)
        latestSnapshot = snap

        val session = activeSession
        if (snap.isCharging) {
            if (session == null) {
                activeSession = newSessionFrom(snap)
            } else {
                session.endLevel = snap.level
                if (snap.chargeCounterMah > 0.0) {
                    session.endChargeCounterMah = snap.chargeCounterMah
                }
                session.maxTempC = max(session.maxTempC, snap.tempC)
                session.sampleCount += 1

                val absMa = abs(snap.currentMa)
                if (absMa in 15.0..15_000.0) {
                    session.integratedMah += absMa * (dtSec / 3600.0)
                }
            }
        } else if (session != null) {
            // Đã đầy hoặc rút cáp -> chốt phiên đo nếu biến thiên >= 10%
            if (snap.level > session.endLevel) {
                session.endLevel = snap.level
            }
            if (snap.chargeCounterMah > 0.0) {
                session.endChargeCounterMah = snap.chargeCounterMah
            }
            finalizeSessionIfValid(forceMinDelta = 10)
            activeSession = null
        }

        updateNotification(snap)
    }

    private fun newSessionFrom(snap: BatterySnapshot): ActiveChargeSession = ActiveChargeSession(
        startTimeMs = snap.timestampMs,
        startLevel = snap.level,
        endLevel = snap.level,
        startChargeCounterMah = snap.chargeCounterMah,
        endChargeCounterMah = snap.chargeCounterMah,
        integratedMah = 0.0,
        maxTempC = snap.tempC,
        sampleCount = 1
    )

    private fun finalizeSessionIfValid(forceMinDelta: Int) {
        val session = activeSession ?: return
        if (session.deltaPercent < forceMinDelta) return
        val estFull = session.estimatedFullMah() ?: return
        val (mah, method) = session.bestMeasuredMah()
        val design = BatteryStore.getDesignCapacityMah(this)

        val record = ChargeHistoryRecord(
            timestampMs = System.currentTimeMillis(),
            startLevel = session.startLevel,
            endLevel = session.endLevel,
            measuredMah = mah,
            estimatedFullMah = estFull,
            designMah = design,
            method = method,
            maxTempC = session.maxTempC,
            reliable = session.isReliable()
        )
        BatteryStore.addRecord(this, record)
    }

    private fun createNotificationChannel() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val nm = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
            val ch = NotificationChannel(
                CHANNEL_ID,
                "Theo dõi pin BatteryBox",
                NotificationManager.IMPORTANCE_LOW
            )
            ch.description = "Đo dung lượng nạp thực tế và độ chai pin theo chu kỳ sạc"
            nm.createNotificationChannel(ch)
        }
    }

    private fun updateNotification(snap: BatterySnapshot) {
        val session = activeSession
        val text = if (session != null) {
            val (mah, _) = session.bestMeasuredMah()
            "Pin ${snap.level}% • ${"%.0f".format(abs(snap.currentMa))} mA • Phiên +${session.deltaPercent}% (${"%.0f".format(mah)} mAh)"
        } else {
            "Pin ${snap.level}% • ${"%.2f".format(snap.voltageV)} V • ${"%.1f".format(snap.tempC)}°C (${snap.statusLabel()})"
        }
        val nm = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        nm.notify(NOTIF_ID, buildNotification(text))
    }

    private fun buildNotification(content: String): Notification {
        val openIntent = Intent(this, MainActivity::class.java)
        val piFlags = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        } else {
            PendingIntent.FLAG_UPDATE_CURRENT
        }
        val pendingIntent = PendingIntent.getActivity(this, 0, openIntent, piFlags)

        val builder = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            Notification.Builder(this, CHANNEL_ID)
        } else {
            @Suppress("DEPRECATION")
            Notification.Builder(this)
        }

        return builder
            .setContentTitle("BatteryBox đang theo dõi")
            .setContentText(content)
            .setSmallIcon(R.drawable.ic_batterybox_notif)
            .setContentIntent(pendingIntent)
            .setOngoing(true)
            .build()
    }

    companion object {
        private const val CHANNEL_ID = "batterybox_monitor"
        private const val NOTIF_ID = 7080
        private const val SAMPLE_INTERVAL_MS = 2000L

        const val ACTION_START = "com.batterybox.ACTION_START"
        const val ACTION_STOP = "com.batterybox.ACTION_STOP"
        const val ACTION_RESET_SESSION = "com.batterybox.ACTION_RESET_SESSION"
        const val ACTION_SAVE_SESSION = "com.batterybox.ACTION_SAVE_SESSION"

        @Volatile
        var isRunning: Boolean = false

        @Volatile
        var latestSnapshot: BatterySnapshot = BatterySnapshot()

        @Volatile
        var activeSession: ActiveChargeSession? = null

        fun start(context: Context) {
            val intent = Intent(context, BatteryTrackerService::class.java).setAction(ACTION_START)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                context.startForegroundService(intent)
            } else {
                context.startService(intent)
            }
        }

        fun sendAction(context: Context, action: String) {
            val intent = Intent(context, BatteryTrackerService::class.java).setAction(action)
            context.startService(intent)
        }
    }
}
