package de.kruemmelmz.palpanel.ui

import android.annotation.SuppressLint
import android.graphics.BitmapFactory
import android.net.Uri
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CenterFocusStrong
import androidx.compose.material.icons.filled.ZoomOutMap
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.SmallFloatingActionButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import de.kruemmelmz.palpanel.data.MapSettings
import de.kruemmelmz.palpanel.data.PlayerInfo
import de.kruemmelmz.palpanel.data.Track
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext

private val PLAYER_COLORS = listOf(0xFF22D3EE, 0xFFF59E0B, 0xFF10B981, 0xFFF43F5E, 0xFFA78BFA, 0xFFFACC15, 0xFFFB7185, 0xFF34D399, 0xFF60A5FA, 0xFFF97316)
    .map { Color(it) }

fun playerKey(p: PlayerInfo) = p.playerId.ifBlank { p.name }

/** Gleiche Farbe wie auf der Webseite (gleicher Hash). */
fun playerColor(key: String): Color {
    var h = 0L
    for (c in key) h = (h * 31 + c.code) and 0xFFFFFFFFL
    return PLAYER_COLORS[(h % PLAYER_COLORS.size).toInt()]
}

@Composable
fun MapScreen(vm: MainViewModel) {
    val status by vm.status.collectAsState()
    val players = status?.players.orEmpty().filter { it.worldX != 0.0 || it.worldY != 0.0 }
    var settings by remember { mutableStateOf<MapSettings?>(null) }
    var image by remember { mutableStateOf<ImageBitmap?>(null) }
    var tracks by remember { mutableStateOf<Map<String, Track>>(emptyMap()) }
    var online by rememberSaveable { mutableStateOf(false) }
    var focusKey by rememberSaveable { mutableStateOf<String?>(null) }
    var minutes by rememberSaveable { mutableStateOf(30) }
    var error by remember { mutableStateOf<String?>(null) }

    LaunchedEffect(Unit) {
        runCatching { vm.api.mapSettings() }.onSuccess { settings = it }.onFailure { error = it.message }
        runCatching { vm.api.mapImage() }.onSuccess { bytes ->
            image = bytes?.let { b -> withContext(Dispatchers.Default) { BitmapFactory.decodeByteArray(b, 0, b.size)?.asImageBitmap() } }
        }
    }
    LaunchedEffect(minutes) {
        while (true) {
            runCatching { vm.api.mapTracks(minutes) }.onSuccess { tracks = it }
            delay(8000)
        }
    }
    val focus = players.firstOrNull { playerKey(it) == focusKey }

    Column(Modifier.fillMaxSize()) {
        Column(Modifier.padding(horizontal = 12.dp, vertical = 8.dp)) {
            SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth()) {
                SegmentedButton(!online, { online = false }, SegmentedButtonDefaults.itemShape(0, 2)) { Text("Live (Spieler)") }
                SegmentedButton(online, { online = true }, SegmentedButtonDefaults.itemShape(1, 2),
                    enabled = !settings?.embedUrl.isNullOrBlank()) { Text("Online-Karte") }
            }
            Row(Modifier.horizontalScroll(rememberScrollState()).padding(top = 6.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                FilterChip(selected = focusKey == null, onClick = { focusKey = null }, label = { Text("Alle (${players.size})") })
                players.forEach { p ->
                    val k = playerKey(p)
                    FilterChip(
                        selected = focusKey == k, onClick = { focusKey = k },
                        leadingIcon = { Box(Modifier.size(10.dp).clip(CircleShape).background(playerColor(k))) },
                        label = { Text(p.name) },
                    )
                }
                if (!online) listOf(10, 30, 60, 180).forEach { m ->
                    FilterChip(selected = minutes == m, onClick = { minutes = m },
                        label = { Text(if (m < 60) "Spur $m min" else "Spur ${m / 60} h") })
                }
            }
        }
        error?.let { Text(it, color = MaterialTheme.colorScheme.error, modifier = Modifier.padding(12.dp)) }
        val s = settings ?: return@Column
        Box(Modifier.weight(1f).fillMaxWidth()) {
            if (online && !s.embedUrl.isNullOrBlank()) {
                OnlineMap(s, focus)
            } else {
                LiveMap(s, image, players, tracks, focusKey) { focusKey = it }
                if (status?.isOnline != true) {
                    Text("Server ist offline.", Modifier.align(Alignment.Center), color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
        }
        focus?.let { p ->
            Text(
                "${p.name} · Lv ${p.level} · ${p.ping} ms · ${p.mapX.toInt()}, ${p.mapY.toInt()}" +
                    if (!online) " · Spur ${tracks[playerKey(p)]?.points?.size ?: 0} Punkte" else "",
                Modifier.padding(12.dp), style = MaterialTheme.typography.bodyMedium,
            )
        }
    }
}

@Composable
private fun LiveMap(
    s: MapSettings,
    image: ImageBitmap?,
    players: List<PlayerInfo>,
    tracks: Map<String, Track>,
    focusKey: String?,
    onSelect: (String?) -> Unit,
) {
    val textMeasurer = rememberTextMeasurer()
    val density = LocalDensity.current
    var scale by remember { mutableFloatStateOf(1f) }
    var offset by remember { mutableStateOf(Offset.Zero) }
    var boxSize by remember { mutableStateOf(IntSize.Zero) }
    val aspect = if (image != null) image.height.toFloat() / image.width else ((s.top - s.bottom) / (s.right - s.left)).toFloat()

    fun contentSize(): Size {
        // Ganze Karte passt in den Bereich
        val w = boxSize.width.toFloat()
        val h = boxSize.height.toFloat()
        return if (w * aspect <= h) Size(w, w * aspect) else Size(h / aspect, h)
    }
    fun toContent(x: Double, y: Double): Offset {
        val c = contentSize()
        return Offset(((x - s.left) / (s.right - s.left) * c.width).toFloat(), ((s.top - y) / (s.top - s.bottom) * c.height).toFloat())
    }
    fun toScreen(p: Offset) = Offset(p.x * scale + offset.x, p.y * scale + offset.y)

    val focus = players.firstOrNull { playerKey(it) == focusKey }
    LaunchedEffect(focusKey, focus?.mapX, focus?.mapY, boxSize) {
        if (focus != null && boxSize != IntSize.Zero) {
            scale = maxOf(scale, 3f)
            val c = toContent(focus.mapX, focus.mapY)
            offset = Offset(boxSize.width / 2f - c.x * scale, boxSize.height / 2f - c.y * scale)
        }
    }

    Box(
        Modifier.fillMaxSize().clipToBounds().background(Color(0xFF0B1220))
            .onSizeChanged { boxSize = it }
            .pointerInput(Unit) {
                detectTransformGestures { centroid, pan, zoom, _ ->
                    val newScale = (scale * zoom).coerceIn(1f, 16f)
                    val f = newScale / scale
                    offset = Offset(centroid.x - (centroid.x - offset.x) * f + pan.x, centroid.y - (centroid.y - offset.y) * f + pan.y)
                    scale = newScale
                }
            }
            .pointerInput(players, scale, offset) {
                detectTapGestures { tap ->
                    val hit = players.minByOrNull { (toScreen(toContent(it.mapX, it.mapY)) - tap).getDistance() }
                    if (hit != null && (toScreen(toContent(hit.mapX, hit.mapY)) - tap).getDistance() < 60f) onSelect(playerKey(hit))
                }
            }
    ) {
        Canvas(Modifier.fillMaxSize()) {
            val c = contentSize()
            translate(offset.x, offset.y) {
                // Karte bzw. Raster (skaliert)
                if (image != null) {
                    drawImage(image, dstOffset = androidx.compose.ui.unit.IntOffset.Zero,
                        dstSize = IntSize((c.width * scale).toInt(), (c.height * scale).toInt()))
                } else {
                    var gx = Math.ceil(s.left / 100) * 100
                    while (gx <= s.right) {
                        val x = toContent(gx, s.top).x * scale
                        drawLine(if (gx == 0.0) Color(0xFF334155) else Color(0xFF1E293B), Offset(x, 0f), Offset(x, c.height * scale), if (gx == 0.0) 3f else 1f)
                        gx += 100
                    }
                    var gy = Math.ceil(s.bottom / 100) * 100
                    while (gy <= s.top) {
                        val y = toContent(s.left, gy).y * scale
                        drawLine(if (gy == 0.0) Color(0xFF334155) else Color(0xFF1E293B), Offset(0f, y), Offset(c.width * scale, y), if (gy == 0.0) 3f else 1f)
                        gy += 100
                    }
                }
                // Spuren
                tracks.forEach { (key, t) ->
                    if (focusKey != null && key != focusKey) return@forEach
                    if (t.points.size < 2) return@forEach
                    val path = Path()
                    t.points.forEachIndexed { i, pt ->
                        val p = toContent(pt[1], pt[2]) * scale
                        if (i == 0) path.moveTo(p.x, p.y) else path.lineTo(p.x, p.y)
                    }
                    drawPath(path, playerColor(key).copy(alpha = 0.85f), style = Stroke(width = with(density) { 3.dp.toPx() }))
                }
                // Spieler
                players.forEach { p ->
                    val k = playerKey(p)
                    val pos = toContent(p.mapX, p.mapY) * scale
                    val alpha = if (focusKey != null && k != focusKey) 0.35f else 1f
                    val r = with(density) { 7.dp.toPx() }
                    drawCircle(Color.White.copy(alpha = alpha), r + 3f, pos)
                    drawCircle(playerColor(k).copy(alpha = alpha), r, pos)
                    val label = textMeasurer.measure(p.name, TextStyle(color = Color.White, fontSize = 12.sp, fontWeight = FontWeight.Bold))
                    val lp = Offset(pos.x - label.size.width / 2f, pos.y + r + 6f)
                    drawRect(Color.Black.copy(alpha = 0.7f * alpha), lp - Offset(6f, 2f),
                        Size(label.size.width + 12f, label.size.height + 4f))
                    drawText(label, topLeft = lp, alpha = alpha)
                }
            }
        }
        Column(Modifier.align(Alignment.TopEnd).padding(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            SmallFloatingActionButton(onClick = { scale = 1f; offset = Offset.Zero; onSelect(null) }) {
                Icon(Icons.Filled.ZoomOutMap, "Ganze Karte")
            }
        }
        if (image == null) {
            Text("Kein Kartenbild – Raster in 100er-Schritten. Bild im Web-Panel hochladen.",
                Modifier.align(Alignment.BottomStart).padding(10.dp), style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

private fun centerFor(mode: String, x: Double, y: Double): Pair<Double, Double> = when (mode) {
    "Y,X" -> y to x
    "-X,Y" -> -x to y
    "X,-Y" -> x to -y
    "Y,-X" -> y to -x
    "-Y,X" -> -y to x
    else -> x to y
}

/** Eingebettete Online-Karte; mit Fokus auf den Spieler zentriert (Nachführen höchstens alle 10 s). */
@SuppressLint("SetJavaScriptEnabled")
@Composable
private fun OnlineMap(s: MapSettings, focus: PlayerInfo?) {
    val uriHandler = LocalUriHandler.current
    var centered by remember { mutableStateOf<PlayerInfo?>(null) }
    var lastLoad by remember { mutableLongStateOf(0L) }

    LaunchedEffect(focus?.let(::playerKey), focus?.mapX, focus?.mapY) {
        if (focus == null) { centered = null; return@LaunchedEffect }
        val c = centered
        val moved = c == null || playerKey(c) != playerKey(focus) || Math.abs(c.mapX - focus.mapX) + Math.abs(c.mapY - focus.mapY) > 3
        if (moved && (c == null || playerKey(c) != playerKey(focus) || System.currentTimeMillis() - lastLoad > 10_000)) {
            lastLoad = System.currentTimeMillis()
            centered = focus
        }
    }

    val url = remember(centered, s.embedUrl, s.embedCenterMode, s.embedFollowZoom) {
        val base = Uri.parse(s.embedUrl)
        val c = centered ?: return@remember s.embedUrl!!
        val (cx, cy) = centerFor(s.embedCenterMode, c.worldX, c.worldY)
        val b = base.buildUpon().clearQuery()
        base.queryParameterNames.filter { it != "center" && it != "zoom" }.forEach { n -> b.appendQueryParameter(n, base.getQueryParameter(n)) }
        b.appendQueryParameter("center", "%.2f,%.2f".format(java.util.Locale.ROOT, cx, cy))
        b.appendQueryParameter("zoom", s.embedFollowZoom.toString())
        b.build().toString()
    }

    Column(Modifier.fillMaxSize()) {
        Box(Modifier.weight(1f).fillMaxWidth()) {
            AndroidView(
                factory = { ctx ->
                    WebView(ctx).apply {
                        settings.javaScriptEnabled = true
                        settings.domStorageEnabled = true
                        webViewClient = WebViewClient()
                        loadUrl(url)
                    }
                },
                update = { if (it.url != url) it.loadUrl(url) },
                modifier = Modifier.fillMaxSize(),
            )
            centered?.let { p ->
                Column(Modifier.align(Alignment.Center), horizontalAlignment = Alignment.CenterHorizontally) {
                    Box(Modifier.size(22.dp).clip(CircleShape).border(3.dp, playerColor(playerKey(p)), CircleShape)
                        .background(Color.Black.copy(alpha = 0.25f)))
                    Text(p.name, Modifier.padding(top = 4.dp).background(Color.Black.copy(alpha = 0.8f), RoundedCornerShape(6.dp))
                        .padding(horizontal = 8.dp, vertical = 2.dp), color = Color.White, fontSize = 12.sp, fontWeight = FontWeight.Bold)
                }
            }
        }
        Row(Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
            Icon(Icons.Filled.CenterFocusStrong, null, Modifier.size(14.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant)
            Text(
                " " + (s.embedCredit ?: "Kartenquelle"),
                Modifier.weight(1f).then(
                    if (!s.embedCreditUrl.isNullOrBlank()) Modifier.pointerInput(Unit) { detectTapGestures { uriHandler.openUri(s.embedCreditUrl!!) } } else Modifier
                ),
                style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.primary,
            )
        }
    }
}

private operator fun Offset.times(f: Float) = Offset(x * f, y * f)
