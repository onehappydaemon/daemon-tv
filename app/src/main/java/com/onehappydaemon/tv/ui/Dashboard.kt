package com.onehappydaemon.tv.ui

import android.media.tv.TvInputInfo
import android.media.tv.TvInputManager
import android.os.SystemClock
import androidx.activity.compose.BackHandler
import androidx.annotation.StringRes
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.Crossfade
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.BringIntoViewSpec
import androidx.compose.foundation.gestures.LocalBringIntoViewSpec
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.saveable.listSaver
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import androidx.tv.material3.Icon
import androidx.tv.material3.Text
import com.onehappydaemon.tv.Actions
import com.onehappydaemon.tv.R
import com.onehappydaemon.tv.data.AppEntry
import com.onehappydaemon.tv.data.AppRepository
import com.onehappydaemon.tv.data.ConfigStore
import com.onehappydaemon.tv.data.HomeBackgrounds
import com.onehappydaemon.tv.data.LauncherConfig
import com.onehappydaemon.tv.data.NetStatus
import com.onehappydaemon.tv.data.TvSource
import com.onehappydaemon.tv.data.tvSourcesFlow
import kotlinx.coroutines.launch

private enum class DashboardPage(@StringRes val label: Int) {
    Home(R.string.dashboard_home), Apps(R.string.cat_apps), Inputs(R.string.dashboard_inputs),
}

private data class FavoriteMove(val pkg: String, val order: List<String>) {
    fun shift(delta: Int): FavoriteMove {
        val from = order.indexOf(pkg)
        if (from < 0) return this
        val to = from + delta
        if (to !in order.indices) return this
        return copy(order = order.toMutableList().apply { add(to, removeAt(from)) })
    }
}

private data class OpenMenu(val app: AppEntry, val heldAt: Long?)

private data class BackgroundFrame(val selection: HomeBackgrounds.Selection, val image: ImageBitmap?)

private const val DashboardColumns = 6
private const val AddFavoriteKey = "add-favorites"
private const val TabTransitionDurationMillis = 140
private val DashboardGutter = 46.dp

@OptIn(ExperimentalFoundationApi::class)
private class HomeRowScroll(private val startInsetPx: Float) : BringIntoViewSpec {
    override val scrollAnimationSpec = spring<Float>(stiffness = 10_000f)

    override fun calculateScrollDistance(offset: Float, size: Float, containerSize: Float) =
        offset - startInsetPx
}

@OptIn(ExperimentalComposeUiApi::class, ExperimentalFoundationApi::class)
@Composable
internal fun Dashboard(
    config: LauncherConfig,
    apps: List<AppEntry>,
    store: ConfigStore,
    net: NetStatus,
    time: String,
    date: String,
    wallpaper: @Composable (Color?) -> Unit,
    onSettings: () -> Unit,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var page by rememberSaveable { mutableStateOf(DashboardPage.Home) }
    var picking by rememberSaveable { mutableStateOf(false) }
    var pending by rememberSaveable(stateSaver = listSaver(save = { it }, restore = { it })) {
        mutableStateOf<List<String>>(emptyList())
    }
    var moving by remember { mutableStateOf<FavoriteMove?>(null) }
    var menu by remember { mutableStateOf<OpenMenu?>(null) }
    var homeSelection by rememberSaveable { mutableStateOf<String?>(null) }
    var sources by remember { mutableStateOf(emptyList<TvSource>()) }
    var refocus by remember { mutableIntStateOf(0) }
    val bodyFocusByPage = remember { DashboardPage.entries.associateWith { FocusRequester() } }
    val bodyFocus = bodyFocusByPage.getValue(page)
    val movingFocus = remember { FocusRequester() }
    val openFocus = remember { FocusRequester() }
    val tabFocus = remember { DashboardPage.entries.associateWith { FocusRequester() } }
    val headerFocus = tabFocus.getValue(page)
    val homeRow = rememberLazyListState()

    val visibleApps = remember(apps, config.hidden, config.showHidden) {
        if (config.showHidden) apps else apps.filterNot { it.pkg in config.hidden }
    }
    val byPackage = remember(visibleApps) { visibleApps.associateBy { it.pkg } }
    val favoritePackages = remember(config.favorites) { config.favorites.toSet() }
    val favorites = remember(config.favorites, byPackage) {
        config.favorites.distinct().mapNotNull(byPackage::get)
    }
    val canAdd = visibleApps.any { it.pkg !in favoritePackages }
    val picked = remember(pending, favoritePackages, byPackage) {
        pending.filter { it in byPackage && it !in favoritePackages }.toSet()
    }
    val move = moving
    val homeApps = if (move == null) favorites else move.order.mapNotNull(byPackage::get)
    val featured = when {
        move != null -> byPackage[move.pkg]
        homeSelection == AddFavoriteKey -> null
        else -> favorites.firstOrNull { it.pkg == homeSelection } ?: favorites.firstOrNull()
    }
    val homeFocusKey = featured?.pkg ?: AddFavoriteKey
    val homeFocusIndex = homeApps.indexOfFirst { it.pkg == homeFocusKey }
        .takeIf { it >= 0 } ?: homeApps.size
    val highlight = featured?.highlight?.takeIf { page == DashboardPage.Home && !picking }
    val backgroundPkg = featured?.pkg?.takeIf { page == DashboardPage.Home && !picking }
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    val backgroundSelection = remember(backgroundPkg) { backgroundPkg?.let(HomeBackgrounds::select) }
    val backgroundFrame by produceState<BackgroundFrame?>(null, backgroundSelection, net.connected, lifecycle) {
        val selection = backgroundSelection
        if (selection == null) {
            value = null
            return@produceState
        }
        // Keep the previous frame while the next selection checks memory and disk.
        lifecycle.repeatOnLifecycle(Lifecycle.State.STARTED) {
            HomeBackgrounds.observe(context.applicationContext, selection, net.connected)
                .collect { value = BackgroundFrame(selection, it) }
        }
    }
    val appBackground = backgroundFrame?.image.takeIf { backgroundSelection != null }
    val showAppArtwork = backgroundSelection != null &&
        backgroundFrame?.selection === backgroundSelection && appBackground == null

    fun openPicker() {
        pending = emptyList()
        picking = true
    }

    fun closePicker() {
        picking = false
        pending = emptyList()
        homeSelection = null
        refocus++
    }

    fun addFavorites(packages: Collection<String>) {
        scope.launch { store.update { config -> config.copy(favorites = (config.favorites + packages).distinct()) } }
    }

    fun removeFavorite(pkg: String) {
        scope.launch { store.update { config -> config.copy(favorites = config.favorites.filterNot { it == pkg }) } }
    }

    fun finishMove(save: Boolean) {
        val draft = moving ?: return
        moving = null
        homeSelection = draft.pkg
        if (save) scope.launch {
            store.update { config ->
                val current = config.favorites.distinct()
                val reordered = draft.order.filter { it in current }
                val movedPackages = reordered.toSet()
                val order = reordered.iterator()
                config.copy(favorites = current.map { if (it in movedPackages) order.next() else it })
            }
        }
    }

    fun activateInput(source: TvSource) {
        runCatching { context.startActivity(source.viewIntent()) }
            .onFailure { Actions.toast(context, context.getString(R.string.dashboard_input_unavailable)) }
    }

    LaunchedEffect(page, context) {
        if (page == DashboardPage.Inputs) {
            tvSourcesFlow(context.applicationContext).collect { sources = it }
        }
    }
    LaunchedEffect(favorites) {
        val selection = homeSelection
        if (page == DashboardPage.Home && selection != null && selection != AddFavoriteKey &&
            favorites.none { it.pkg == selection }
        ) {
            homeSelection = null
            refocus++
        }
    }
    LaunchedEffect(refocus, picking) {
        if (!picking && page == DashboardPage.Home) homeRow.scrollToItem(homeFocusIndex)
        withFrameNanos { }
        val hasBody = when {
            picking -> true
            page == DashboardPage.Home -> true
            page == DashboardPage.Apps -> visibleApps.isNotEmpty()
            else -> sources.isNotEmpty()
        }
        runCatching { (if (hasBody) bodyFocus else headerFocus).requestFocus() }
    }
    LaunchedEffect(move, homeApps) {
        if (move == null) return@LaunchedEffect
        val index = homeApps.indexOfFirst { it.pkg == move.pkg }
        if (index == -1) {
            moving = null
            refocus++
            return@LaunchedEffect
        }
        if (homeRow.layoutInfo.visibleItemsInfo.none { it.key == move.pkg }) homeRow.scrollToItem(index)
        withFrameNanos { }
        runCatching { movingFocus.requestFocus() }
    }
    BackHandler(enabled = picking || moving != null || page != DashboardPage.Home) {
        when {
            picking -> closePicker()
            moving != null -> finishMove(save = false)
            else -> {
                page = DashboardPage.Home
                refocus++
            }
        }
    }

    Box(
        Modifier.fillMaxSize().onPreviewKeyEvent { event ->
            val draft = moving
            when {
                draft != null && event.isDashboardSelect() -> {
                    if (event.type == KeyEventType.KeyUp) finishMove(save = true)
                    true
                }
                draft != null && event.key in listOf(Key.DirectionLeft, Key.DirectionRight, Key.DirectionUp, Key.DirectionDown, Key.Menu) -> {
                    if (event.type == KeyEventType.KeyDown) {
                        when (event.key) {
                            Key.DirectionLeft -> moving = draft.shift(-1)
                            Key.DirectionRight -> moving = draft.shift(1)
                        }
                    }
                    true
                }
                !picking && event.key == Key.Menu && event.type == KeyEventType.KeyDown -> {
                    onSettings()
                    true
                }
                else -> false
            }
        },
    ) {
        wallpaper(highlight.takeIf { appBackground == null })
        AnimatedContent(
            targetState = appBackground,
            modifier = Modifier.fillMaxSize(),
            transitionSpec = {
                if (targetState == null) {
                    EnterTransition.None togetherWith fadeOut(tween(DashboardBackdropDurationMillis))
                } else {
                    (fadeIn(tween(DashboardBackdropDurationMillis)) togetherWith
                        ExitTransition.KeepUntilTransitionsFinished).apply { targetContentZIndex = 1f }
                }
            },
            label = "App background",
        ) { image ->
            if (image != null) {
                Image(image, null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
                WallpaperScrim(config.scrimMode)
            }
        }

        Column(Modifier.fillMaxSize()) {
            DashboardHeader(
                page, tabFocus, bodyFocusByPage, config, net, time, date,
                enabled = !picking && move == null,
                hasBody = { tab ->
                    when (tab) {
                        DashboardPage.Home -> true
                        DashboardPage.Apps -> visibleApps.isNotEmpty()
                        DashboardPage.Inputs -> sources.isNotEmpty()
                    }
                },
                onPage = { next ->
                    if (next == DashboardPage.Home && page != next &&
                        homeRow.layoutInfo.visibleItemsInfo.none { it.key == homeFocusKey }
                    ) {
                        homeRow.requestScrollToItem(homeFocusIndex)
                    }
                    page = next
                },
                onSettings = onSettings,
                modifier = Modifier.padding(horizontal = DashboardGutter),
            )
            val slideDistance = with(LocalDensity.current) { 24.dp.roundToPx() }
            AnimatedContent(
                targetState = page,
                modifier = Modifier.fillMaxWidth().weight(1f).clipToBounds(),
                transitionSpec = {
                    val direction = if (targetState.ordinal > initialState.ordinal) 1 else -1
                    val motion = tween<IntOffset>(TabTransitionDurationMillis)
                    val fade = tween<Float>(TabTransitionDurationMillis)
                    (slideInHorizontally(motion) { direction * slideDistance } + fadeIn(fade)) togetherWith
                        (slideOutHorizontally(motion) { -direction * slideDistance } + fadeOut(fade))
                },
                label = "Dashboard tabs",
            ) { shownPage ->
                val interactive = shownPage == page
                val showingPicker = shownPage == DashboardPage.Home && picking
                val shownBodyFocus = bodyFocusByPage.getValue(shownPage)
                val shownHeaderFocus = tabFocus.getValue(shownPage)
                BoxWithConstraints(Modifier.fillMaxSize()) {
                    val contentWidth = maxWidth - DashboardGutter * 2
                    val columnWidth = contentWidth / DashboardColumns
                    val tileWidth = columnWidth * .82f
                    val topOfCards = 69.dp
                    val heading = when {
                        showingPicker -> R.string.dashboard_add_favorites
                        shownPage == DashboardPage.Home -> R.string.dashboard_favorites
                        shownPage == DashboardPage.Apps -> R.string.cat_all_apps
                        else -> R.string.dashboard_signal_sources
                    }
                    Row(
                        Modifier.fillMaxWidth().padding(horizontal = DashboardGutter).height(topOfCards),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(32.dp),
                    ) {
                        Text(stringResource(heading), color = Color.White, fontSize = 20.sp)
                        if (move != null) {
                            Text(
                                stringResource(R.string.dashboard_moving),
                                Modifier.background(Color.White.copy(alpha = .10f), RoundedCornerShape(30.dp))
                                    .padding(horizontal = 14.dp, vertical = 5.dp),
                                color = DashboardMuted,
                                fontSize = 15.sp,
                            )
                        }
                    }
                    when {
                        showingPicker || shownPage == DashboardPage.Apps -> {
                            Column(
                                Modifier.fillMaxSize().padding(horizontal = DashboardGutter)
                                    .padding(top = topOfCards, bottom = if (showingPicker) DashboardFooterInset else 56.dp),
                            ) {
                                if (visibleApps.isEmpty()) {
                                    Text(stringResource(R.string.dashboard_no_apps), Modifier.weight(1f), color = DashboardMuted, fontSize = 20.sp)
                                } else {
                                    LazyVerticalGrid(
                                        columns = GridCells.Fixed(DashboardColumns),
                                        modifier = Modifier.fillMaxWidth().weight(1f),
                                        verticalArrangement = Arrangement.spacedBy(5.dp),
                                    ) {
                                        itemsIndexed(visibleApps, key = { _, app -> app.pkg }) { index, app ->
                                            val pinned = app.pkg in favoritePackages
                                            val focusModifier = Modifier
                                                .then(if (index == 0) Modifier.focusRequester(shownBodyFocus) else Modifier)
                                                .focusProperties {
                                                    if (index < DashboardColumns) up = if (showingPicker) FocusRequester.Cancel else shownHeaderFocus
                                                }
                                            DashboardTile(
                                                label = app.label,
                                                enabled = interactive,
                                                width = tileWidth,
                                                onClick = {
                                                    if (!showingPicker) Actions.launchApp(context, app.pkg)
                                                    else if (!pinned) {
                                                        pending = if (app.pkg in picked) pending - app.pkg else pending + app.pkg
                                                    }
                                                },
                                                focusModifier = focusModifier,
                                                onLongClick = if (showingPicker) null else {
                                                    { menu = OpenMenu(app, SystemClock.uptimeMillis()) }
                                                },
                                                color = app.tile,
                                                showLabel = config.showAppLabels,
                                                selection = if (showingPicker) pinned || app.pkg in picked else null,
                                            ) { DashboardBanner(app) }
                                        }
                                    }
                                }
                                if (showingPicker) {
                                    Row(horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                                        DashboardPill(
                                            stringResource(R.string.dashboard_add_count, picked.size),
                                            onClick = { addFavorites(picked); closePicker() },
                                            enabled = interactive && picked.isNotEmpty(),
                                        )
                                        DashboardPill(
                                            stringResource(R.string.cancel),
                                            onClick = ::closePicker,
                                            enabled = interactive,
                                            modifier = if (visibleApps.isEmpty()) Modifier.focusRequester(shownBodyFocus) else Modifier,
                                        )
                                    }
                                }
                            }
                        }
                        shownPage == DashboardPage.Inputs -> {
                            if (sources.isEmpty()) {
                                Text(
                                    stringResource(R.string.dashboard_no_inputs),
                                    Modifier.padding(start = DashboardGutter, top = topOfCards),
                                    color = DashboardMuted,
                                    fontSize = 20.sp,
                                )
                            } else {
                                LazyVerticalGrid(
                                    GridCells.Fixed(DashboardColumns),
                                    Modifier.fillMaxSize().padding(horizontal = DashboardGutter)
                                        .padding(top = topOfCards, bottom = 56.dp),
                                    verticalArrangement = Arrangement.spacedBy(5.dp),
                                ) {
                                    itemsIndexed(sources, key = { _, source -> source.id }) { index, source ->
                                        val label = source.label.ifBlank {
                                            when (source.type) {
                                                TvInputInfo.TYPE_HDMI -> "HDMI"
                                                TvInputInfo.TYPE_COMPOSITE, TvInputInfo.TYPE_COMPONENT -> "AV"
                                                else -> stringResource(R.string.dashboard_tv)
                                            }
                                        }
                                        DashboardTile(
                                            label = label,
                                            enabled = interactive,
                                            width = tileWidth,
                                            onClick = { activateInput(source) },
                                            focusModifier = Modifier.then(if (index == 0) Modifier.focusRequester(shownBodyFocus) else Modifier)
                                                .focusProperties { if (index < DashboardColumns) up = shownHeaderFocus },
                                            color = DashboardPanel.copy(alpha = .86f),
                                        ) { SourceTile(source, label) }
                                    }
                                }
                            }
                        }
                        else -> {
                            val startInsetPx = with(LocalDensity.current) { DashboardGutter.roundToPx().toFloat() }
                            val scrollSpec = remember(startInsetPx) { HomeRowScroll(startInsetPx) }
                            CompositionLocalProvider(LocalBringIntoViewSpec provides scrollSpec) {
                                LazyRow(
                                    modifier = Modifier.fillMaxWidth().padding(top = topOfCards),
                                    state = homeRow,
                                    contentPadding = PaddingValues(
                                        start = DashboardGutter,
                                        end = maxWidth - DashboardGutter - columnWidth,
                                    ),
                                ) {
                                    items(homeApps, key = { it.pkg }) { app ->
                                        val focusModifier = Modifier
                                            .then(if (app.pkg == homeFocusKey) Modifier.focusRequester(shownBodyFocus) else Modifier)
                                            .then(if (app.pkg == move?.pkg) Modifier.focusRequester(movingFocus) else Modifier)
                                            .focusProperties {
                                                up = shownHeaderFocus
                                                down = if (move == null) openFocus else FocusRequester.Cancel
                                                if (app.pkg == homeApps.firstOrNull()?.pkg) left = FocusRequester.Cancel
                                            }
                                        DashboardTile(
                                            label = app.label,
                                            width = tileWidth,
                                            enabled = interactive,
                                            onClick = { Actions.launchApp(context, app.pkg) },
                                            modifier = Modifier.width(columnWidth),
                                            focusModifier = focusModifier,
                                            color = app.tile,
                                            onLongClick = { menu = OpenMenu(app, SystemClock.uptimeMillis()) },
                                            onFocused = { homeSelection = app.pkg },
                                            showLabel = config.showAppLabels,
                                            moving = app.pkg == move?.pkg,
                                        ) { DashboardBanner(app) }
                                    }
                                    if (move == null) item(key = AddFavoriteKey) {
                                        DashboardTile(
                                            label = stringResource(R.string.dashboard_add_apps),
                                            width = tileWidth,
                                            enabled = interactive,
                                            onClick = ::openPicker,
                                            modifier = Modifier.width(columnWidth),
                                            focusModifier = Modifier.then(if (homeFocusKey == AddFavoriteKey) Modifier.focusRequester(shownBodyFocus) else Modifier)
                                                .focusProperties {
                                                    up = shownHeaderFocus
                                                    down = FocusRequester.Cancel
                                                    right = FocusRequester.Cancel
                                                    if (homeApps.isEmpty()) left = FocusRequester.Cancel
                                                },
                                            color = Color.White.copy(alpha = .09f),
                                            showLabel = false,
                                            onFocused = { homeSelection = AddFavoriteKey },
                                        ) { DashboardPlus(Modifier.align(Alignment.Center)) }
                                    }
                                }
                            }
                            val artworkSize = (contentWidth * .32f).coerceAtMost(maxHeight * .60f)
                            val artworkSizePx = with(LocalDensity.current) { artworkSize.roundToPx() }
                            val artwork by produceState<ImageBitmap?>(null, featured, artworkSizePx, showAppArtwork) {
                                value = featured?.takeIf { showAppArtwork }?.let { app ->
                                    AppRepository.loadFeaturedIcon(context, app, artworkSizePx) ?: app.icon ?: app.banner
                                }
                            }
                            Crossfade(
                                targetState = artwork.takeIf { showAppArtwork },
                                modifier = Modifier.align(Alignment.BottomEnd)
                                    .padding(end = DashboardGutter + contentWidth * .10f, bottom = maxHeight * .17f)
                                    .size(artworkSize),
                                animationSpec = tween(DashboardBackdropDurationMillis),
                                label = "Featured app artwork",
                            ) { artwork ->
                                if (artwork != null) {
                                    Image(artwork, null, Modifier.fillMaxSize(), contentScale = ContentScale.Fit)
                                }
                            }
                            HomeDetails(
                                app = featured,
                                empty = favorites.isEmpty(),
                                canAdd = canAdd,
                                move = move,
                                openFocus = openFocus,
                                enabled = interactive,
                                onOpen = { featured?.let { Actions.launchApp(context, it.pkg) } },
                                onMenu = { featured?.let { menu = OpenMenu(it, null) } },
                                modifier = Modifier.align(Alignment.BottomStart)
                                    .padding(start = DashboardGutter, bottom = DashboardFooterInset)
                                    .width(contentWidth * .52f),
                            )
                        }
                    }
                    Footer(
                        page = shownPage,
                        picking = showingPicker,
                        moving = move != null,
                        empty = favorites.isEmpty(),
                        featured = featured != null,
                        menuOpen = menu != null,
                        modifier = Modifier.align(Alignment.BottomEnd)
                            .padding(end = DashboardGutter, bottom = DashboardFooterInset),
                    )
                }
            }
        }

        menu?.let { opened ->
            val app = opened.app
            fun action(@StringRes label: Int, icon: androidx.compose.ui.graphics.vector.ImageVector, onClick: () -> Unit) =
                MenuEntry(context.getString(label), icon) {
                    menu = null
                    onClick()
                }

            val items = buildList {
                if (page == DashboardPage.Home) {
                    add(action(R.string.menu_move, AppIcons.Move) {
                        moving = FavoriteMove(app.pkg, favorites.map { it.pkg })
                    })
                }
                if (app.pkg in favoritePackages) {
                    add(action(R.string.dashboard_remove_favorite, AppIcons.StarOff) { removeFavorite(app.pkg) })
                } else {
                    add(action(R.string.dashboard_add_favorites, AppIcons.Star) { addFavorites(listOf(app.pkg)) })
                }
                add(action(R.string.menu_uninstall, AppIcons.Delete) { Actions.uninstall(context, app.pkg) })
            }
            DashboardMenu(app, items, opened.heldAt, onDismiss = { menu = null })
        }
    }
}

@Composable
private fun DashboardHeader(
    page: DashboardPage,
    tabFocus: Map<DashboardPage, FocusRequester>,
    bodyFocusByPage: Map<DashboardPage, FocusRequester>,
    config: LauncherConfig,
    net: NetStatus,
    time: String,
    date: String,
    enabled: Boolean,
    hasBody: (DashboardPage) -> Boolean,
    onPage: (DashboardPage) -> Unit,
    onSettings: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    Row(
        modifier.fillMaxWidth().height(60.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Row(horizontalArrangement = Arrangement.spacedBy(18.dp), verticalAlignment = Alignment.CenterVertically) {
            DashboardPage.entries.forEach { tab ->
                val active = tab == page
                val bodyFocus = bodyFocusByPage.getValue(tab)
                var focused by remember { mutableStateOf(false) }
                val fill by animateColorAsState(
                    if (focused) Color(0xE6484B5A) else Color.Transparent,
                    animationSpec = tween(DashboardFocusDurationMillis),
                    label = "Tab focus",
                )
                DashboardButton(
                    onClick = {
                        onPage(tab)
                        if (hasBody(tab)) runCatching { bodyFocus.requestFocus() }
                    },
                    modifier = Modifier.focusRequester(tabFocus.getValue(tab))
                        .focusProperties { if (hasBody(tab)) down = bodyFocus }
                        .onFocusChanged {
                            focused = it.isFocused
                            if (focused) onPage(tab)
                        }
                        .semantics { selected = active },
                    enabled = enabled,
                    background = fill,
                    focusedBackground = fill,
                ) {
                    Text(
                        stringResource(tab.label),
                        Modifier.padding(horizontal = 17.dp, vertical = 7.dp),
                        color = if (focused || active) Color.White else DashboardMuted,
                        fontSize = 19.sp,
                        fontWeight = if (active) FontWeight.Bold else FontWeight.Normal,
                    )
                }
            }
        }
        Row(
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            if (config.showStatusBar) {
                if (config.showVpnButton && (config.vpnApp.isNotBlank() || net.vpn)) {
                    DashboardButton(
                        onClick = { if (config.vpnApp.isBlank()) Actions.openVpnSettings(context) else Actions.launchApp(context, config.vpnApp) },
                        modifier = Modifier.size(42.dp),
                        enabled = enabled,
                        background = Color.Transparent,
                    ) { Icon(AppIcons.Vpn, "VPN", Modifier.align(Alignment.Center).size(19.dp)) }
                }
                DashboardButton(
                    onClick = { Actions.openNetworkSettings(context) },
                    modifier = Modifier.size(42.dp),
                    enabled = enabled,
                    background = Color.Transparent,
                ) {
                    val networkIcon = when {
                        net.ethernet -> AppIcons.Ethernet
                        net.wifi -> AppIcons.Wifi
                        else -> AppIcons.WifiOff
                    }
                    Icon(networkIcon, stringResource(R.string.dashboard_network), Modifier.align(Alignment.Center).size(19.dp))
                }
            }
            DashboardButton(onSettings, Modifier.size(44.dp), enabled = enabled, background = Color.Transparent) {
                Icon(AppIcons.Gear, stringResource(R.string.settings_title), Modifier.align(Alignment.Center).size(25.dp))
            }
            if (config.showStatusBar) {
                Text(
                    if (date.isBlank()) time else "$date  $time",
                    color = Color.White, fontSize = 19.sp, fontWeight = FontWeight.Medium,
                )
            }
        }
    }
}

@Composable
private fun HomeDetails(
    app: AppEntry?,
    empty: Boolean,
    canAdd: Boolean,
    move: FavoriteMove?,
    openFocus: FocusRequester,
    enabled: Boolean,
    onOpen: () -> Unit,
    onMenu: () -> Unit,
    modifier: Modifier,
) {
    Column(modifier, verticalArrangement = Arrangement.spacedBy(8.dp)) {
        if (app == null) {
            Text(
                stringResource(if (empty) R.string.dashboard_empty_favorites else R.string.dashboard_add_apps),
                color = Color.White, fontSize = 46.sp, lineHeight = 53.sp,
            )
            Text(
                stringResource(when {
                    !canAdd -> R.string.dashboard_no_more_favorites
                    empty -> R.string.dashboard_empty_favorites_hint
                    else -> R.string.dashboard_add_apps_hint
                }),
                color = DashboardMuted,
                fontSize = 20.sp,
                maxLines = 2,
            )
            return@Column
        }
        Text(
            app.label, color = Color.White, fontSize = 58.sp, lineHeight = 65.sp,
            maxLines = 2, overflow = TextOverflow.Ellipsis,
        )
        if (app.description.isNotBlank()) {
            Text(app.description, color = DashboardMuted, fontSize = 20.sp, maxLines = 2, overflow = TextOverflow.Ellipsis)
        }
        if (move != null) {
            val position = move.order.indexOf(move.pkg)
            Column(Modifier.padding(top = 16.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(stringResource(R.string.dashboard_favorite_position), color = DashboardMuted, fontSize = 15.sp)
                Text(stringResource(R.string.dashboard_position_of, position + 1, move.order.size), color = Color.White, fontSize = 22.sp)
                Row(horizontalArrangement = Arrangement.spacedBy(5.dp)) {
                    repeat(move.order.size.coerceAtMost(12)) { index ->
                        val segment = position * move.order.size.coerceAtMost(12) / move.order.size
                        Box(Modifier.width(22.dp).height(3.dp).background(if (index == segment) Color.White else Color.White.copy(alpha = .25f)))
                    }
                }
            }
        } else {
            Row(
                Modifier.padding(top = 30.dp),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                DashboardPill(stringResource(R.string.menu_open), onOpen, Modifier.focusRequester(openFocus), enabled = enabled)
                DashboardButton(onMenu, Modifier.size(45.dp), enabled = enabled) {
                    Icon(AppIcons.More, stringResource(R.string.dashboard_actions), Modifier.align(Alignment.Center).size(21.dp))
                }
            }
        }
    }
}

@Composable
private fun SourceTile(source: TvSource, label: String) {
    val status = when (source.state) {
        TvInputManager.INPUT_STATE_CONNECTED -> R.string.dashboard_input_connected
        TvInputManager.INPUT_STATE_CONNECTED_STANDBY -> R.string.dashboard_input_standby
        TvInputManager.INPUT_STATE_DISCONNECTED -> R.string.dashboard_input_disconnected
        else -> if (source.passthrough) null else R.string.dashboard_input_tuner
    }
    Column(
        Modifier.fillMaxSize().padding(horizontal = 14.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp, Alignment.CenterVertically),
    ) {
        Row(
            horizontalArrangement = Arrangement.spacedBy(9.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            val icon = when (source.type) {
                TvInputInfo.TYPE_HDMI -> AppIcons.Hdmi
                TvInputInfo.TYPE_COMPOSITE, TvInputInfo.TYPE_COMPONENT -> AppIcons.Av
                else -> AppIcons.Tv
            }
            Icon(icon, null, Modifier.size(25.dp), tint = Color.White)
            Text(label, color = Color.White, fontSize = 17.sp, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        if (status != null) {
            Row(
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                if (source.state == TvInputManager.INPUT_STATE_CONNECTED) {
                    Box(Modifier.size(6.dp).clip(RoundedCornerShape(50)).background(Color(0xFF72D483)))
                }
                Text(stringResource(status), color = DashboardMuted, fontSize = 13.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
        }
    }
}

@Composable
private fun Footer(
    page: DashboardPage,
    picking: Boolean,
    moving: Boolean,
    empty: Boolean,
    featured: Boolean,
    menuOpen: Boolean,
    modifier: Modifier,
) {
    val choose = stringResource(R.string.dashboard_choose)
    val hints = when {
        menuOpen -> arrayOf(
            "↑ ↓" to choose,
            "OK" to stringResource(R.string.dashboard_confirm),
            "↩" to stringResource(R.string.menu_close),
        )
        picking -> arrayOf(
            "← ↑ ↓ →" to choose,
            "OK" to stringResource(R.string.dashboard_mark),
            "↩" to stringResource(R.string.cancel),
        )
        moving -> arrayOf(
            "← →" to stringResource(R.string.menu_move),
            "OK" to stringResource(R.string.dashboard_save),
            "↩" to stringResource(R.string.cancel),
        )
        page == DashboardPage.Apps -> arrayOf(
            "← ↑ ↓ →" to choose,
            "OK" to stringResource(R.string.menu_open),
            "OK" to stringResource(R.string.dashboard_hold_for_menu),
        )
        page == DashboardPage.Inputs -> arrayOf(
            "← ↑ ↓ →" to choose,
            "OK" to stringResource(R.string.dashboard_switch_input),
        )
        empty -> arrayOf("↑" to stringResource(R.string.dashboard_tabs), "OK" to stringResource(R.string.dashboard_add))
        featured -> arrayOf(
            "← →" to choose,
            "↓" to stringResource(R.string.dashboard_actions),
            "OK" to stringResource(R.string.menu_open),
        )
        else -> arrayOf("← →" to choose, "OK" to stringResource(R.string.dashboard_add))
    }
    DashboardHints(*hints, modifier = modifier)
}
