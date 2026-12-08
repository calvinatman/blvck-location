package com.blvck.location

import android.content.Context
import android.graphics.ColorMatrix
import android.graphics.ColorMatrixColorFilter
import android.graphics.drawable.Drawable
import android.graphics.drawable.GradientDrawable
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalLifecycleOwner
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.osmdroid.events.MapEventsReceiver
import org.osmdroid.tileprovider.tilesource.TileSourceFactory
import org.osmdroid.util.GeoPoint
import org.osmdroid.views.CustomZoomButtonsController
import org.osmdroid.views.MapView
import org.osmdroid.views.overlay.MapEventsOverlay
import org.osmdroid.views.overlay.Marker
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder
import java.util.Locale

data class Place(val name: String, val lat: Double, val lon: Double)
class FocusReq(val id: Int, val pt: GeoPoint)
class MapHolder {
    var dark: Boolean? = null
    var marker: Marker? = null
    var focusId = -1
}

suspend fun searchPlaces(q: String): List<Place>? = withContext(Dispatchers.IO) {
    try {
        val url = URL("https://nominatim.openstreetmap.org/search?format=json&limit=6&q=" + URLEncoder.encode(q, "UTF-8"))
        val c = url.openConnection() as HttpURLConnection
        c.setRequestProperty("User-Agent", "BLVCKLocation/1.0 (Android)")
        c.connectTimeout = 8000
        c.readTimeout = 8000
        val txt = c.inputStream.bufferedReader().use { it.readText() }
        val arr = JSONArray(txt)
        List(arr.length()) { i ->
            val o = arr.getJSONObject(i)
            Place(o.getString("display_name"), o.getString("lat").toDouble(), o.getString("lon").toDouble())
        }
    } catch (e: Exception) {
        null
    }
}

private fun dotIcon(ctx: Context, dark: Boolean): Drawable {
    val d = ctx.resources.displayMetrics.density
    val px = (28 * d).toInt()
    val g = GradientDrawable()
    g.shape = GradientDrawable.OVAL
    g.setColor(if (dark) android.graphics.Color.WHITE else android.graphics.Color.BLACK)
    g.setStroke((4 * d).toInt(), if (dark) android.graphics.Color.BLACK else android.graphics.Color.WHITE)
    g.setSize(px, px)
    return g
}

private fun tileFilter(dark: Boolean): ColorMatrixColorFilter {
    val cm = ColorMatrix()
    cm.setSaturation(0f)
    if (dark) {
        cm.postConcat(
            ColorMatrix(
                floatArrayOf(
                    -1f, 0f, 0f, 0f, 255f,
                    0f, -1f, 0f, 0f, 255f,
                    0f, 0f, -1f, 0f, 255f,
                    0f, 0f, 0f, 1f, 0f
                )
            )
        )
    }
    return ColorMatrixColorFilter(cm)
}

@Composable
fun WorldMap(dark: Boolean, point: GeoPoint?, focus: FocusReq?, onTap: (GeoPoint) -> Unit, modifier: Modifier) {
    val ctx = LocalContext.current
    val owner = LocalLifecycleOwner.current
    val tap by rememberUpdatedState(onTap)
    val holder = remember { MapHolder() }
    val mv = remember {
        MapView(ctx).apply {
            setTileSource(TileSourceFactory.MAPNIK)
            setMultiTouchControls(true)
            isTilesScaledToDpi = true
            zoomController.setVisibility(CustomZoomButtonsController.Visibility.NEVER)
            minZoomLevel = 2.5
            maxZoomLevel = 19.0
            isHorizontalMapRepetitionEnabled = false
            isVerticalMapRepetitionEnabled = false
            val ts = MapView.getTileSystem()
            setScrollableAreaLimitLatitude(ts.maxLatitude, ts.minLatitude, 0)
            controller.setZoom(3.0)
            controller.setCenter(GeoPoint(20.0, 20.0))
            overlays.add(MapEventsOverlay(object : MapEventsReceiver {
                override fun singleTapConfirmedHelper(p: GeoPoint?): Boolean {
                    if (p != null) tap(GeoPoint(p.latitude, p.longitude))
                    return true
                }
                override fun longPressHelper(p: GeoPoint?): Boolean = false
            }))
        }
    }

    DisposableEffect(owner) {
        val obs = LifecycleEventObserver { _, e ->
            if (e == Lifecycle.Event.ON_RESUME) mv.onResume()
            if (e == Lifecycle.Event.ON_PAUSE) mv.onPause()
        }
        owner.lifecycle.addObserver(obs)
        onDispose {
            owner.lifecycle.removeObserver(obs)
            mv.onDetach()
        }
    }

    AndroidView(
        factory = { mv },
        modifier = modifier,
        update = { v ->
            if (holder.dark != dark) {
                v.overlayManager.tilesOverlay.setColorFilter(tileFilter(dark))
                val bgc = android.graphics.Color.parseColor(if (dark) "#0A0A0A" else "#EDEDED")
                v.overlayManager.tilesOverlay.setLoadingBackgroundColor(bgc)
                v.overlayManager.tilesOverlay.setLoadingLineColor(bgc)
                holder.dark = dark
            }
            holder.marker?.let { v.overlays.remove(it) }
            holder.marker = null
            if (point != null) {
                val m = Marker(v)
                m.position = point
                m.setAnchor(Marker.ANCHOR_CENTER, Marker.ANCHOR_CENTER)
                m.icon = dotIcon(ctx, dark)
                m.setOnMarkerClickListener { _, _ -> true }
                v.overlays.add(m)
                holder.marker = m
            }
            if (focus != null && focus.id != holder.focusId) {
                holder.focusId = focus.id
                v.controller.animateTo(focus.pt, 12.0, 1400L)
            }
            v.invalidate()
        }
    )
}

@Composable
fun MapScreen(p: Pal, onToggleTheme: () -> Unit, onDev: () -> Unit) {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    val focus = LocalFocusManager.current
    val running by MockState.running.collectAsState()
    val err by MockState.error.collectAsState()

    var sel by remember { mutableStateOf<GeoPoint?>(null) }
    var selName by remember { mutableStateOf<String?>(null) }
    var fly by remember { mutableStateOf<FocusReq?>(null) }
    var q by remember { mutableStateOf("") }
    var results by remember { mutableStateOf<List<Place>>(emptyList()) }
    var busy by remember { mutableStateOf(false) }
    var note by remember { mutableStateOf<String?>(null) }

    fun pick(pt: GeoPoint, name: String?) {
        val fixed = GeoPoint(pt.latitude.coerceIn(-85.0, 85.0), pt.longitude.coerceIn(-180.0, 180.0))
        sel = fixed
        selName = name
        if (running) applyMock(ctx, fixed.latitude, fixed.longitude)
        if (name == null) {
            scope.launch {
                val n = withContext(Dispatchers.IO) { reverseNameBlocking(fixed.latitude, fixed.longitude) }
                if (sel === fixed) selName = n?.full ?: "Unnamed place"
            }
        }
    }

    fun doSearch() {
        if (q.isBlank() || busy) return
        focus.clearFocus()
        busy = true
        note = null
        scope.launch {
            val r = searchPlaces(q.trim())
            busy = false
            if (r == null) note = "No connection. Internet check karo."
            else if (r.isEmpty()) note = "No results found."
            results = r ?: emptyList()
        }
    }

    Box(Modifier.fillMaxSize()) {
        WorldMap(
            dark = p.dark,
            point = sel,
            focus = fly,
            onTap = {
                focus.clearFocus()
                results = emptyList()
                note = null
                pick(it, null)
            },
            modifier = Modifier.fillMaxSize()
        )

        // ---------------------------------------------------- top: search + theme
        Column(Modifier.align(Alignment.TopCenter).statusBarsPadding().padding(14.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Row(
                    Modifier
                        .weight(1f)
                        .height(54.dp)
                        .clip(RoundedCornerShape(27.dp))
                        .background(p.card.copy(alpha = 0.94f))
                        .border(1.dp, p.line, RoundedCornerShape(27.dp))
                        .padding(horizontal = 18.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Box(Modifier.weight(1f)) {
                        if (q.isEmpty()) Text("Search any place…", color = p.sub, fontSize = 15.sp)
                        BasicTextField(
                            value = q,
                            onValueChange = { q = it },
                            modifier = Modifier.fillMaxWidth(),
                            singleLine = true,
                            textStyle = TextStyle(color = p.ink, fontSize = 15.sp),
                            cursorBrush = SolidColor(p.ink),
                            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                            keyboardActions = KeyboardActions(onSearch = { doSearch() })
                        )
                    }
                    if (busy) {
                        CircularProgressIndicator(Modifier.size(18.dp), color = p.ink, strokeWidth = 2.dp)
                    } else if (q.isNotEmpty()) {
                        Text("✕", color = p.sub, fontSize = 16.sp,
                            modifier = Modifier.bounce { q = ""; results = emptyList(); note = null }.padding(6.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("GO", color = p.ink, fontSize = 13.sp, fontWeight = FontWeight.Black, letterSpacing = 2.sp,
                            modifier = Modifier.bounce { doSearch() }.padding(6.dp))
                    }
                }
                Spacer(Modifier.width(10.dp))
                ThemeBtn(p, onToggleTheme)
            }

            AnimatedVisibility(results.isNotEmpty() || note != null) {
                Column(
                    Modifier
                        .padding(top = 10.dp)
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(22.dp))
                        .background(p.card.copy(alpha = 0.96f))
                        .border(1.dp, p.line, RoundedCornerShape(22.dp))
                ) {
                    note?.let { Text(it, color = p.sub, fontSize = 14.sp, modifier = Modifier.padding(18.dp)) }
                    results.forEachIndexed { i, r ->
                        if (i > 0) Box(Modifier.fillMaxWidth().height(1.dp).background(p.line))
                        Text(
                            r.name, color = p.ink, fontSize = 14.sp, maxLines = 2, overflow = TextOverflow.Ellipsis,
                            modifier = Modifier
                                .fillMaxWidth()
                                .bounce {
                                    focus.clearFocus()
                                    results = emptyList()
                                    note = null
                                    val pt = GeoPoint(r.lat, r.lon)
                                    pick(pt, r.name)
                                    fly = FocusReq((fly?.id ?: 0) + 1, pt)
                                }
                                .padding(horizontal = 18.dp, vertical = 14.dp)
                        )
                    }
                }
            }
        }

        // ---------------------------------------------------- bottom: status + start/stop
        Column(Modifier.align(Alignment.BottomCenter).navigationBarsPadding().padding(14.dp)) {
            AnimatedVisibility(err != null) {
                Column(
                    Modifier
                        .padding(bottom = 10.dp)
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(24.dp))
                        .background(p.card.copy(alpha = 0.97f))
                        .border(1.dp, p.ink, RoundedCornerShape(24.dp))
                        .padding(18.dp)
                ) {
                    Text(err ?: "", color = p.ink, fontSize = 14.sp)
                    Spacer(Modifier.height(12.dp))
                    BigButton(p, "OPEN DEVELOPER OPTIONS", true, Modifier.fillMaxWidth(), onDev)
                }
            }

            AnimatedVisibility(sel == null) {
                val t = rememberInfiniteTransition(label = "hint")
                val a by t.animateFloat(0.5f, 1f, infiniteRepeatable(tween(1200), RepeatMode.Reverse), label = "ha")
                Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
                    Text(
                        "TAP ANYWHERE ON THE MAP", color = p.ink, fontSize = 12.sp,
                        fontWeight = FontWeight.Black, letterSpacing = 3.sp,
                        modifier = Modifier
                            .alpha(a)
                            .clip(RoundedCornerShape(50))
                            .background(p.card.copy(alpha = 0.95f))
                            .border(1.dp, p.line, RoundedCornerShape(50))
                            .padding(horizontal = 22.dp, vertical = 14.dp)
                    )
                }
            }

            AnimatedVisibility(
                visible = sel != null,
                enter = slideInVertically(spring(Spring.DampingRatioMediumBouncy, Spring.StiffnessLow)) { it } + fadeIn(),
                exit = slideOutVertically { it } + fadeOut()
            ) {
                val pt = sel
                val coords = if (pt != null) String.format(Locale.US, "%.5f, %.5f", pt.latitude, pt.longitude) else ""
                Column(
                    Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(28.dp))
                        .background(p.card.copy(alpha = 0.96f))
                        .border(1.dp, p.line, RoundedCornerShape(28.dp))
                        .padding(20.dp)
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        LiveDot(p, running)
                        Spacer(Modifier.width(10.dp))
                        Text(
                            if (running) "LIVE  ·  SPOOFING" else "READY",
                            color = p.ink, fontSize = 12.sp, fontWeight = FontWeight.Black, letterSpacing = 3.sp
                        )
                    }
                    Spacer(Modifier.height(12.dp))
                    AnimatedContent(
                        targetState = selName ?: "Locating place…",
                        transitionSpec = { (slideInVertically { it } + fadeIn()) togetherWith (slideOutVertically { -it } + fadeOut()) },
                        label = "place"
                    ) { n ->
                        Text(
                            n, color = p.ink, fontSize = 17.sp, fontWeight = FontWeight.Bold,
                            maxLines = 2, overflow = TextOverflow.Ellipsis
                        )
                    }
                    AnimatedContent(
                        targetState = coords,
                        transitionSpec = { (slideInVertically { it } + fadeIn()) togetherWith (slideOutVertically { -it } + fadeOut()) },
                        label = "coords"
                    ) { c ->
                        Text(
                            c, color = p.sub, fontSize = 14.sp, fontFamily = FontFamily.Monospace,
                            modifier = Modifier.padding(top = 4.dp)
                        )
                    }
                    Spacer(Modifier.height(18.dp))
                    BigButton(p, if (running) "STOP" else "START", !running, Modifier.fillMaxWidth()) {
                        if (running) stopMock(ctx)
                        else if (pt != null) applyMock(ctx, pt.latitude, pt.longitude)
                    }
                }
            }
        }
    }
}
