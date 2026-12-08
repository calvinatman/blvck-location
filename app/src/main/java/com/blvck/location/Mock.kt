package com.blvck.location

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.location.Criteria
import android.location.Location
import android.location.LocationManager
import android.os.Build
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.os.SystemClock
import android.widget.RemoteViews
import androidx.core.app.NotificationCompat
import androidx.core.app.ServiceCompat
import androidx.core.content.ContextCompat
import kotlinx.coroutines.flow.MutableStateFlow
import java.util.Locale

object MockState {
    val running = MutableStateFlow(false)
    val error = MutableStateFlow<String?>(null)
}

fun applyMock(ctx: Context, lat: Double, lon: Double) {
    MockState.error.value = null
    val i = Intent(ctx, MockService::class.java)
        .setAction(MockService.ACTION_START)
        .putExtra("lat", lat)
        .putExtra("lon", lon)
    ContextCompat.startForegroundService(ctx, i)
}

fun stopMock(ctx: Context) {
    ctx.stopService(Intent(ctx, MockService::class.java))
}

class MockService : Service() {
    companion object {
        const val ACTION_START = "com.blvck.location.START"
        const val ACTION_STOP = "com.blvck.location.STOP"
        const val CH = "blvck_live"
        const val NID = 7
    }

    private val handler = Handler(Looper.getMainLooper())
    private var lat = 0.0
    private var lon = 0.0
    private var since = 0L
    private var live = false
    private val providers = listOf(LocationManager.GPS_PROVIDER, LocationManager.NETWORK_PROVIDER)

    private val loop = object : Runnable {
        override fun run() {
            push()
            handler.postDelayed(this, 1000)
        }
    }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent == null) {
            stopSelf()
            return START_NOT_STICKY
        }
        if (intent.action == ACTION_STOP) {
            shutdown()
            return START_NOT_STICKY
        }
        lat = intent.getDoubleExtra("lat", 0.0)
        lon = intent.getDoubleExtra("lon", 0.0)
        if (since == 0L) since = System.currentTimeMillis()

        goForeground()

        if (!live) {
            if (!setupProviders()) {
                MockState.error.value = "Developer options me BLVCK LOCATION ko 'Mock location app' select karo."
                shutdown()
                return START_NOT_STICKY
            }
            live = true
        }
        handler.removeCallbacks(loop)
        handler.post(loop)
        MockState.running.value = true
        return START_NOT_STICKY
    }

    private fun goForeground() {
        val nm = getSystemService(NotificationManager::class.java)
        val ch = NotificationChannel(CH, "BLVCK Live", NotificationManager.IMPORTANCE_LOW)
        ch.setShowBadge(false)
        nm.createNotificationChannel(ch)
        val type = if (Build.VERSION.SDK_INT >= 29) ServiceInfo.FOREGROUND_SERVICE_TYPE_LOCATION else 0
        ServiceCompat.startForeground(this, NID, buildNotification(), type)
    }

    private fun buildNotification(): Notification {
        val coords = String.format(Locale.US, "%.5f, %.5f", lat, lon)
        val small = RemoteViews(packageName, R.layout.notif_live)
        small.setTextViewText(R.id.n_coords, coords)
        small.setViewVisibility(R.id.n_sub, android.view.View.GONE)
        val big = RemoteViews(packageName, R.layout.notif_live)
        big.setTextViewText(R.id.n_coords, coords)

        val open = PendingIntent.getActivity(
            this, 0,
            Intent(this, MainActivity::class.java)
                .addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_NEW_TASK),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )
        val stop = PendingIntent.getService(
            this, 1,
            Intent(this, MockService::class.java).setAction(ACTION_STOP),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )

        return NotificationCompat.Builder(this, CH)
            .setSmallIcon(R.drawable.ic_stat)
            .setContentTitle("BLVCK LOCATION")
            .setContentText(coords)
            .setStyle(NotificationCompat.DecoratedCustomViewStyle())
            .setCustomContentView(small)
            .setCustomBigContentView(big)
            .addAction(R.drawable.ic_stat, "STOP", stop)
            .setContentIntent(open)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setShowWhen(true)
            .setWhen(since)
            .setUsesChronometer(true)
            .setColor(0xFF000000.toInt())
            .setColorized(true)
            .setCategory(NotificationCompat.CATEGORY_SERVICE)
            .setForegroundServiceBehavior(NotificationCompat.FOREGROUND_SERVICE_IMMEDIATE)
            .build()
    }

    private fun setupProviders(): Boolean {
        val lm = getSystemService(Context.LOCATION_SERVICE) as LocationManager
        return try {
            for (p in providers) {
                try { lm.removeTestProvider(p) } catch (_: Exception) {}
                lm.addTestProvider(p, false, false, false, false, true, true, true,
                    Criteria.POWER_LOW, Criteria.ACCURACY_FINE)
                lm.setTestProviderEnabled(p, true)
            }
            true
        } catch (e: Exception) {
            false
        }
    }

    private fun push() {
        val lm = getSystemService(Context.LOCATION_SERVICE) as LocationManager
        for (p in providers) {
            try {
                val l = Location(p)
                l.latitude = lat
                l.longitude = lon
                l.altitude = 10.0
                l.accuracy = 3f
                l.speed = 0f
                l.time = System.currentTimeMillis()
                l.elapsedRealtimeNanos = SystemClock.elapsedRealtimeNanos()
                lm.setTestProviderLocation(p, l)
            } catch (_: Exception) {}
        }
    }

    private fun cleanup() {
        if (live) {
            val lm = getSystemService(Context.LOCATION_SERVICE) as LocationManager
            for (p in providers) {
                try { lm.setTestProviderEnabled(p, false) } catch (_: Exception) {}
                try { lm.removeTestProvider(p) } catch (_: Exception) {}
            }
            live = false
        }
    }

    private fun shutdown() {
        handler.removeCallbacks(loop)
        cleanup()
        MockState.running.value = false
        stopForeground(STOP_FOREGROUND_REMOVE)
        stopSelf()
    }

    override fun onDestroy() {
        handler.removeCallbacks(loop)
        cleanup()
        MockState.running.value = false
        super.onDestroy()
    }
}
