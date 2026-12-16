package com.mintplay.mcultimate

import android.annotation.SuppressLint
import android.graphics.Color as AColor
import android.view.View
import android.webkit.WebResourceRequest
import android.webkit.WebResourceResponse
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.focusable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.key.*
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.webkit.WebViewAssetLoader
import kotlinx.coroutines.delay

private const val HOST = "https://appassets.androidplatform.net/assets/web/"

@SuppressLint("SetJavaScriptEnabled")
@Composable
fun PlayerScreen(episode: Episode, tv: Boolean, onBack: () -> Unit) {
    val ctx = LocalContext.current
    var webRef by remember { mutableStateOf<WebView?>(null) }
    var bridge by remember { mutableStateOf<PlayerBridge?>(null) }
    var st by remember { mutableStateOf(PlayerState()) }
    var showUi by remember { mutableStateOf(true) }
    var lastInput by remember { mutableLongStateOf(System.currentTimeMillis()) }
    var toast by remember { mutableStateOf<String?>(null) }
    var chapters by remember { mutableStateOf<List<Pair<Float, String>>?>(null) }
    val tts = remember { NativeTts(ctx) { webRef } }
    val playFocus = remember { FocusRequester() }
    val rootFocus = remember { FocusRequester() }
    val isPlayer = !episode.isSound
    fun poke() { lastInput = System.currentTimeMillis(); showUi = true }

    DisposableEffect(Unit) { onDispose { tts.shutdown(); webRef?.destroy() } }

    // Poll the page for playback state; auto-hide the controls while playing.
    LaunchedEffect(bridge) {
        val b = bridge ?: return@LaunchedEffect
        while (true) {
            if (isPlayer) b.poll { st = it }
            if (isPlayer && st.playing && chapters == null &&
                System.currentTimeMillis() - lastInput > 4000) showUi = false
            delay(250)
        }
    }
    LaunchedEffect(toast) { if (toast != null) { delay(900); toast = null } }
    LaunchedEffect(st.ready) { if (st.ready && isPlayer) { poke(); delay(100); runCatching { playFocus.requestFocus() } } }
    LaunchedEffect(showUi) { if (showUi && isPlayer) runCatching { playFocus.requestFocus() } else runCatching { rootFocus.requestFocus() } }

    fun primary() { val b = bridge ?: return; if (!st.ready) b.load() else b.togglePlay() }

    Box(
        Modifier.fillMaxSize().background(Color.Black)
            .focusRequester(rootFocus).focusable()
            .onPreviewKeyEvent { e ->
                if (e.type != KeyEventType.KeyDown) return@onPreviewKeyEvent false
                val b = bridge ?: return@onPreviewKeyEvent false
                lastInput = System.currentTimeMillis()
                when (e.key) {
                    Key.MediaPlayPause, Key.MediaPlay, Key.MediaPause -> { primary(); poke(); true }
                    Key.MediaFastForward -> { b.seekBy(30f); toast = "▶▶ 30秒"; true }
                    Key.MediaRewind -> { b.seekBy(-30f); toast = "◀◀ 30秒"; true }
                    Key.MediaNext -> { b.chapter(1); true }
                    Key.MediaPrevious -> { b.chapter(-1); true }
                    Key.Back, Key.Escape -> {
                        when { chapters != null -> chapters = null; showUi && st.playing -> showUi = false; else -> onBack() }; true
                    }
                    else -> if (!showUi && isPlayer) when (e.key) {
                        Key.DirectionCenter, Key.Enter, Key.NumPadEnter, Key.Spacebar -> { primary(); poke(); true }
                        Key.DirectionRight -> { b.seekBy(10f); toast = "▶ 10秒"; true }
                        Key.DirectionLeft -> { b.seekBy(-10f); toast = "◀ 10秒"; true }
                        Key.DirectionUp, Key.DirectionDown -> { poke(); true }
                        else -> false
                    } else false
                }
            },
    ) {
        AndroidView(
            modifier = Modifier.fillMaxSize(),
            factory = { c ->
                val loader = WebViewAssetLoader.Builder()
                    .addPathHandler("/assets/", WebViewAssetLoader.AssetsPathHandler(c)).build()
                WebView(c).apply {
                    // AndroidView defaults to WRAP_CONTENT, which makes the page's viewport height 0 (100% / 100vh collapse): force full size.
                    layoutParams = android.view.ViewGroup.LayoutParams(android.view.ViewGroup.LayoutParams.MATCH_PARENT, android.view.ViewGroup.LayoutParams.MATCH_PARENT)
                    setBackgroundColor(AColor.BLACK)
                    isFocusable = !isPlayer
                    isFocusableInTouchMode = !isPlayer
                    // Player pages are driven only by the native controls: never let a tap reach the page's own buttons.
                    if (isPlayer) setOnTouchListener { _, _ -> true }
                    settings.javaScriptEnabled = true
                    settings.domStorageEnabled = true
                    settings.mediaPlaybackRequiresUserGesture = false
                    settings.cacheMode = WebSettings.LOAD_DEFAULT
                    settings.allowFileAccess = false
                    addJavascriptInterface(tts, "AndroidTTS")
                    webViewClient = object : WebViewClient() {
                        override fun shouldInterceptRequest(v: WebView, r: WebResourceRequest): WebResourceResponse? =
                            loader.shouldInterceptRequest(r.url)
                        override fun onPageFinished(v: WebView, url: String) {
                            val br = PlayerBridge(v)
                            if (isPlayer) br.enterNativeMode(tv)
                            else v.evaluateJavascript(if (tv) "window.__muTV&&window.__muTV(true)" else "0", null)
                            bridge = br
                        }
                    }
                    // Whenever the view is resized (bars hidden, rotation), make the page re-measure its 3D stage.
                    addOnLayoutChangeListener { v, l, t, r, b, ol, ot, or_, ob ->
                        if (r - l != or_ - ol || b - t != ob - ot)
                            (v as WebView).evaluateJavascript("window.dispatchEvent(new Event('resize'))", null)
                    }
                    loadUrl(HOST + episode.asset + if (isPlayer) "?native=1" else "")
                    webRef = this
                    bridge = PlayerBridge(this)  // usable at once; the load button works before the page finishes
                }
            },
        )

        if (isPlayer && st.ready) Box(Modifier.fillMaxSize().pointerInput(Unit) {
            detectTapGestures(onTap = { if (showUi && st.playing) showUi = false else poke() })
        })
        if (isPlayer && !st.ready) Gate(episode, st, tv, onResume = { bridge?.resume() }) { bridge?.load() }

        toast?.let {
            Text(it, color = Palette.ink, fontSize = 22.sp, fontFamily = FontFamily.Monospace,
                modifier = Modifier.align(Alignment.Center).background(Color(0xCC070A0D)).padding(horizontal = 20.dp, vertical = 10.dp))
        }

        AnimatedVisibility(showUi || !isPlayer, enter = fadeIn(), exit = fadeOut(), modifier = Modifier.align(Alignment.TopStart)) {
            TopBar(episode, onBack)
        }
        if (isPlayer) AnimatedVisibility(showUi && st.ready, enter = fadeIn(), exit = fadeOut(), modifier = Modifier.align(Alignment.BottomCenter)) {
            ControlBar(st, tv, playFocus,
                onAny = { lastInput = System.currentTimeMillis() },
                onPlay = { primary() },
                onSeekBy = { bridge?.seekBy(it) },
                onSeekTo = { bridge?.seekTo(it) },
                onChapters = { bridge?.chapters { chapters = it } },
                onSpeed = { bridge?.cycleSpeed() },
                onSound = { bridge?.toggleSound() },
                onVoice = { bridge?.toggleVoice() },
                onSubs = { bridge?.toggleSubs() })
        }
        chapters?.let { list ->
            ChapterSheet(list, st.t, onPick = { bridge?.playAt(it); chapters = null; poke() }, onClose = { chapters = null })
        }
    }
}

@Composable
private fun TopBar(ep: Episode, onBack: () -> Unit) {
    Row(
        Modifier.fillMaxWidth()
            .blockTouches()
            .background(Brush.verticalGradient(listOf(Color(0xE0070A0D), Color.Transparent)))
            .windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Top + WindowInsetsSides.Horizontal))
            .padding(horizontal = 16.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Btn("← ライブラリ", onClick = onBack)
        Brand()
        Chip(ep.chip, if (ep.isSound) Palette.ion else Palette.grass)
        Text(ep.title, color = Palette.ink, fontWeight = FontWeight.Bold, fontSize = 15.sp, maxLines = 1)
    }
}

@Composable
private fun Gate(ep: Episode, st: PlayerState, tv: Boolean, onResume: () -> Unit, onLoad: () -> Unit) {
    val fr = remember { FocusRequester() }
    LaunchedEffect(st.resume.isNotEmpty()) { delay(300); runCatching { fr.requestFocus() } }
    Box(Modifier.fillMaxSize().background(Color(0xD9070A0D)).blockTouches(), contentAlignment = Alignment.Center) {
        Column(
            Modifier.widthIn(max = 520.dp).fillMaxWidth(.86f).background(Palette.solid).border(1.dp, Palette.line).padding(24.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                Chip(ep.chip, Palette.grass)
                Text("${ep.minutes} ・ 字幕と音声つき", color = Palette.dim, fontFamily = FontFamily.Monospace, fontSize = 11.sp)
            }
            Text(ep.title, color = Palette.ink, fontSize = 28.sp, fontFamily = FontFamily.Monospace)
            Text(ep.desc, color = Palette.ink, fontSize = 14.sp)
            if (st.resume.isNotEmpty() && !st.loading) {
                Btn(st.resume, primary = true, enabled = !st.busy, modifier = Modifier.fillMaxWidth().focusRequester(fr), onClick = onResume)
                Btn("最初から再生", enabled = !st.busy, modifier = Modifier.fillMaxWidth(), onClick = onLoad)
            } else {
                Btn(when { st.loading -> "準備中…"; st.busy -> "ワールドを準備中…"; else -> "音声を生成して再生" }, primary = true, enabled = !st.loading && !st.busy,
                    modifier = Modifier.fillMaxWidth().focusRequester(fr), onClick = onLoad)
            }
            Text("再生前に、BGM・効果音・ナレーションをこの場で準備します（数秒〜数十秒）。",
                color = Palette.dim, fontSize = 12.sp)
        }
    }
}

private fun fmt(s: Float): String { val v = s.toInt().coerceAtLeast(0); return "%02d:%02d".format(v / 60, v % 60) }

@Composable
private fun ControlBar(
    st: PlayerState, tv: Boolean, playFocus: FocusRequester, onAny: () -> Unit,
    onPlay: () -> Unit, onSeekBy: (Float) -> Unit, onSeekTo: (Float) -> Unit, onChapters: () -> Unit,
    onSpeed: () -> Unit, onSound: () -> Unit, onVoice: () -> Unit, onSubs: () -> Unit,
) {
    Column(
        Modifier.fillMaxWidth()
            .blockTouches()
            .background(Brush.verticalGradient(listOf(Color.Transparent, Color(0xEE070A0D))))
            .windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Bottom + WindowInsetsSides.Horizontal))
            .padding(horizontal = if (tv) 48.dp else 16.dp, vertical = if (tv) 24.dp else 12.dp)
            .onPreviewKeyEvent { onAny(); false },
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        if (st.chapter.isNotEmpty()) Text(st.chapter, color = Palette.gold, fontSize = 14.sp, fontFamily = FontFamily.Monospace)
        SeekBar(st, onSeekBy, onSeekTo)
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Btn(if (st.playing) "一時停止" else "再生", primary = true, modifier = Modifier.focusRequester(playFocus).widthIn(min = 96.dp), onClick = onPlay)
            Btn("−10秒") { onSeekBy(-10f) }
            Btn("+10秒") { onSeekBy(10f) }
            Text("${fmt(st.t)} / ${fmt(st.end)}", color = Palette.ink, fontFamily = FontFamily.Monospace, fontSize = 13.sp,
                modifier = Modifier.padding(horizontal = 6.dp))
            Spacer(Modifier.weight(1f))
            Btn("チャプター", onClick = onChapters)
            Btn(st.speed, onClick = onSpeed)
            Btn(if (st.sound) "音 ON" else "音 OFF", on = st.sound, onClick = onSound)
            Btn(if (st.voice) "声 ON" else "声 OFF", on = st.voice, onClick = onVoice)
            Btn(if (st.subs) "字幕 ON" else "字幕 OFF", on = st.subs, onClick = onSubs)
        }
    }
}

/** Focusable timeline: tap/drag on touch, left/right ±10 s with a remote. */
@Composable
private fun SeekBar(st: PlayerState, onSeekBy: (Float) -> Unit, onSeekTo: (Float) -> Unit) {
    val src = remember { MutableInteractionSource() }
    val focused by src.collectIsFocusedAsState()
    var w by remember { mutableIntStateOf(1) }
    val k = (st.t / st.end).coerceIn(0f, 1f)
    Box(
        Modifier.fillMaxWidth().height(28.dp)
            .onSizeChangedCompat { w = it }
            .focusable(interactionSource = src)
            .onPreviewKeyEvent { e ->
                if (e.type != KeyEventType.KeyDown) false
                else when (e.key) {
                    Key.DirectionLeft -> { onSeekBy(-10f); true }
                    Key.DirectionRight -> { onSeekBy(10f); true }
                    else -> false
                }
            }
            .pointerInput(st.end) { detectTapGestures { p -> onSeekTo(p.x / w * st.end) } },
        contentAlignment = Alignment.CenterStart,
    ) {
        Box(Modifier.fillMaxWidth().height(if (focused) 8.dp else 4.dp).background(Palette.line))
        Box(Modifier.fillMaxWidth(k).height(if (focused) 8.dp else 4.dp).background(if (focused) Palette.gold else Palette.grass))
    }
}

@Composable
private fun ChapterSheet(list: List<Pair<Float, String>>, now: Float, onPick: (Float) -> Unit, onClose: () -> Unit) {
    val cur = list.indexOfLast { it.first <= now + .5f }.coerceAtLeast(0)
    val fr = remember { FocusRequester() }
    LaunchedEffect(Unit) { delay(50); runCatching { fr.requestFocus() } }
    Box(Modifier.fillMaxSize().background(Color(0xB3000000)).clickable(onClick = onClose), contentAlignment = Alignment.CenterEnd) {
        LazyColumn(
            Modifier.fillMaxHeight().widthIn(max = 420.dp).fillMaxWidth(.5f).background(Palette.solid).blockTouches().padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            item { Text("チャプター", color = Palette.dim, fontFamily = FontFamily.Monospace, fontSize = 12.sp, letterSpacing = 3.sp) }
            itemsIndexed(list) { i, (t, name) ->
                Btn(name, on = i == cur,
                    modifier = Modifier.fillMaxWidth().then(if (i == cur) Modifier.focusRequester(fr) else Modifier)) { onPick(t) }
            }
        }
    }
}

@Composable
fun Btn(
    text: String, modifier: Modifier = Modifier, primary: Boolean = false, on: Boolean = true,
    enabled: Boolean = true, onClick: () -> Unit,
) {
    val src = remember { MutableInteractionSource() }
    val focused by src.collectIsFocusedAsState()
    val bg = when { primary && focused -> Palette.gold; primary -> Palette.grass; focused -> Palette.line2; else -> Palette.raise }
    val fg = when { primary -> Palette.void; !on -> Palette.dim; else -> Palette.ink }
    Box(
        modifier
            .heightIn(min = 44.dp)
            .background(bg)
            .border(if (focused) 3.dp else 1.dp, if (focused) Palette.gold else Palette.line, RectangleShape)
            .clickable(enabled = enabled, interactionSource = src, indication = null, onClick = onClick)
            .padding(horizontal = 14.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(text, color = fg, fontSize = 14.sp, fontWeight = if (primary) FontWeight.Bold else FontWeight.Medium, maxLines = 1)
    }
}

/** Swallows every touch that no child handled, so overlays never leak taps to what is underneath. */
fun Modifier.blockTouches(): Modifier = this.pointerInput(Unit) {
    awaitPointerEventScope {
        while (true) {
            awaitPointerEvent(androidx.compose.ui.input.pointer.PointerEventPass.Final).changes.forEach { it.consume() }
        }
    }
}
