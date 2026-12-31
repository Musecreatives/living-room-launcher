package com.livingroom.launcher

import android.content.Context
import android.content.Intent
import java.net.HttpURLConnection
import java.net.URL

/** [Unknown] until ShaddaiTV has shared at least one item, because that is how Home learns the address. */
enum class Server { Unknown, Online, Offline }

/** "http://host:8096/Items/id/Images/..." to "http://host:8096". */
fun serverBase(artworkUrl: String?): String? = artworkUrl?.takeIf { "/Items/" in it }?.substringBefore("/Items/")

/** Blocking: call off the main thread. */
fun checkServer(base: String?): Server {
    if (base == null) return Server.Unknown
    return try {
        val conn = (URL("$base/System/Info/Public").openConnection() as HttpURLConnection).apply {
            connectTimeout = 4000
            readTimeout = 4000
        }
        try {
            if (conn.responseCode in 200..299) Server.Online else Server.Offline
        } finally {
            conn.disconnect()
        }
    } catch (ex: Exception) {
        Server.Offline
    }
}

/** Opens Tailscale, which the box needs to reach the server; null when it isn't installed. */
fun tailscaleIntent(context: Context): Intent? =
    context.packageManager.run { getLeanbackLaunchIntentForPackage(TAILSCALE) ?: getLaunchIntentForPackage(TAILSCALE) }

private const val TAILSCALE = "com.tailscale.ipn"
