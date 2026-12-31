package com.livingroom.launcher

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.util.Log
import android.util.LruCache
import java.io.File
import java.io.FileNotFoundException
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL
import java.security.MessageDigest

// Decoded pictures; about a dozen full-screen artworks fit
private val cache =
    object : LruCache<String, Bitmap>(48 * 1024 * 1024) {
        override fun sizeOf(
            key: String,
            value: Bitmap,
        ) = value.byteCount
    }

/** Set once by HomeActivity. Pictures are kept here so a weak connection only has to deliver each one once. */
lateinit var artDir: File
private const val MAX_FILES = 200

/** Downloads artwork (blocking): call off the main thread. Returns null on any failure. */
fun loadImage(url: String?): Bitmap? {
    if (url == null) return null
    cache.get(url)?.let { return it }
    val file = File(artDir, MessageDigest.getInstance("SHA-1").digest(url.toByteArray()).joinToString("") { "%02x".format(it) })
    return try {
        // Read everything before decoding: BitmapFactory hides a dropped connection and returns half a picture
        val bytes = if (file.exists()) file.readBytes().also { file.setLastModified(System.currentTimeMillis()) } else download(url).also { save(file, it) }
        val bitmap = BitmapFactory.decodeByteArray(bytes, 0, bytes.size)
        if (bitmap == null) file.delete() else cache.put(url, bitmap)
        bitmap
    } catch (ex: FileNotFoundException) {
        // The server has no such picture. Some films have only a poster, which beats an empty screen.
        val poster = url.replace("/Images/Backdrop", "/Images/Primary")
        if (poster == url) null else loadImage(poster)?.also { cache.put(url, it) }
    } catch (ex: Exception) {
        Log.w("Images", "Artwork failed: ${ex.message}")
        null
    }
}

private fun download(url: String): ByteArray {
    val conn = (URL(url).openConnection() as HttpURLConnection).apply {
        connectTimeout = 6000
        readTimeout = 15_000
    }
    val bytes = conn.inputStream.use { it.readBytes() }
    if (conn.contentLength >= 0 && bytes.size != conn.contentLength) throw IOException("cut off at ${bytes.size} of ${conn.contentLength} bytes")
    return bytes
}

private fun save(
    file: File,
    bytes: ByteArray,
) {
    try {
        artDir.mkdirs()
        // Write aside and rename, so a power cut can't leave half a file behind
        val part = File.createTempFile("art", ".part", artDir)
        part.writeBytes(bytes)
        part.renameTo(file)
        artDir.listFiles()?.takeIf { it.size > MAX_FILES }?.sortedBy { it.lastModified() }?.take(MAX_FILES / 4)?.forEach { it.delete() }
    } catch (ex: IOException) {
        Log.w("Images", "Couldn't keep artwork: ${ex.message}")
    }
}

/**
 * The "glass" wallpaper: Android 10 has no live blur, so blur once by shrinking to a few dozen pixels
 * and letting bilinear filtering spread it back out. Cheap enough for this box's CPU. [detail] is how many
 * pixels wide it shrinks to: 32 keeps the shapes in a photo, 4 keeps only the colours of a logo.
 */
fun blurred(
    source: Bitmap,
    detail: Int,
): Bitmap {
    // Halving step by step averages every pixel; one big jump would sample a few and look blocky
    var small = source
    while (small.width / 2 >= detail && small.height > 1) small = Bitmap.createScaledBitmap(small, small.width / 2, (small.height / 2).coerceAtLeast(1), true)
    val mid = Bitmap.createScaledBitmap(small, 160, (160f * source.height / source.width).toInt().coerceAtLeast(1), true)
    return Bitmap.createScaledBitmap(mid, 640, (640f * source.height / source.width).toInt().coerceAtLeast(1), true)
}
