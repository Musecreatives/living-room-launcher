package com.livingroom.launcher

import android.content.Intent
import android.provider.Settings
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.tv.material3.ClickableSurfaceDefaults
import androidx.tv.material3.Icon
import androidx.tv.material3.Surface
import androidx.tv.material3.Text
import kotlinx.coroutines.delay

/** Full-screen layer in its own window, so focus can't leave it and Back closes it. */
@Composable
fun Overlay(
    onDismiss: () -> Unit,
    content: @Composable BoxScope.() -> Unit,
) {
    val canvas = LocalDensity.current // a dialog window resets density; keep Home's canvas
    Dialog(onDismiss, DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false)) {
        CompositionLocalProvider(LocalDensity provides canvas) {
            // The long-press that opened a menu is still held down: ignore OK until it is pressed afresh
            var armed by remember { mutableStateOf(false) }
            Box(
                Modifier.fillMaxSize().background(Ink0.copy(alpha = .55f)).onPreviewKeyEvent { e ->
                    if (e.key != Key.DirectionCenter && e.key != Key.Enter) return@onPreviewKeyEvent false
                    if (e.type == KeyEventType.KeyDown && e.nativeKeyEvent.repeatCount == 0) armed = true
                    !armed
                },
                content = content,
            )
        }
    }
}

private val PanelShape = RoundedCornerShape(28.dp)

data class MenuOption(
    val label: String,
    val run: () -> Unit,
)

/** The long-press menu. Choosing an option closes it first. */
@Composable
fun OptionsMenu(
    title: String,
    subtitle: String?,
    options: List<MenuOption>,
    onDismiss: () -> Unit,
) {
    val first = remember { FocusRequester() }
    Overlay(onDismiss) {
        Column(
            Modifier
                .align(Alignment.Center)
                .width(400.dp)
                .background(Ink2.copy(alpha = .97f), PanelShape)
                .border(1.dp, GlassEdge, PanelShape)
                .padding(20.dp),
        ) {
            Label(title, 24.sp, Modifier.padding(horizontal = 12.dp), weight = FontWeight.ExtraBold)
            subtitle?.let { Label(it, 15.sp, Modifier.padding(start = 12.dp, end = 12.dp, top = 2.dp), weight = FontWeight.Medium, color = Fg2, maxLines = 2) }
            Spacer(Modifier.height(14.dp))
            options.forEachIndexed { i, option ->
                Surface(
                    onClick = {
                        onDismiss()
                        option.run()
                    },
                    shape = ClickableSurfaceDefaults.shape(RoundedCornerShape(14.dp)),
                    scale = ClickableSurfaceDefaults.scale(focusedScale = 1.03f),
                    colors = ClickableSurfaceDefaults.colors(containerColor = androidx.compose.ui.graphics.Color.Transparent, contentColor = Fg, focusedContainerColor = Fg, focusedContentColor = Ink0),
                    modifier = Modifier.fillMaxWidth().height(50.dp).then(if (i == 0) Modifier.focusRequester(first) else Modifier),
                ) {
                    Box(Modifier.fillMaxSize().padding(horizontal = 16.dp), contentAlignment = Alignment.CenterStart) {
                        Text(option.label, fontFamily = Manrope, fontWeight = FontWeight.Bold, fontSize = 18.sp, maxLines = 1)
                    }
                }
            }
        }
    }
    FocusOnOpen(first)
}

@Composable
private fun FocusOnOpen(target: FocusRequester) {
    LaunchedEffect(Unit) {
        withFrameNanos { }
        runCatching { target.requestFocus() }
    }
}

@Composable
fun ControlCentre(
    state: HomeState,
    actions: HomeActions,
    onDismiss: () -> Unit,
) {
    val context = LocalContext.current
    val first = remember { FocusRequester() }
    val sleepLeft by produceState(state.sleepMinutesLeft(), state.sleepAt) {
        while (true) {
            value = state.sleepMinutesLeft()
            delay(5_000)
        }
    }

    fun go(intent: Intent) {
        onDismiss()
        actions.launch(intent)
    }

    fun has(action: String) = context.packageManager.resolveActivity(Intent(action), 0) != null
    val tailscale = remember { tailscaleIntent(context) }
    val search = remember { searchIntent(context) }
    val settings =
        remember {
            listOf(
                Triple(R.string.network, R.drawable.ic_wifi, Settings.ACTION_WIFI_SETTINGS),
                Triple(R.string.bluetooth, R.drawable.ic_bluetooth, Settings.ACTION_BLUETOOTH_SETTINGS),
                Triple(R.string.display, R.drawable.ic_monitor, Settings.ACTION_DISPLAY_SETTINGS),
                Triple(R.string.sound, R.drawable.ic_volume, Settings.ACTION_SOUND_SETTINGS),
                Triple(R.string.settings, R.drawable.ic_gear, Settings.ACTION_SETTINGS),
            ).filter { has(it.third) }
        }

    Overlay(onDismiss) {
        Column(
            verticalArrangement = Arrangement.spacedBy(12.dp),
            modifier =
                Modifier
                    .align(Alignment.CenterEnd)
                    .padding(end = 40.dp)
                    .width(440.dp)
                    .background(Ink2.copy(alpha = .97f), PanelShape)
                    .border(1.dp, GlassEdge, PanelShape)
                    .padding(24.dp),
        ) {
            Label(stringResource(R.string.control_centre), 24.sp, weight = FontWeight.ExtraBold)
            ControlTile(
                R.drawable.ic_moon,
                stringResource(R.string.sleep_timer),
                if (sleepLeft == 0) "Off" else "Pauses in $sleepLeft min",
                Modifier.fillMaxWidth().focusRequester(first),
                actions.stepSleep,
            )
            ControlTile(
                R.drawable.ic_server,
                stringResource(R.string.home_server),
                when (state.server) {
                    Server.Online -> "Connected"
                    Server.Offline -> if (tailscale != null) "Can't reach it. Open Tailscale" else "Can't reach it. Try again"
                    Server.Unknown -> "Not set up yet"
                },
                Modifier.fillMaxWidth(),
            ) { if (state.server == Server.Offline && tailscale != null) go(tailscale) else actions.refresh() }
            val small =
                buildList<Triple<Int, String, () -> Unit>> {
                    search?.let { add(Triple(R.drawable.ic_search, context.getString(R.string.search)) { go(it) }) }
                    add(
                        Triple(R.drawable.ic_image, context.getString(R.string.screensaver)) {
                            onDismiss()
                            state.ambient = true
                        },
                    )
                    settings.forEach { (label, icon, action) -> add(Triple(icon, context.getString(label)) { go(Intent(action)) }) }
                }
            small.chunked(2).forEach { pair ->
                Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    pair.forEach { (icon, label, run) -> ControlTile(icon, label, null, Modifier.weight(1f), run) }
                    if (pair.size == 1) Spacer(Modifier.weight(1f))
                }
            }
        }
    }
    FocusOnOpen(first)
}

@Composable
private fun ControlTile(
    icon: Int,
    label: String,
    value: String?,
    modifier: Modifier,
    onClick: () -> Unit,
) {
    val shape = RoundedCornerShape(18.dp)
    Surface(
        onClick = onClick,
        shape = ClickableSurfaceDefaults.shape(shape),
        scale = ClickableSurfaceDefaults.scale(focusedScale = 1.04f),
        colors = glassColors(),
        border = glassBorder(shape),
        modifier = modifier.height(if (value == null) 60.dp else 70.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxHeight().padding(horizontal = 18.dp)) {
            Icon(painterResource(icon), null, modifier = Modifier.size(22.dp))
            Spacer(Modifier.width(14.dp))
            Column {
                Text(label, fontFamily = Manrope, fontWeight = FontWeight.Bold, fontSize = 16.sp, lineHeight = 19.sp, maxLines = 2)
                if (value != null) Text(value, fontFamily = Manrope, fontWeight = FontWeight.SemiBold, fontSize = 14.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
        }
    }
}

@Composable
private fun PanelBox(
    title: String,
    modifier: Modifier,
    content: @Composable () -> Unit,
) {
    // Panels hold reading text, so the glass is denser than the pills
    Column(modifier.width(470.dp).background(Ink0.copy(alpha = .92f), PanelShape).border(1.dp, GlassEdge, PanelShape).padding(24.dp)) {
        Label(title, 22.sp, weight = FontWeight.ExtraBold)
        Spacer(Modifier.height(12.dp))
        content()
    }
}

@Composable
fun WeatherPanel(
    weather: List<CityWeather>,
    modifier: Modifier,
) {
    PanelBox(stringResource(R.string.weather), modifier) {
        weather.forEach { w ->
            Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(vertical = 8.dp)) {
                Column(Modifier.width(132.dp)) {
                    Label(w.city, 17.sp)
                    Label("${w.temp}°  ${weatherText(w.code)}", 13.sp, weight = FontWeight.Medium, color = Fg2)
                }
                w.days.forEach { d ->
                    Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.width(58.dp)) {
                        Label(d.weekday, 12.sp, weight = FontWeight.SemiBold, color = Fg2)
                        Icon(painterResource(weatherIcon(d.code)), weatherText(d.code), tint = Fg, modifier = Modifier.size(18.dp).padding(vertical = 1.dp))
                        Label("${d.max}° ${d.min}°", 12.sp, weight = FontWeight.SemiBold)
                    }
                }
            }
        }
    }
}

@Composable
fun NotesPanel(
    notes: List<Note>,
    modifier: Modifier,
) {
    PanelBox(stringResource(R.string.notifications), modifier) {
        if (notes.isEmpty()) Label(stringResource(R.string.no_notifications), 16.sp, weight = FontWeight.Medium, color = Fg2)
        notes.take(6).forEach { n ->
            Column(Modifier.padding(vertical = 7.dp)) {
                Label(n.title, 16.sp)
                Label(listOfNotNull(n.app, n.text).joinToString(": "), 13.sp, weight = FontWeight.Medium, color = Fg2)
            }
        }
    }
}
