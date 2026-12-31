package com.livingroom.launcher

import android.content.Intent
import android.net.Uri
import android.provider.Settings
import android.text.format.DateFormat
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.Crossfade
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.focusGroup
import androidx.compose.foundation.gestures.BringIntoViewSpec
import androidx.compose.foundation.gestures.LocalBringIntoViewSpec
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.focusRestorer
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.tv.material3.ClickableSurfaceDefaults
import androidx.tv.material3.Icon
import androidx.tv.material3.Surface
import androidx.tv.material3.Text
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlin.math.abs

private const val DOCK_SIZE = 6
private const val GRID_COLUMNS = 6
private const val SLIDE_MS = 9_000L
private const val AMBIENT_AFTER_MS = 4 * 60_000L

private enum class Panel { None, Weather, Notes, Controls }

@OptIn(ExperimentalFoundationApi::class)
@Composable
fun HomeScreen(
    state: HomeState,
    notes: List<Note>,
    nowPlaying: NowPlaying?,
    actions: HomeActions,
) {
    val context = LocalContext.current
    var focusedApp by remember { mutableStateOf<AppEntry?>(null) }
    var panel by remember { mutableStateOf(Panel.None) }
    var appMenu by remember { mutableStateOf<AppEntry?>(null) }
    var itemMenu by remember { mutableStateOf<ShelfItem?>(null) }
    // Move mode: chosen from a tile's menu, then the D-pad shifts it and OK drops it
    var moving by remember { mutableStateOf<String?>(null) }
    var dropPending by remember { mutableStateOf(false) }
    var refocusToggle by remember { mutableStateOf(false) }
    // Set when a menu choice takes the focused tile away (hidden, or moved in or out of the dock)
    var refocusDock by remember { mutableStateOf(false) }
    // True while focus is on the first screen (widgets, hero, dock); false in the rows and All apps below
    var onTop by remember { mutableStateOf(true) }
    val scroll = rememberScrollState()
    val scope = rememberCoroutineScope()
    val firstDock = remember { FocusRequester() }
    val heroButton = remember { FocusRequester() }
    val reduce = reduceMotion()

    fun toTop() {
        onTop = true
        scope.launch { scroll.animateScrollTo(0) }
    }

    fun goHome() {
        panel = Panel.None
        appMenu = null
        itemMenu = null
        moving = null
        toTop()
        runCatching { firstDock.requestFocus() }
    }
    // Back closes whatever is open; otherwise it returns to the dock from anywhere
    BackHandler {
        when {
            moving != null -> moving = null
            panel != Panel.None -> panel = Panel.None
            else -> goHome()
        }
    }
    LaunchedEffect(state.homePresses) { if (state.homePresses > 0) goHome() }

    val all = state.apps.orEmpty()
    val installedDock = remember(all, state.dockKeys) { (state.dockKeys ?: DOCK).filter { k -> all.any { it.key == k } }.take(DOCK_SIZE) }
    val dock = remember(all, installedDock) { all.filter { it.key in installedDock } }
    val rest = remember(all, dock) { all - dock.toSet() }

    // Moves the tile one step (or a grid row) within its own list; the dock only moves sideways
    fun move(step: Int) {
        val id = moving ?: return
        val inDock = dock.any { it.key == id }
        val list = (if (inDock) dock else rest).toMutableList()
        val i = list.indexOfFirst { it.key == id }
        val j = i + step
        if (i < 0 || j !in list.indices || !list[j].movable || (inDock && abs(step) > 1)) return
        list.add(j, list.removeAt(i))
        actions.reorder((if (inDock) list + rest else dock + list).map { it.key })
    }

    // Top shelf: part-watched first, then what's new
    val hero = remember(state.shelf, state.latest) { state.shelf.take(5) + state.latest.filter { n -> state.shelf.none { it.showId == n.showId } }.take(3) }
    var heroIndex by remember(hero) { mutableIntStateOf(0) }
    var rowItem by remember(state.shelf, state.latest) { mutableStateOf<ShelfItem?>(null) }
    val item = hero.getOrNull(heroIndex)
    val appMode = focusedApp?.let { it.key !in SHADDAI_TV_PACKAGES } ?: false
    var heroFocused by remember { mutableStateOf(false) }

    // Turns by itself only while the dock has focus: never while someone is reading towards a button
    LaunchedEffect(hero, heroFocused, appMode, onTop, state.resumed, state.ambient, reduce) {
        if (hero.size < 2 || heroFocused || appMode || !onTop || !state.resumed || state.ambient || reduce) return@LaunchedEffect
        while (true) {
            delay(SLIDE_MS)
            val next = (heroIndex + 1) % hero.size
            withContext(Dispatchers.IO) { loadImage(hero[next].backdropUrl) } // warm the cache so the turn is one clean fade
            heroIndex = next
        }
    }
    val busy = panel != Panel.None || appMenu != null || itemMenu != null || moving != null
    LaunchedEffect(state.lastInput, state.resumed, busy) {
        if (!state.resumed || busy) return@LaunchedEffect
        delay(AMBIENT_AFTER_MS)
        state.ambient = true
    }

    val backdrop = rememberImage(item?.backdropUrl)
    val rowBackdrop = rememberImage(rowItem?.backdropUrl)
    val wallSource = if (appMode) focusedApp?.banner else if (!onTop && rowBackdrop != null) rowBackdrop else backdrop
    // Blur off the main thread so rapid D-pad moves stay smooth; the old wallpaper stays until the new one is ready
    val wall by produceState<ImageBitmap?>(null, wallSource) {
        wallSource?.let { src -> value = withContext(Dispatchers.Default) { blurred(src.asAndroidBitmap(), if (appMode) 4 else 32).asImageBitmap() } }
    }

    val density = LocalDensity.current
    // The page snaps: the first screen is always at rest at the top, rows below sit a third of the way down
    val pageSpec =
        remember {
            object : BringIntoViewSpec {
                override fun calculateScrollDistance(
                    offset: Float,
                    size: Float,
                    containerSize: Float,
                ) = if (onTop) 0f else offset - containerSize * .3f
            }
        }
    val rowSpec =
        remember(density) {
            val edge = with(density) { Gutter.toPx() }
            object : BringIntoViewSpec {
                override fun calculateScrollDistance(
                    offset: Float,
                    size: Float,
                    containerSize: Float,
                ) = when {
                    offset < edge -> offset - edge
                    offset + size > containerSize - edge -> offset + size - (containerSize - edge)
                    else -> 0f
                }
            }
        }

    BoxWithConstraints(
        Modifier.fillMaxSize().background(Ink0).onPreviewKeyEvent { e ->
            if (moving == null) return@onPreviewKeyEvent false
            val down = e.type == KeyEventType.KeyDown
            when (e.key) {
                Key.DirectionLeft -> if (down) move(-1)
                Key.DirectionRight -> if (down) move(1)
                Key.DirectionUp -> if (down) move(-GRID_COLUMNS)
                Key.DirectionDown -> if (down) move(GRID_COLUMNS)
                // Drop on the release of a fresh press; the release of the press that chose "Move" is ignored
                Key.DirectionCenter, Key.Enter ->
                    if (down && e.nativeKeyEvent.repeatCount == 0) {
                        dropPending = true
                    } else if (!down && dropPending) {
                        dropPending = false
                        moving = null
                    }
                else -> return@onPreviewKeyEvent false
            }
            true
        },
    ) {
        val screen = maxHeight
        val fadeDistance = with(density) { 260.dp.toPx() }
        Crossfade(wall, animationSpec = tween(if (reduce) 0 else 600), label = "wall") { w ->
            if (w != null) Image(w, null, contentScale = ContentScale.Crop, alpha = .45f, modifier = Modifier.fillMaxSize())
        }
        // Edge-to-edge artwork behind the first screen; it stays put and fades as the page scrolls away
        Box(Modifier.fillMaxSize().graphicsLayer { alpha = 1f - (scroll.value / fadeDistance).coerceIn(0f, 1f) }) {
            Crossfade(if (appMode) null else backdrop, animationSpec = tween(if (reduce) 0 else 900), label = "hero") { art ->
                if (art != null) Image(art, null, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize())
            }
            // Scrims keep text readable over any artwork
            Box(Modifier.fillMaxSize().background(Brush.horizontalGradient(0f to Ink0.copy(alpha = .82f), .4f to Ink0.copy(alpha = .45f), .7f to Color.Transparent)))
            Box(Modifier.fillMaxSize().background(Brush.verticalGradient(0f to Ink0.copy(alpha = .5f), .2f to Color.Transparent, .5f to Color.Transparent, 1f to Ink0.copy(alpha = .92f))))
        }

        CompositionLocalProvider(LocalBringIntoViewSpec provides pageSpec) {
            Column(Modifier.fillMaxSize().verticalScroll(scroll)) {
                Box(Modifier.fillMaxWidth().height(screen).graphicsLayer { alpha = 1f - (scroll.value / fadeDistance).coerceIn(0f, 1f) }) {
                    Image(painterResource(R.drawable.shaddaitv_lockup), "ShaddaiTV", modifier = Modifier.padding(start = Gutter, top = 38.dp).height(28.dp))
                    Box(Modifier.align(Alignment.BottomStart).padding(start = Gutter, end = Gutter, bottom = 194.dp).onFocusChanged { heroFocused = it.hasFocus }) {
                        if (appMode) {
                            AppShelf(focusedApp!!)
                        } else {
                            Hero(
                                item = item,
                                state = state,
                                actions = actions,
                                button = heroButton,
                                onFocus = {
                                    focusedApp = null
                                    toTop()
                                },
                            )
                        }
                    }
                    if (!appMode && hero.size > 1) {
                        Dots(hero.size, heroIndex, Modifier.align(Alignment.BottomEnd).padding(end = Gutter, bottom = 206.dp))
                    }

                    Row(
                        horizontalArrangement = Arrangement.spacedBy(20.dp),
                        modifier =
                            Modifier
                                .align(Alignment.BottomCenter)
                                .padding(bottom = 20.dp)
                                .background(GlassFill, RoundedCornerShape(32.dp))
                                .border(1.dp, GlassEdge, RoundedCornerShape(32.dp))
                                .padding(start = 28.dp, end = 28.dp, top = 22.dp, bottom = 12.dp)
                                .focusRestorer(firstDock)
                                .focusGroup(),
                    ) {
                        dock.forEachIndexed { i, app ->
                            key(app.key) {
                                Tile(
                                    app = app,
                                    width = 164.dp,
                                    onFocus = {
                                        focusedApp = app
                                        rowItem = null
                                        toTop()
                                    },
                                    onClick = { actions.open(app) },
                                    onLongClick = { appMenu = app },
                                    moving = moving == app.key,
                                    cardModifier =
                                        Modifier
                                            .then(if (i == 0) Modifier.focusRequester(firstDock) else Modifier)
                                            // Up from ShaddaiTV goes to its buttons, not across to the clock
                                            .then(if (app.key in SHADDAI_TV_PACKAGES) Modifier.focusProperties { up = heroButton } else Modifier),
                                )
                            }
                        }
                    }
                }

                val below: () -> Unit = {
                    onTop = false
                    focusedApp = null
                }
                CompositionLocalProvider(LocalBringIntoViewSpec provides rowSpec) {
                    MediaRow(stringResource(R.string.continue_watching), state.shelf, 268.dp, 16f / 9f, { below(); rowItem = it }, { actions.launch(it.resumeIntent()) }, { itemMenu = it })
                    MediaRow(stringResource(R.string.new_in_library), state.latest, 158.dp, 2f / 3f, { below(); rowItem = it }, { actions.launch(it.detailsIntent()) }, null)
                }
                AllApps(
                    apps = rest,
                    onFocus = {
                        below()
                        rowItem = null
                    },
                    onOpen = {
                        if (it.launch.action == ACTION_TOGGLE_HIDDEN) refocusToggle = true
                        actions.open(it)
                    },
                    onLongClick = { appMenu = it },
                    moving = moving,
                    refocusToggle = refocusToggle,
                    onRefocused = { refocusToggle = false },
                )
            }
        }

        val scrolledAway by remember { derivedStateOf { scroll.value > 120 } }
        val widgetsAlpha by animateFloatAsState(if (scrolledAway) 0f else 1f, tween(if (reduce) 0 else 250), label = "widgets")
        Widgets(
            state = state,
            notes = notes,
            nowPlaying = nowPlaying,
            onToggle = { panel = if (panel == it) Panel.None else it },
            onFocus = ::toTop,
            modifier = Modifier.align(Alignment.TopEnd).padding(top = 32.dp, end = Gutter).graphicsLayer { alpha = widgetsAlpha },
        )
        if (moving != null) {
            Label(
                "Move with the arrow keys, press OK to drop",
                17.sp,
                Modifier.align(Alignment.TopCenter).padding(top = 96.dp).background(Fg, Pill).padding(horizontal = 22.dp, vertical = 10.dp),
                color = Ink0,
            )
        }
        when (panel) {
            Panel.Weather -> WeatherPanel(state.weather, Modifier.align(Alignment.TopEnd).padding(top = 88.dp, end = Gutter))
            Panel.Notes -> NotesPanel(notes, Modifier.align(Alignment.TopEnd).padding(top = 88.dp, end = Gutter))
            Panel.Controls -> ControlCentre(state, actions) { panel = Panel.None }
            Panel.None -> {}
        }
        AnimatedVisibility(state.ambient, enter = fadeIn(tween(if (reduce) 0 else 1200)), exit = fadeOut(tween(if (reduce) 0 else 250))) {
            Ambient(remember(hero, state.latest) { (hero + state.latest).filter { it.backdropUrl != null }.distinctBy { it.backdropUrl } }, state.weather.firstOrNull())
        }
    }

    appMenu?.let { app ->
        val inDock = app.key in installedDock
        OptionsMenu(
            title = app.label,
            subtitle = if (app.movable && !inDock && installedDock.size >= DOCK_SIZE) "The Dock is full. Remove an app from it to add this one." else null,
            onDismiss = { appMenu = null },
            options =
                buildList {
                    add(MenuOption(context.getString(R.string.open)) { actions.open(app) })
                    if (app.movable) {
                        add(MenuOption(context.getString(R.string.move)) { moving = app.key })
                        if (inDock) {
                            add(
                                MenuOption(context.getString(R.string.remove_from_dock)) {
                                    refocusDock = true
                                    actions.setDock(installedDock - app.key)
                                },
                            )
                        } else if (installedDock.size < DOCK_SIZE) {
                            add(
                                MenuOption(context.getString(R.string.add_to_dock)) {
                                    refocusDock = true
                                    actions.reorder((dock.map { it.key } + app.key + rest.map { it.key }).distinct())
                                    actions.setDock(installedDock + app.key)
                                },
                            )
                        }
                        add(
                            MenuOption(context.getString(if (app.hidden) R.string.unhide else R.string.hide)) {
                                refocusDock = true
                                actions.setHidden(app.key, !app.hidden)
                            },
                        )
                        val page = Uri.fromParts("package", app.key, null)
                        add(MenuOption(context.getString(R.string.app_info)) { actions.launch(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, page)) })
                        if (!app.system) add(MenuOption(context.getString(R.string.uninstall)) { actions.launch(Intent(Intent.ACTION_DELETE, page)) })
                    }
                },
        )
    }
    itemMenu?.let { entry ->
        OptionsMenu(
            title = entry.title,
            subtitle = listOfNotNull(entry.episodeLine, entry.episodeTitle).joinToString(" · ").ifEmpty { null },
            onDismiss = { itemMenu = null },
            options =
                listOf(
                    MenuOption(context.getString(R.string.resume)) { actions.launch(entry.resumeIntent()) },
                    MenuOption(context.getString(R.string.from_beginning)) { actions.launch(entry.resumeIntent(fromMs = 0)) },
                    MenuOption(context.getString(R.string.go_to_page)) { actions.launch(entry.detailsIntent()) },
                ),
        )
    }

    LaunchedEffect(dock.isNotEmpty()) {
        if (dock.isNotEmpty()) {
            withFrameNanos { } // let the dock lay out before focusing it
            runCatching { firstDock.requestFocus() }
        }
    }
    LaunchedEffect(all, installedDock) {
        if (refocusDock) {
            refocusDock = false
            withFrameNanos { }
            goHome()
        }
    }
}

@Composable
private fun Hero(
    item: ShelfItem?,
    state: HomeState,
    actions: HomeActions,
    button: FocusRequester,
    onFocus: () -> Unit,
) {
    val context = LocalContext.current
    Column(Modifier.widthIn(max = 640.dp)) {
        if (item == null) {
            if (!state.shelfLoaded) return@Column // still asking the server; say nothing rather than flash a message
            val offline = state.server == Server.Offline
            Label(if (offline) "Can't reach your server" else "Nothing to resume", 48.sp, weight = FontWeight.ExtraBold)
            Label(
                if (offline) "Your shows will be back when this TV can reach it. Check that Tailscale is connected." else "Start something in ShaddaiTV and it appears here.",
                18.sp,
                Modifier.padding(top = 10.dp),
                weight = FontWeight.Medium,
                color = Fg2,
                maxLines = 2,
                lineHeight = 26.sp,
            )
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp), modifier = Modifier.padding(top = 20.dp)) {
                val tailscale = remember { tailscaleIntent(context) }
                if (offline && tailscale != null) {
                    PillButton(stringResource(R.string.open_tailscale), { actions.launch(tailscale) }, onFocus, Modifier.focusRequester(button))
                    PillButton(stringResource(R.string.try_again), actions.refresh, onFocus)
                } else {
                    PillButton(stringResource(R.string.try_again), actions.refresh, onFocus, Modifier.focusRequester(button))
                }
            }
            return@Column
        }
        Label(stringResource(if (item.isNew) R.string.new_in_library else R.string.continue_watching), 16.sp, color = BlueLight)
        Label(item.title, 56.sp, Modifier.padding(top = 6.dp), weight = FontWeight.ExtraBold, maxLines = 2, lineHeight = 60.sp)
        Row(horizontalArrangement = Arrangement.spacedBy(16.dp), modifier = Modifier.padding(top = 10.dp)) {
            item.episodeLine?.let { Label(it, 17.sp, weight = FontWeight.SemiBold) }
            item.minutesLeft?.takeIf { !item.isNew }?.let { Label("$it min left", 17.sp, weight = FontWeight.SemiBold) }
            item.episodeTitle?.let { Label(it, 17.sp, weight = FontWeight.SemiBold, color = Fg2) }
        }
        item.overview?.let { Label(it, 16.sp, Modifier.padding(top = 8.dp).widthIn(max = 560.dp), weight = FontWeight.Medium, color = Fg2, maxLines = 2, lineHeight = 24.sp) }
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp), modifier = Modifier.padding(top = 20.dp)) {
            if (item.isNew) {
                PillButton(stringResource(R.string.open), { actions.launch(item.detailsIntent()) }, onFocus, Modifier.focusRequester(button))
            } else {
                PillButton(stringResource(R.string.resume), { actions.launch(item.resumeIntent()) }, onFocus, Modifier.focusRequester(button), R.drawable.ic_play)
                PillButton(stringResource(R.string.go_to_page), { actions.launch(item.detailsIntent()) }, onFocus)
            }
        }
    }
}

@Composable
private fun AppShelf(app: AppEntry) {
    Column {
        Label(app.label, 64.sp, weight = FontWeight.ExtraBold, lineHeight = 70.sp)
        Label("Press OK to open, or hold it for options", 17.sp, Modifier.padding(top = 6.dp, bottom = 4.dp), weight = FontWeight.SemiBold, color = Fg2)
    }
}

@Composable
private fun Dots(
    count: Int,
    current: Int,
    modifier: Modifier,
) {
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = modifier) {
        repeat(count) { i -> Box(Modifier.size(8.dp).background(Fg.copy(alpha = if (i == current) 1f else .35f), Pill)) }
    }
}

@Composable
private fun MediaRow(
    title: String,
    items: List<ShelfItem>,
    width: Dp,
    aspect: Float,
    onFocus: (ShelfItem) -> Unit,
    onOpen: (ShelfItem) -> Unit,
    onLongClick: ((ShelfItem) -> Unit)?,
) {
    if (items.isEmpty()) return
    val first = remember { FocusRequester() }
    Column(Modifier.padding(top = 28.dp)) {
        Label(title, 24.sp, Modifier.padding(start = Gutter), weight = FontWeight.ExtraBold)
        LazyRow(
            horizontalArrangement = Arrangement.spacedBy(24.dp),
            contentPadding = PaddingValues(horizontal = Gutter, vertical = 20.dp),
            modifier = Modifier.focusRestorer(first),
        ) {
            itemsIndexed(items, key = { _, it -> it.itemId }) { i, item ->
                var focused by remember { mutableStateOf(false) }
                val art = rememberImage(item.stillUrl)
                Column(Modifier.width(width)) {
                    FocusCard(
                        label = listOfNotNull(item.title, item.episodeLine).joinToString(", "),
                        onClick = { onOpen(item) },
                        onLongClick = onLongClick?.let { { it(item) } },
                        onFocus = { onFocus(item) },
                        onFocusState = { focused = it },
                        modifier = Modifier.then(if (i == 0) Modifier.focusRequester(first) else Modifier).fillMaxWidth().aspectRatio(aspect),
                    ) {
                        if (art != null) Image(art, null, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize())
                        item.progress?.takeIf { !item.isNew }?.let { p ->
                            Box(
                                Modifier
                                    .align(Alignment.BottomCenter)
                                    .padding(start = 12.dp, end = 12.dp, bottom = 11.dp)
                                    .fillMaxWidth()
                                    .height(5.dp)
                                    .background(Color.White.copy(alpha = .35f), Pill),
                            ) { Box(Modifier.fillMaxHeight().fillMaxWidth(p.coerceIn(0, 100) / 100f).background(Fg, Pill)) }
                        }
                    }
                    Label(item.title, 16.sp, Modifier.padding(top = 16.dp), color = if (focused) Fg else Fg2)
                    item.episodeLine?.let { Label(it, 14.sp, weight = FontWeight.SemiBold, color = Fg2) }
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun AllApps(
    apps: List<AppEntry>,
    onFocus: (AppEntry) -> Unit,
    onOpen: (AppEntry) -> Unit,
    onLongClick: (AppEntry) -> Unit,
    moving: String?,
    refocusToggle: Boolean,
    onRefocused: () -> Unit,
) {
    val last = remember { FocusRequester() }
    // The list reloads after the hidden-apps toggle and drops focus; put it back on the toggle (the last tile)
    LaunchedEffect(apps) {
        if (refocusToggle) {
            withFrameNanos { }
            runCatching { last.requestFocus() }
            onRefocused()
        }
    }
    Column(Modifier.padding(start = Gutter, end = Gutter, top = 20.dp, bottom = 48.dp)) {
        Label(stringResource(R.string.all_apps), 24.sp, weight = FontWeight.ExtraBold)
        val lastRowStart = (apps.lastIndex / GRID_COLUMNS) * GRID_COLUMNS
        FlowRow(
            maxItemsInEachRow = GRID_COLUMNS,
            horizontalArrangement = Arrangement.spacedBy(22.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
            modifier = Modifier.padding(top = 20.dp),
        ) {
            apps.forEachIndexed { n, app ->
                val m =
                    when {
                        // Right on the last tile stays put instead of jumping up a row
                        n == apps.lastIndex -> Modifier.focusRequester(last).focusProperties { right = FocusRequester.Cancel }
                        // Nothing directly below (short last row): Down goes to the last tile instead of nowhere
                        n >= lastRowStart - GRID_COLUMNS && n < lastRowStart && n + GRID_COLUMNS > apps.lastIndex ->
                            Modifier.focusProperties { down = last }
                        else -> Modifier
                    }
                key(app.key) {
                    Tile(
                        app = app,
                        width = 168.dp,
                        onFocus = { onFocus(app) },
                        onClick = { onOpen(app) },
                        onLongClick = if (app.movable) ({ onLongClick(app) }) else null,
                        moving = moving == app.key,
                        cardModifier = m,
                    )
                }
            }
        }
    }
}

@Composable
private fun Widgets(
    state: HomeState,
    notes: List<Note>,
    nowPlaying: NowPlaying?,
    onToggle: (Panel) -> Unit,
    onFocus: () -> Unit,
    modifier: Modifier,
) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp),
        modifier = modifier.onFocusChanged { if (it.hasFocus) onFocus() },
    ) {
        nowPlaying?.let { np ->
            WidgetPill(onClick = np.toggle) {
                Icon(painterResource(if (np.playing) R.drawable.ic_pause else R.drawable.ic_play), if (np.playing) "Pause" else "Play", modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(8.dp))
                Text(
                    listOfNotNull(np.title, np.artist).joinToString(" · "),
                    fontFamily = Manrope,
                    fontWeight = FontWeight.Bold,
                    fontSize = 15.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.widthIn(max = 220.dp),
                )
            }
        }
        if (state.weather.isNotEmpty()) {
            WidgetPill(onClick = { onToggle(Panel.Weather) }) {
                state.weather.forEachIndexed { i, w ->
                    if (i > 0) Spacer(Modifier.width(14.dp))
                    Icon(painterResource(weatherIcon(w.code)), weatherText(w.code), modifier = Modifier.size(20.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("${w.temp}°", fontFamily = Manrope, fontWeight = FontWeight.Bold, fontSize = 18.sp)
                    Spacer(Modifier.width(5.dp))
                    Text(w.city, fontFamily = Manrope, fontWeight = FontWeight.Medium, fontSize = 15.sp)
                }
            }
        }
        WidgetPill(onClick = { onToggle(Panel.Notes) }) {
            Icon(painterResource(R.drawable.ic_bell_simple), stringResource(R.string.notifications), modifier = Modifier.size(20.dp))
            if (notes.isNotEmpty()) {
                Spacer(Modifier.width(8.dp))
                Text(notes.size.toString(), fontFamily = Manrope, fontWeight = FontWeight.ExtraBold, fontSize = 16.sp)
            }
        }
        WidgetPill(onClick = { onToggle(Panel.Controls) }) {
            Icon(painterResource(R.drawable.ic_sliders), stringResource(R.string.control_centre), modifier = Modifier.size(20.dp))
        }
        val now by rememberClock()
        Column(horizontalAlignment = Alignment.End, modifier = Modifier.padding(start = 10.dp)) {
            Label(DateFormat.getTimeFormat(LocalContext.current).format(now), 22.sp, weight = FontWeight.ExtraBold, lineHeight = 24.sp)
            Label(DateFormat.format("EEE d MMM", now).toString(), 13.sp, weight = FontWeight.SemiBold, color = Fg2, lineHeight = 16.sp)
        }
    }
}

@Composable
private fun WidgetPill(
    onClick: () -> Unit,
    content: @Composable () -> Unit,
) {
    Surface(
        onClick = onClick,
        shape = ClickableSurfaceDefaults.shape(Pill),
        scale = ClickableSurfaceDefaults.scale(focusedScale = 1.08f),
        colors = glassColors(),
        border = glassBorder(Pill),
        modifier = Modifier.height(42.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(horizontal = 16.dp).fillMaxHeight()) { content() }
    }
}
