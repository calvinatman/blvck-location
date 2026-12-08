package com.blvck.location

import android.Manifest
import android.app.Activity
import android.app.AppOpsManager
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.Process
import android.provider.Settings
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.Crossfade
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLifecycleOwner
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import androidx.core.view.WindowCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import org.osmdroid.config.Configuration
import java.io.File

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        WindowCompat.setDecorFitsSystemWindows(window, false)
        if (Build.VERSION.SDK_INT >= 29) {
            window.isNavigationBarContrastEnforced = false
            window.isStatusBarContrastEnforced = false
        }
        Configuration.getInstance().apply {
            load(applicationContext, getSharedPreferences("osm", MODE_PRIVATE))
            userAgentValue = packageName
            osmdroidBasePath = File(cacheDir, "osm")
            osmdroidTileCache = File(cacheDir, "osm/tiles")
        }
        setContent { App() }
    }
}

// ---------------------------------------------------------------- permission helpers
fun hasLoc(c: Context) =
    ContextCompat.checkSelfPermission(c, Manifest.permission.ACCESS_FINE_LOCATION) == PackageManager.PERMISSION_GRANTED

fun hasNotif(c: Context) =
    Build.VERSION.SDK_INT < 33 ||
        ContextCompat.checkSelfPermission(c, Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED

fun isMockApp(c: Context): Boolean = try {
    val ops = c.getSystemService(Context.APP_OPS_SERVICE) as AppOpsManager
    val mode = if (Build.VERSION.SDK_INT >= 29)
        ops.unsafeCheckOpNoThrow("android:mock_location", Process.myUid(), c.packageName)
    else
        @Suppress("DEPRECATION") ops.checkOpNoThrow("android:mock_location", Process.myUid(), c.packageName)
    mode == AppOpsManager.MODE_ALLOWED
} catch (e: Exception) {
    true
}

fun openDev(c: Context) {
    try {
        c.startActivity(Intent(Settings.ACTION_APPLICATION_DEVELOPMENT_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
    } catch (e: Exception) {
        try {
            c.startActivity(Intent(Settings.ACTION_DEVICE_INFO_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        } catch (_: Exception) {}
    }
}

fun openAppSettings(c: Context) {
    try {
        c.startActivity(
            Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:" + c.packageName))
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        )
    } catch (_: Exception) {}
}

// ---------------------------------------------------------------- root
@Composable
fun App() {
    val ctx = LocalContext.current
    val prefs = remember { ctx.getSharedPreferences("blvck", Context.MODE_PRIVATE) }
    var dark by remember { mutableStateOf(prefs.getBoolean("dark", true)) }
    val p = rememberPal(dark)

    val view = LocalView.current
    SideEffect {
        val w = (view.context as Activity).window
        val c = WindowCompat.getInsetsController(w, view)
        c.isAppearanceLightStatusBars = !dark
        c.isAppearanceLightNavigationBars = !dark
    }

    var tick by remember { mutableIntStateOf(0) }
    var asked by remember { mutableStateOf(false) }
    val owner = LocalLifecycleOwner.current
    DisposableEffect(owner) {
        val o = LifecycleEventObserver { _, e -> if (e == Lifecycle.Event.ON_RESUME) tick++ }
        owner.lifecycle.addObserver(o)
        onDispose { owner.lifecycle.removeObserver(o) }
    }

    val launcher = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { tick++ }

    val locOk = remember(tick) { hasLoc(ctx) }
    val notifOk = remember(tick) { hasNotif(ctx) }
    val mockOk = remember(tick) { isMockApp(ctx) }
    val ready = locOk && notifOk && mockOk

    Box(Modifier.fillMaxSize().background(p.bg)) {
        Crossfade(ready, animationSpec = tween(700), label = "root") { ok ->
            if (ok) {
                MapScreen(
                    p,
                    onToggleTheme = {
                        dark = !dark
                        prefs.edit().putBoolean("dark", dark).apply()
                    },
                    onDev = { openDev(ctx) }
                )
            } else {
                Gate(
                    p, locOk, notifOk, mockOk, asked,
                    onAllow = {
                        if (asked) openAppSettings(ctx)
                        else {
                            asked = true
                            val perms = mutableListOf(
                                Manifest.permission.ACCESS_FINE_LOCATION,
                                Manifest.permission.ACCESS_COARSE_LOCATION
                            )
                            if (Build.VERSION.SDK_INT >= 33) perms.add(Manifest.permission.POST_NOTIFICATIONS)
                            launcher.launch(perms.toTypedArray())
                        }
                    },
                    onDev = { openDev(ctx) }
                )
            }
        }
    }
}

@Composable
fun Gate(
    p: Pal, locOk: Boolean, notifOk: Boolean, mockOk: Boolean, asked: Boolean,
    onAllow: () -> Unit, onDev: () -> Unit
) {
    Box(Modifier.fillMaxSize()) {
        Ambient(p)
        Column(
            Modifier.fillMaxSize().systemBarsPadding().padding(horizontal = 26.dp, vertical = 20.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Spacer(Modifier.weight(1f))
            Mark(p.ink, 130.dp)
            Spacer(Modifier.height(22.dp))
            AnimTitle("BLVCK", p.ink, 46, 6)
            AnimTitle("LOCATION", p.ink, 18, 10)
            Spacer(Modifier.weight(1f))

            Reveal(500) { PermRow(p, "Location", "Feeds the fake GPS to the system", locOk) }
            Reveal(650) { PermRow(p, "Notifications", "Live status with a STOP button", notifOk) }
            Reveal(800) { PermRow(p, "Mock location app", "Developer options → select BLVCK LOCATION", mockOk) }
            Spacer(Modifier.height(20.dp))
            Reveal(950) {
                if (!locOk || !notifOk) {
                    BigButton(p, if (asked) "OPEN APP SETTINGS" else "ALLOW PERMISSIONS", true, Modifier.fillMaxWidth(), onAllow)
                } else {
                    BigButton(p, "SET MOCK LOCATION APP", true, Modifier.fillMaxWidth(), onDev)
                }
            }
            Spacer(Modifier.height(14.dp))
            if (locOk && notifOk && !mockOk) {
                Text(
                    "Developer options off hai? Settings → About phone → Build number 7 baar tap karo, phir Developer options → Select mock location app → BLVCK LOCATION.",
                    color = p.sub, fontSize = 12.sp, textAlign = TextAlign.Center
                )
            }
        }
    }
}
