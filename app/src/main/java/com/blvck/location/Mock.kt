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
import com.google.android.gms.location.FusedLocationProviderClient
import com.google.android.gms.location.LocationServices
import kotlinx.coroutines.flow.MutableStateFlow
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import java.util.Locale

object MockState {
    val running = MutableStateFlow(false)
    val error = MutableStateFlow<String?>(null)
}

data class PlaceName(val full: String, val short: String)

private val nameCache = HashMap<String, PlaceName>()

/** Blocking reverse geocode (Nominatim). Call from a background thread only. */
fun reverseNameBlocking(lat: Double, lon: Double): PlaceName? {
    val key = String.format(Locale.US, "%.4f,%.4f", lat, lon)
    synchronized(nameCache) { nameCache[key]?.let { return it } }
    return try {
        val url = URL(
            "https://nominatim.openstreetmap.org/reverse?format=jsonv2&addressdetails=1&zoom=17&lat=" +
                String.format(Locale.US, "%.6f", lat) + "&lon=" + String.format(Locale.US, "%.6f", lon)
        )
        val c = url.openConnection() as HttpURLConnection
        c.setRequestProperty("User-Agent", "BLVCKLocation/1.0 (Android)")
        c.setRequestProperty("Accept-Language", "en")
        c.connectTimeout = 8000
        c.readTimeout = 8000
        val o = JSONObject(c.inputStream.bufferedReader().use { it.readText() })
        if (o.has("error")) return null
        val full = o.optString("display_name")
        if (full.isEmpty()) return null
        val a = o.optJSONObject("address")
        fun g(vararg keys: String): String? {
            for (k in keys) {
                val v = a?.optString(k, "") ?: ""
                if (v.isNotEmpty()) return v
            }
            return null
        }
        val first = o.optString("name", "").ifEmpty { g("road", "neighbourhood", "suburb") ?: "" }
        val city = g("city", "town", "village", "municipality", "county", "state_district")
        val state = g("state")
        val country = g("country")
        val short = listOfNotNull(first.ifEmpty { null }, city, state, country).distinct().joinToString(", ")
        val res = PlaceName(full, short.ifEmpty { full })
        synchronized(nameCache) { nameCache[key] = res }
        res
    } catch (e: Exception) {
        null
    }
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
    private var place: String? = null
    private var gen = 0
    private var fused: FusedLocationProviderClient? = null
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
        place = null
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
        fetchPlace()
        return START_NOT_STICKY
    }

    private fun fetchPlace() {
        val g = ++gen
        val la = lat
        val lo = lon
        Thread {
            val n = reverseNameBlocking(la, lo)
            handler.post {
                if (g == gen && live) {
                    place = n?.short ?: "Unnamed place"
                    getSystemService(NotificationManager::class.java).notify(NID, buildNotification())
                }
            }
        }.start()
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
        val name = place ?: "Locating place..."

        val small = RemoteViews(packageName, R.layout.notif_live)
        small.setTextViewText(R.id.n_place, name)
        small.setTextViewText(R.id.n_coords, coords)
        small.setViewVisibility(R.id.n_sub, android.view.View.GONE)
        small.setViewVisibility(R.id.n_head, android.view.View.GONE)

        val big = RemoteViews(packageName, R.layout.notif_live)
        big.setTextViewText(R.id.n_place, name)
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
            .setContentTitle(name)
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
        val ok = try {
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
        if (ok) {
            // WhatsApp / Google Maps use Google's Fused provider, so mock that too
            try {
                val f = LocationServices.getFusedLocationProviderClient(this)
                f.setMockMode(true)
                fused = f
            } catch (_: Exception) {
                fused = null
            }
        }
        return ok
    }

    private fun mk(provider: String): Location {
        val l = Location(provider)
        l.latitude = lat
        l.longitude = lon
        l.altitude = 10.0
        l.accuracy = 3f
        l.speed = 0f
        l.time = System.currentTimeMillis()
        l.elapsedRealtimeNanos = SystemClock.elapsedRealtimeNanos()
        return l
    }

    private fun push() {
        val lm = getSystemService(Context.LOCATION_SERVICE) as LocationManager
        for (p in providers) {
            try { lm.setTestProviderLocation(p, mk(p)) } catch (_: Exception) {}
        }
        try { fused?.setMockLocation(mk(LocationManager.GPS_PROVIDER)) } catch (_: Exception) {}
    }

    private fun cleanup() {
        if (live) {
            val lm = getSystemService(Context.LOCATION_SERVICE) as LocationManager
            for (p in providers) {
                try { lm.setTestProviderEnabled(p, false) } catch (_: Exception) {}
                try { lm.removeTestProvider(p) } catch (_: Exception) {}
            }
            try { fused?.setMockMode(false) } catch (_: Exception) {}
            fused = null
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
