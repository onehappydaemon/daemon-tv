package com.onehappydaemon.tv.ui

import android.graphics.BitmapFactory
import androidx.compose.animation.Crossfade
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.onehappydaemon.tv.data.AppRepository
import com.onehappydaemon.tv.data.BuiltinAerials
import com.onehappydaemon.tv.data.ConfigStore
import com.onehappydaemon.tv.data.LauncherConfig
import com.onehappydaemon.tv.data.NetStatus
import com.onehappydaemon.tv.data.WALLPAPER_DASHBOARD
import com.onehappydaemon.tv.data.resolveLanguage
import com.onehappydaemon.tv.data.supportedLanguage
import com.onehappydaemon.tv.data.networkStatusFlow
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/** Allocated ONCE — recomposition never rebuilds the scrim brushes. */
// Full: darkens the whole wallpaper evenly.
private val ScrimFull = Brush.verticalGradient(
    listOf(
        Color.Black.copy(alpha = 0.55f),
        Color.Black.copy(alpha = 0.25f),
        Color.Black.copy(alpha = 0.45f),
    )
)
// Top & bottom: dark bands only where the status bar and dock/labels sit; the
// middle of the wallpaper stays fully clear (video/aerials keep their punch).
private val ScrimTopBottom = Brush.verticalGradient(
    0.0f to Color.Black.copy(alpha = 0.6f),
    0.16f to Color.Black.copy(alpha = 0f),
    0.82f to Color.Black.copy(alpha = 0f),
    1.0f to Color.Black.copy(alpha = 0.5f),
)
// Top only — dark band under the status bar, rest clear.
private val ScrimTop = Brush.verticalGradient(
    0.0f to Color.Black.copy(alpha = 0.6f),
    0.20f to Color.Black.copy(alpha = 0f),
    1.0f to Color.Black.copy(alpha = 0f),
)
// Bottom only — dark band under the dock/labels, rest clear.
private val ScrimBottom = Brush.verticalGradient(
    0.0f to Color.Black.copy(alpha = 0f),
    0.80f to Color.Black.copy(alpha = 0f),
    1.0f to Color.Black.copy(alpha = 0.5f),
)
/** Video wallpaper playback speeds (index stored in config.videoSpeed). */
val VIDEO_SPEEDS = listOf(0.25f, 0.5f, 0.75f, 1f)
/** Manual whole-UI scale steps (config.uiScale 1..5). <1 = more compact. */
val UI_SCALES = listOf(0.75f, 0.9f, 1.0f, 1.15f, 1.3f)

/** The effective UI scale: 0 = Auto (compact high-DPI TVs down to ~1200dp of
 *  width so every device reads the same, never enlarging roomy ones); 1..5 pick
 *  a fixed value from [UI_SCALES]. */
fun uiScaleFactor(index: Int, screenWidthDp: Int): Float =
    if (index <= 0) (screenWidthDp / 1200f).coerceIn(0.6f, 1.0f)
    else UI_SCALES[(index - 1).coerceIn(0, UI_SCALES.size - 1)]

/** Global text boost (sp only, not dp): 1 = off. Raise to enlarge every label
 *  without touching icons or layout. */
const val FONT_BOOST = 1f

/** Renders [content] at [scale]× the device density — one knob shrinks/grows
 *  every dp and sp uniformly (icons, text, settings, wizard). Also rescales the
 *  Configuration so width-derived layout (dock/grid columns) stays correct. */
@Composable
fun ScaledUi(scale: Float, content: @Composable () -> Unit) {
    val base = androidx.compose.ui.platform.LocalDensity.current
    val cfg = androidx.compose.ui.platform.LocalConfiguration.current
    val scaledCfg = remember(cfg, scale) {
        android.content.res.Configuration(cfg).apply {
            screenWidthDp = (cfg.screenWidthDp / scale).toInt()
            screenHeightDp = (cfg.screenHeightDp / scale).toInt()
            smallestScreenWidthDp = (cfg.smallestScreenWidthDp / scale).toInt()
        }
    }
    androidx.compose.runtime.CompositionLocalProvider(
        androidx.compose.ui.platform.LocalDensity provides
            androidx.compose.ui.unit.Density(base.density * scale, base.fontScale * FONT_BOOST),
        androidx.compose.ui.platform.LocalConfiguration provides scaledCfg,
    ) { content() }
}
/** Unwrap a (possibly wrapped) Context to its host Activity, or null. */
private fun android.content.Context.findActivity(): android.app.Activity? {
    var c: android.content.Context? = this
    while (c is android.content.ContextWrapper) {
        if (c is android.app.Activity) return c
        c = c.baseContext
    }
    return null
}

@OptIn(
    androidx.compose.foundation.ExperimentalFoundationApi::class,
    androidx.compose.ui.ExperimentalComposeUiApi::class,
)
@Composable
fun LauncherApp(rescanTick: Int) {
    val context = LocalContext.current
    val store = remember { ConfigStore(context.applicationContext) }
    val scope = rememberCoroutineScope()

    // Wait for the persisted config before drawing anything, so the setup
    // wizard never flashes for users who already completed it.
    val configOrNull by produceState<LauncherConfig?>(initialValue = null) {
        store.flow.collect { value = it }
    }
    // Kick off the app scan on the FIRST composition — concurrent with the
    // DataStore config read, not serialized after it (scan takes no config).
    // Warm relaunches start from the in-memory cache (instant); a fresh scan
    // still runs to pick up changes. Not rendered until past the gates below.
    val appsOrNull by produceState(initialValue = AppRepository.memoryCache, rescanTick) {
        value = withContext(Dispatchers.Default) { AppRepository.scan(context.applicationContext) }
    }
    val config = configOrNull ?: run {
        LoadingScreen()
        return
    }

    val uiScale = uiScaleFactor(
        config.uiScale,
        androidx.compose.ui.platform.LocalConfiguration.current.screenWidthDp,
    )
    var showSettings by remember { mutableStateOf(false) }

    // Mirror the chosen language to SharedPreferences (which attachBaseContext
    // reads synchronously) and recreate the activity when it changes, so the new
    // locale takes effect without a restart.
    val activity = remember(context) { context.findActivity() }
    val languagePreference = supportedLanguage(config.language)
    LaunchedEffect(languagePreference) {
        val previous = com.onehappydaemon.tv.MainActivity.currentLocalePref(context)
        if (previous != languagePreference) {
            com.onehappydaemon.tv.MainActivity.persistLocale(context, languagePreference)
            if (resolveLanguage(previous) != resolveLanguage(languagePreference)) {
                activity?.recreate()
            }
        }
    }
    // The SurfaceView video wallpaper needs a transparent window to show through;
    // every other mode draws an opaque wallpaper, so keep the window opaque then
    // (a transparent window would let whatever is behind the home leak through).
    val videoWallpaper = !showSettings && (config.useBuiltinAerials ||
        (config.useVideoWallpaper && config.videoUri.isNotEmpty()))
    LaunchedEffect(activity, videoWallpaper) {
        activity?.window?.setBackgroundDrawable(
            if (videoWallpaper) null
            else android.graphics.drawable.ColorDrawable(android.graphics.Color.BLACK)
        )
    }

    if (!config.setupDone) {
        ScaledUi(uiScale) {
            DaemonTvTheme(accent = ACCENTS[0]) {
                SetupWizard(
                    onDone = {
                        scope.launch { store.update { it.copy(setupDone = true) } }
                    },
                    onVpnChosen = { pkg ->
                        scope.launch {
                            store.update {
                                // Picked an app → VPN button opens it; skipped → hide it.
                                if (pkg == null) it.copy(showVpnButton = false, vpnApp = "")
                                else it.copy(showVpnButton = true, vpnApp = pkg)
                            }
                        }
                    },
                )
            }
        }
        return
    }

    // Hold the sober loading screen until the launcher can render COMPLETE —
    // every app scanned and every icon decoded.
    val apps = appsOrNull ?: run {
        LoadingScreen()
        return
    }
    // flowOn(IO): the callbackFlow's initial compute() does ConnectivityManager
    // binder calls — keep them off the main thread on the first real frame.
    val net by remember { networkStatusFlow(context).flowOn(Dispatchers.IO) }
        .collectAsStateWithLifecycle(initialValue = NetStatus())

    // Bump on every ON_RESUME so the clock/date refresh immediately after
    // sleep — they normally only tick on minute boundaries via produceState.
    val lifecycleOwner = androidx.lifecycle.compose.LocalLifecycleOwner.current
    var resumeTick by remember { mutableIntStateOf(0) }
    DisposableEffect(lifecycleOwner) {
        val observer = androidx.lifecycle.LifecycleEventObserver { _, event ->
            if (event == androidx.lifecycle.Lifecycle.Event.ON_RESUME) resumeTick++
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    // Format with the app's current locale (reflects the language override, and
    // recomposes on change) — not Locale.getDefault(), which the framework can
    // reset, leaving the date stuck in the previous language.
    val locale = androidx.core.os.ConfigurationCompat
        .getLocales(androidx.compose.ui.platform.LocalConfiguration.current)
        .get(0) ?: Locale.getDefault()
    val time by produceState(initialValue = "", config.h24, locale, resumeTick) {
        val fmt = SimpleDateFormat(if (config.h24) "HH:mm" else "h:mm a", locale)
        while (true) {
            value = fmt.format(Date())
            delay(60_000L - System.currentTimeMillis() % 60_000L + 50L)
        }
    }
    val date by produceState(initialValue = "", config.dateFormat, locale, resumeTick) {
        val pattern = com.onehappydaemon.tv.data.DATE_FORMATS
            .getOrElse(config.dateFormat) { "" }
        if (pattern.isEmpty()) { value = ""; return@produceState }
        val fmt = SimpleDateFormat(pattern, locale)
        while (true) {
            value = fmt.format(Date())
            delay(60_000L - System.currentTimeMillis() % 60_000L + 50L)
        }
    }

    var wallpaperVersion by remember { mutableIntStateOf(0) }

    val wallpaperPhoto by produceState<ImageBitmap?>(
        initialValue = null, config.useCustomWallpaper, wallpaperVersion,
    ) {
        value = if (!config.useCustomWallpaper) null else withContext(Dispatchers.IO) {
            val file = File(context.filesDir, "wallpaper.jpg")
            runCatching {
                decodeDownsampled(file, maxWidth = 1280)?.also { it.prepareToDraw() }?.asImageBitmap()
            }.getOrNull()
        }
    }
    val presetBrush = remember(config.wallpaper) {
        WALLPAPERS[config.wallpaper.coerceIn(0, WALLPAPERS.size - 1)].brush()
    }

    // Load each collection once. Changing the source immediately drops its old URLs.
    var aerials by remember(config.useBuiltinAerials, config.builtinSource) {
        mutableStateOf(emptyList<String>())
    }
    LaunchedEffect(config.useBuiltinAerials, config.builtinSource) {
        if (config.useBuiltinAerials) {
            aerials = withContext(Dispatchers.IO) {
                BuiltinAerials.load(context, config.builtinSource).distinct().shuffled()
            }
        }
    }

    var aerialIndex by remember(aerials) { mutableIntStateOf(0) }
    val aerialUrl = if (aerials.isEmpty()) null else aerials[aerialIndex % aerials.size]
    var aerialFailed by remember(aerials, aerialIndex, net.connected) { mutableStateOf(false) }
    var consecutiveFailures by remember(aerials, net.connected) { mutableIntStateOf(0) }
    LaunchedEffect(aerialUrl, aerialIndex, aerialFailed, showSettings, net.connected) {
        if (aerialUrl == null || showSettings || !net.connected) return@LaunchedEffect
        // Leave the preset visible between attempts. Repeated codec failures
        // back off so the launcher stays responsive even on a weak device.
        val waitMs = if (aerialFailed) 10_000L * consecutiveFailures.coerceIn(1, 6) else 10 * 60_000L
        delay(waitMs)
        aerialIndex++
    }

    val accent = ACCENTS[config.accent.coerceIn(0, ACCENTS.size - 1)]
    val videoSpeed = VIDEO_SPEEDS[config.videoSpeed.coerceIn(VIDEO_SPEEDS.indices)]
    // Changing settings shouldn't prepare streams or create video surfaces behind the dialog.
    val aerial = aerialUrl?.takeIf { !showSettings && net.connected && !aerialFailed }
    val localVideo = config.videoUri.takeIf { !showSettings && config.useVideoWallpaper && it.isNotEmpty() }
    if (showSettings) {
        DaemonTvTheme(accent) {
            SettingsSheet(
                config = config,
                apps = apps,
                store = store,
                onDismiss = { showSettings = false },
                onWallpaperChanged = { wallpaperVersion++ },
                onRerunWizard = {
                    showSettings = false
                    scope.launch { store.update { it.copy(setupDone = false) } }
                },
            )
        }
    }

    ScaledUi(uiScale) {
        DaemonTvTheme(accent) {
            Dashboard(
                config = config,
                apps = apps,
                store = store,
                net = net,
                time = time,
                date = date,
                wallpaper = { highlight ->
                    LauncherWallpaper(
                        aerial = aerial,
                        localVideo = localVideo,
                        photo = wallpaperPhoto.takeIf { config.useCustomWallpaper },
                        preset = presetBrush,
                        useDashboardBackdrop = config.wallpaper == WALLPAPER_DASHBOARD,
                        highlight = highlight,
                        scrimMode = config.scrimMode,
                        speed = videoSpeed,
                        onAerialEnded = { aerialIndex++ },
                        onAerialFirstFrame = { consecutiveFailures = 0 },
                        onAerialError = {
                            if (!aerialFailed) {
                                consecutiveFailures = (consecutiveFailures + 1).coerceAtMost(6)
                                aerialFailed = true
                            }
                        },
                    )
                },
                onSettings = { showSettings = true },
            )
        }
    }
}

@Composable
internal fun WallpaperScrim(mode: Int) {
    val scrim = when (mode) {
        4 -> return
        3 -> ScrimFull
        2 -> ScrimBottom
        1 -> ScrimTop
        else -> ScrimTopBottom
    }
    Box(Modifier.fillMaxSize().background(scrim))
}

private sealed interface StaticBackdrop {
    data object Dashboard : StaticBackdrop
    data class Preset(val brush: Brush) : StaticBackdrop
    data class Photo(val bitmap: ImageBitmap) : StaticBackdrop
}

@Composable
private fun LauncherWallpaper(
    aerial: String?,
    localVideo: String?,
    photo: ImageBitmap?,
    preset: Brush,
    useDashboardBackdrop: Boolean,
    highlight: Color?,
    scrimMode: Int,
    speed: Float,
    onAerialEnded: () -> Unit,
    onAerialFirstFrame: () -> Unit,
    onAerialError: () -> Unit,
) {
    when {
        aerial != null -> VideoWallpaper(
            uri = aerial,
            speed = speed,
            loop = false,
            coverBrush = preset,
            onEnded = onAerialEnded,
            onFirstFrame = onAerialFirstFrame,
            onError = onAerialError,
        )
        localVideo != null -> VideoWallpaper(uri = localVideo, speed = speed, coverBrush = preset)
        else -> {
            val backdrop = when {
                photo != null -> StaticBackdrop.Photo(photo)
                useDashboardBackdrop -> StaticBackdrop.Dashboard
                else -> StaticBackdrop.Preset(preset)
            }
            Crossfade(
                targetState = backdrop,
                modifier = Modifier.fillMaxSize(),
                animationSpec = tween(DashboardBackdropDurationMillis),
                label = "Launcher wallpaper",
            ) { target ->
                when (target) {
                    StaticBackdrop.Dashboard -> DashboardBackdrop(highlight, Modifier.fillMaxSize())
                    is StaticBackdrop.Preset -> Box(Modifier.fillMaxSize().background(target.brush))
                    is StaticBackdrop.Photo -> Image(target.bitmap, null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
                }
                if (target != StaticBackdrop.Dashboard) WallpaperScrim(scrimMode)
            }
        }
    }
    if (aerial != null || localVideo != null) WallpaperScrim(scrimMode)
}

private val wallpaperHttpClient: okhttp3.OkHttpClient by lazy {
    okhttp3.OkHttpClient.Builder()
        .connectionSpecs(listOf(okhttp3.ConnectionSpec.MODERN_TLS))
        .followSslRedirects(false)
        .connectTimeout(20, java.util.concurrent.TimeUnit.SECONDS)
        .readTimeout(20, java.util.concurrent.TimeUnit.SECONDS)
        .build()
}

/**
 * Live video wallpaper behind the launcher, muted, aspect-filled, via ExoPlayer.
 * [loop] true replays the same clip (a user's own single video); false plays it
 * once then calls [onEnded] so aerials shuffle to the next. Releases the decoder
 * while the launcher is hidden and rebuilds it on return.
 */
@androidx.annotation.OptIn(androidx.media3.common.util.UnstableApi::class)
@Composable
private fun VideoWallpaper(
    uri: String,
    speed: Float = 1f,
    loop: Boolean = true,
    coverBrush: Brush,
    onEnded: () -> Unit = {},
    onFirstFrame: () -> Unit = {},
    onError: () -> Unit = {},
) {
    val context = LocalContext.current
    val lifecycleOwner = androidx.lifecycle.compose.LocalLifecycleOwner.current
    val handleEnded by rememberUpdatedState(onEnded)
    val handleFirstFrame by rememberUpdatedState(onFirstFrame)
    val handleError by rememberUpdatedState(onError)

    // Keep the cover up until the decoder renders a frame, then fade to the video.
    val alpha = remember { androidx.compose.animation.core.Animatable(0f) }
    var firstFrameGen by remember { mutableIntStateOf(0) }

    // The ExoPlayer — and its hardware video decoder, surface and buffers — is
    // built when the launcher is visible (ON_START) and RELEASED the moment it's
    // hidden (ON_STOP). Holding a scarce hardware codec for a wallpaper nobody's
    // watching while another app is foreground is the launcher's biggest
    // background cost and a needless kill risk; the grid stays warm from cache and
    // the clip re-prepares in a few hundred ms on return. A released decoder also
    // can't churn into a false stall while the SurfaceView has no surface.
    var player by remember { mutableStateOf<androidx.media3.exoplayer.ExoPlayer?>(null) }
    DisposableEffect(lifecycleOwner) {
        fun build(): androidx.media3.exoplayer.ExoPlayer {
            val renderers = androidx.media3.exoplayer.DefaultRenderersFactory(context)
                .setEnableDecoderFallback(true) // fall back to SW decoder on odd clips
            val http = androidx.media3.datasource.okhttp.OkHttpDataSource.Factory(wallpaperHttpClient)
            val dataSource = androidx.media3.datasource.DefaultDataSource.Factory(context, http)
            val sourceFactory = androidx.media3.exoplayer.source.DefaultMediaSourceFactory(dataSource)
            return androidx.media3.exoplayer.ExoPlayer.Builder(context)
                .setRenderersFactory(renderers)
                .setMediaSourceFactory(sourceFactory)
                // A muted, non-interactive wallpaper never seeks, so the default
                // 50s buffer just pins ~25-30MB of RAM. Trim it — but keep >=15s
                // max so a slow TV network doesn't rebuffer visibly on the loop.
                .setLoadControl(
                    androidx.media3.exoplayer.DefaultLoadControl.Builder()
                        .setBufferDurationsMs(10_000, 15_000, 2_500, 5_000)
                        .setPrioritizeTimeOverSizeThresholds(true)
                        .build()
                )
                .build().apply {
                    repeatMode = if (loop) androidx.media3.common.Player.REPEAT_MODE_ONE
                        else androidx.media3.common.Player.REPEAT_MODE_OFF
                    trackSelectionParameters = trackSelectionParameters.buildUpon()
                        .setTrackTypeDisabled(androidx.media3.common.C.TRACK_TYPE_AUDIO, true)
                        .build()
                    volume = 0f
                    videoScalingMode =
                        androidx.media3.common.C.VIDEO_SCALING_MODE_SCALE_TO_FIT_WITH_CROPPING
                    playWhenReady = true
                    setPlaybackSpeed(speed)
                }
        }
        val observer = androidx.lifecycle.LifecycleEventObserver { _, event ->
            when (event) {
                androidx.lifecycle.Lifecycle.Event.ON_START ->
                    if (player == null) player = build()
                androidx.lifecycle.Lifecycle.Event.ON_STOP -> {
                    player?.let { runCatching { it.release() } }
                    player = null
                }
                else -> {}
            }
        }
        // Already visible when we enter composition (first launch, config change) →
        // build now instead of waiting for the next ON_START.
        if (player == null &&
            lifecycleOwner.lifecycle.currentState
                .isAtLeast(androidx.lifecycle.Lifecycle.State.STARTED)
        ) {
            player = build()
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose {
            lifecycleOwner.lifecycle.removeObserver(observer)
            player?.let { runCatching { it.release() } }
            player = null
        }
    }

    // On release the cover is snapped back opaque so the NEXT visible state shows
    // the gradient (not a black hole) until the rebuilt player renders its frame.
    LaunchedEffect(player == null) { if (player == null) alpha.snapTo(0f) }
    LaunchedEffect(player, speed) { player?.setPlaybackSpeed(speed) }

    DisposableEffect(player) {
        val p = player ?: return@DisposableEffect onDispose { }
        val listener = object : androidx.media3.common.Player.Listener {
            override fun onRenderedFirstFrame() {
                firstFrameGen++
                handleFirstFrame()
            }
            override fun onPlaybackStateChanged(state: Int) {
                // Clip finished (loop off) → advance to the next aerial.
                if (state == androidx.media3.common.Player.STATE_ENDED) handleEnded()
            }
            override fun onPlayerError(error: androidx.media3.common.PlaybackException) {
                android.util.Log.w("DaemonTV", "wallpaper play error ${error.errorCodeName}")
                handleError()
            }
        }
        p.addListener(listener)
        onDispose { p.removeListener(listener) }
    }
    // Load (or reload, after a rebuild on return) the current clip. Keyed on the
    // player too, so coming back from the background re-prepares on the fresh one.
    LaunchedEffect(player, uri) {
        val p = player ?: return@LaunchedEffect
        // Fade the current clip out before swapping (skipped on the first load, or
        // right after a rebuild, when the cover is already up).
        if (alpha.value > 0f) alpha.animateTo(0f, tween(DashboardBackdropDurationMillis))
        val genBefore = firstFrameGen
        runCatching {
            p.setMediaItem(androidx.media3.common.MediaItem.fromUri(uri))
            p.prepare()
        }.onFailure {
            android.util.Log.w("DaemonTV", "wallpaper preparation failed", it)
            handleError()
            return@LaunchedEffect
        }
        // The first frame has to wait for both the network buffer and decoder.
        // Cancel this check automatically when the URI or player changes.
        delay(15_000L)
        // Only a real stall counts. While the app isn't RESUMED the SurfaceView may
        // have no surface, so NO clip can render — tripping here would falsely flag
        // an error and drop to the gradient. Skip unless resumed.
        val resumed = lifecycleOwner.lifecycle.currentState
            .isAtLeast(androidx.lifecycle.Lifecycle.State.RESUMED)
        if (firstFrameGen == genBefore && resumed) {
            android.util.Log.w("DaemonTV", "wallpaper stalled before the first frame")
            handleError()
        }
    }
    // The new clip's first frame is on screen, so it can fade in.
    LaunchedEffect(firstFrameGen) {
        if (firstFrameGen > 0) alpha.animateTo(1f, tween(DashboardBackdropDurationMillis))
    }
    // SurfaceView, NOT TextureView: it's composited by the system (SurfaceFlinger)
    // on its own thread, so the video never stutters when the UI thread is busy
    // (grid scroll, focus animations) — a TextureView composites on the UI thread
    // and freezes under load. It shows through the transparent window (see
    // MainActivity.setBackgroundDrawable(null)). A SurfaceView can't alpha-blend,
    // so the clip fade is a black cover on top instead: opaque when nothing is
    // shown yet, clear once the frame is up.
    Box(Modifier.fillMaxSize()) {
        androidx.compose.ui.viewinterop.AndroidView(
            modifier = Modifier.fillMaxSize().focusProperties { canFocus = false },
            factory = { ctx ->
                android.view.SurfaceView(ctx).apply {
                    isFocusable = false
                    isFocusableInTouchMode = false
                    importantForAccessibility = android.view.View.IMPORTANT_FOR_ACCESSIBILITY_NO
                }
            },
            // Bind the surface to whichever player is current. Re-runs when the
            // player is rebuilt on return (the old, released one needs no cleanup);
            // a no-op when it's null after release.
            update = { view -> player?.setVideoSurfaceView(view) },
        )
        Box(
            Modifier
                .fillMaxSize()
                .graphicsLayer { this.alpha = 1f - alpha.value }
                .background(coverBrush)
        )
    }
}

/** Sober startup screen: dark backdrop + a minimal spinning arc, nothing else. */
@Composable
private fun LoadingScreen() {
    Box(
        Modifier.fillMaxSize().background(Color(0xFF101216)),
        contentAlignment = Alignment.Center,
    ) {
        // Pulse the launcher logo while reading the saved configuration.
        val transition = rememberInfiniteTransition(label = "load")
        val scale by transition.animateFloat(
            initialValue = 0.9f,
            targetValue = 1.06f,
            animationSpec = infiniteRepeatable(
                tween(950, easing = androidx.compose.animation.core.FastOutSlowInEasing),
                androidx.compose.animation.core.RepeatMode.Reverse,
            ),
            label = "pulse",
        )
        Image(
            painter = androidx.compose.ui.res.painterResource(com.onehappydaemon.tv.R.drawable.ic_daemon),
            contentDescription = null,
            modifier = Modifier
                .size(88.dp)
                .graphicsLayer { scaleX = scale; scaleY = scale },
        )
    }
}

/** Decodes a bitmap with an inSampleSize so its width stays near [maxWidth]. */
private fun decodeDownsampled(file: File, maxWidth: Int): android.graphics.Bitmap? {
    val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
    BitmapFactory.decodeFile(file.absolutePath, bounds)
    if (bounds.outWidth <= 0) return null
    var sample = 1
    while (bounds.outWidth / (sample * 2) >= maxWidth) sample *= 2
    val opts = BitmapFactory.Options().apply {
        inSampleSize = sample
        inPreferredConfig = android.graphics.Bitmap.Config.RGB_565
    }
    return BitmapFactory.decodeFile(file.absolutePath, opts)
}
