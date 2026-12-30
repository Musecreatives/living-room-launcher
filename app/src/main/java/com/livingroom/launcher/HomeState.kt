package com.livingroom.launcher

import android.content.Intent
import android.os.SystemClock
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue

/** Everything Home shows, filled in by [HomeActivity]. */
class HomeState {
    var apps by mutableStateOf<List<AppEntry>?>(null)
    var dockKeys by mutableStateOf<List<String>?>(null)
    var shelf by mutableStateOf<List<ShelfItem>>(emptyList())
    var latest by mutableStateOf<List<ShelfItem>>(emptyList())
    var shelfLoaded by mutableStateOf(false)
    var weather by mutableStateOf<List<CityWeather>>(emptyList())
    var server by mutableStateOf(Server.Unknown)
    var sleepAt by mutableLongStateOf(0L)
    var ambient by mutableStateOf(false)
    var resumed by mutableStateOf(false)
    var homePresses by mutableIntStateOf(0)
    var lastInput by mutableLongStateOf(0L)
        private set

    fun touch() {
        lastInput = SystemClock.uptimeMillis()
    }

    fun sleepMinutesLeft(): Int {
        val ms = sleepAt - System.currentTimeMillis()
        return if (ms <= 0) 0 else ((ms + 59_999) / 60_000).toInt()
    }
}

class HomeActions(
    val open: (AppEntry) -> Unit,
    val launch: (Intent) -> Unit,
    val reorder: (List<String>) -> Unit,
    val setDock: (List<String>) -> Unit,
    val setHidden: (String, Boolean) -> Unit,
    val stepSleep: () -> Unit,
    val refresh: () -> Unit,
)
