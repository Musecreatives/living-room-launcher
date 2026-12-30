package com.livingroom.launcher

import android.text.format.DateFormat
import androidx.compose.animation.Crossfade
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import java.util.Date

private const val SLIDE_MS = 20_000

private class Slide(
    val n: Int,
    val art: ImageBitmap?,
    val title: String?,
)

/** Slow drift through library artwork with a large clock. Any key closes it (see HomeActivity). */
@Composable
fun Ambient(
    items: List<ShelfItem>,
    weather: CityWeather?,
) {
    val reduce = reduceMotion()
    var slide by remember { mutableStateOf<Slide?>(null) }
    // The next picture is loaded before it is shown, so a slow server never leaves a blank screen
    LaunchedEffect(items) {
        var n = 0
        while (true) {
            val item = if (items.isEmpty()) null else items[n % items.size]
            val art = withContext(Dispatchers.IO) { loadImage(item?.backdropUrl)?.asImageBitmap() }
            if (art != null || slide == null) slide = Slide(n, art, item?.title.takeIf { art != null })
            n++
            delay(SLIDE_MS.toLong())
        }
    }
    val now by rememberClock()
    Box(Modifier.fillMaxSize().background(Ink0)) {
        Crossfade(slide, animationSpec = tween(if (reduce) 0 else 1800), label = "slide") { s ->
            if (s?.art != null) {
                val zoom = remember { Animatable(1f) }
                LaunchedEffect(Unit) { if (!reduce) zoom.animateTo(1.1f, tween(SLIDE_MS + 2000, easing = LinearEasing)) }
                Image(
                    s.art,
                    null,
                    contentScale = ContentScale.Crop,
                    modifier =
                        Modifier.fillMaxSize().graphicsLayer {
                            scaleX = zoom.value
                            scaleY = zoom.value
                        },
                )
            }
        }
        Box(Modifier.fillMaxSize().background(Brush.verticalGradient(.45f to Color.Transparent, 1f to Ink0.copy(alpha = .85f))))
        // The clock changes sides with each picture so nothing sits still long enough to burn in
        val left = (slide?.n ?: 0) % 2 == 0
        Column(
            horizontalAlignment = if (left) Alignment.Start else Alignment.End,
            modifier = Modifier.align(if (left) Alignment.BottomStart else Alignment.BottomEnd).padding(horizontal = Gutter, vertical = 56.dp),
        ) {
            Label(DateFormat.getTimeFormat(LocalContext.current).format(now), 104.sp, weight = FontWeight.ExtraBold, lineHeight = 108.sp)
            Label(
                listOfNotNull(DateFormat.format("EEEE d MMMM", now).toString(), weather?.let { "${it.temp}° ${it.city}" }).joinToString("  ·  "),
                22.sp,
                weight = FontWeight.SemiBold,
                color = Fg2,
            )
            slide?.title?.let { Label(it, 16.sp, Modifier.padding(top = 10.dp), weight = FontWeight.SemiBold, color = Fg2) }
        }
    }
}

@Composable
fun rememberClock() =
    produceState(Date()) {
        while (true) {
            value = Date()
            delay(5_000)
        }
    }
