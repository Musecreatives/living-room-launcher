package com.livingroom.launcher

import android.content.ActivityNotFoundException
import android.content.Intent
import android.os.Bundle
import android.view.KeyEvent
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Density
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.async
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File

class HomeActivity : ComponentActivity() {
    private val prefs by lazy { HomePrefs(this) }
    private val state = HomeState()
    private var showHidden = false
    private var stopped = true
    private var swallowKey = false
    private var shelfJob: Job? = null

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        artDir = File(cacheDir, "art")
        state.dockKeys = prefs.dock
        state.sleepAt = prefs.sleepAt
        // Android forgets alarms over a restart, so a timer that is still due gets set again
        state.sleepMinutesLeft().takeIf { it > 0 }?.let { setSleepTimer(this, it) }
        // Lay out on a fixed 1280-unit-wide canvas so the design scales the same on any TV density
        val canvas = Density(resources.displayMetrics.widthPixels / 1280f, fontScale = 1f)
        val actions =
            HomeActions(
                open = ::open,
                launch = { launch(it) },
                reorder = ::reorder,
                setDock = {
                    prefs.dock = it
                    state.dockKeys = it
                },
                setHidden = { key, hide ->
                    prefs.hidden = if (hide) prefs.hidden + key else prefs.hidden - key
                    reload()
                },
                stepSleep = {
                    setSleepTimer(this, nextSleepStep(state.sleepMinutesLeft()))
                    state.sleepAt = prefs.sleepAt
                },
                refresh = ::refreshShelf,
            )
        setContent {
            val notes by NotesStore.flow.collectAsState()
            val nowPlaying by NowPlayingStore.flow.collectAsState()
            CompositionLocalProvider(LocalDensity provides canvas) { HomeScreen(state, notes, nowPlaying, actions) }
        }
        // Weather every 30 minutes while Home is on screen
        lifecycleScope.launch {
            repeatOnLifecycle(Lifecycle.State.STARTED) {
                while (true) {
                    val fresh = withContext(Dispatchers.IO) { loadWeather() }
                    if (fresh.isNotEmpty()) state.weather = fresh
                    delay(if (fresh.isEmpty()) 60_000L else 30 * 60_000L)
                }
            }
        }
    }

    override fun onResume() {
        super.onResume()
        stopped = false
        state.resumed = true
        state.sleepAt = prefs.sleepAt // the timer may have fired while another app was open
        state.touch()
        // ponytail: reload on every return to Home (covers installs, removals and new progress); add a package receiver if this gets slow
        reload()
        refreshShelf()
    }

    override fun onPause() {
        state.resumed = false
        state.ambient = false
        super.onPause()
    }

    override fun onStop() {
        stopped = true
        super.onStop()
    }

    // Home pressed while Home is already showing: go back to the top. Coming from another app keeps your place.
    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        if (!stopped) state.homePresses++
    }

    override fun dispatchKeyEvent(event: KeyEvent): Boolean {
        val down = event.action == KeyEvent.ACTION_DOWN
        if (down) {
            state.touch()
            FocusTravel.set(event.keyCode)
        }
        // The press that wakes the screensaver does nothing else
        if (state.ambient && down) {
            state.ambient = false
            swallowKey = true
        }
        if (swallowKey) {
            if (!down) swallowKey = false
            return true
        }
        return super.dispatchKeyEvent(event)
    }

    private fun reload() {
        lifecycleScope.launch {
            state.apps = withContext(Dispatchers.Default) { loadApps(this@HomeActivity, showHidden, prefs.order, prefs.hidden) }
        }
    }

    private fun refreshShelf() {
        shelfJob?.cancel()
        shelfJob =
            lifecycleScope.launch {
                val latest = async(Dispatchers.IO) { loadShelf(this@HomeActivity, "latest") }
                val shelf = withContext(Dispatchers.IO) { loadShelf(this@HomeActivity, "continue") }
                val fresh = latest.await()
                (shelf + fresh).firstNotNullOfOrNull { serverBase(it.backdropUrl) }?.let { if (it != prefs.server) prefs.server = it }
                state.server = withContext(Dispatchers.IO) { checkServer(prefs.server) }
                // An empty answer from an unreachable server isn't news: keep showing what was there
                if (shelf.isNotEmpty() || state.server != Server.Offline) state.shelf = shelf
                if (fresh.isNotEmpty() || state.server != Server.Offline) state.latest = fresh.distinctBy { it.showId }
                state.shelfLoaded = true
            }
    }

    /** Saves the arrangement (keys not on screen, e.g. hidden apps, keep their old place) and applies it without reloading banners. */
    private fun reorder(keys: List<String>) {
        prefs.order = keys + prefs.order.filter { it !in keys }
        state.apps = state.apps?.let { cur -> keys.mapNotNull { k -> cur.find { it.key == k } } + cur.filter { it.key !in keys } }
    }

    private fun open(app: AppEntry) {
        if (app.launch.action == ACTION_TOGGLE_HIDDEN) {
            showHidden = !showHidden
            reload()
            return
        }
        launch(app.launch, app.label)
    }

    private fun launch(
        intent: Intent,
        label: String = getString(R.string.app_name),
    ) {
        try {
            startActivity(intent)
        } catch (ex: ActivityNotFoundException) {
            Toast.makeText(this, getString(R.string.cannot_open, label), Toast.LENGTH_SHORT).show()
        }
    }
}
