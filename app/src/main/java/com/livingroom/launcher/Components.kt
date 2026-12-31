package com.livingroom.launcher

import android.view.KeyEvent
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.zIndex
import androidx.tv.material3.Border
import androidx.tv.material3.Card
import androidx.tv.material3.CardDefaults
import androidx.tv.material3.ClickableSurfaceDefaults
import androidx.tv.material3.Glow
import androidx.tv.material3.Icon
import androidx.tv.material3.Surface
import androidx.tv.material3.Text
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

val Gutter = 80.dp
val TileShape = RoundedCornerShape(16.dp)
val Pill = RoundedCornerShape(50)
val GlassFill = Color.White.copy(alpha = .10f)
val GlassEdge = Color.White.copy(alpha = .16f)

/** Which way the D-pad last moved, so a card can tip in from the side focus came from. */
object FocusTravel {
    var x = 0
        private set
    var y = 0
        private set

    fun set(keyCode: Int) {
        x = if (keyCode == KeyEvent.KEYCODE_DPAD_RIGHT) 1 else if (keyCode == KeyEvent.KEYCODE_DPAD_LEFT) -1 else 0
        y = if (keyCode == KeyEvent.KEYCODE_DPAD_DOWN) 1 else if (keyCode == KeyEvent.KEYCODE_DPAD_UP) -1 else 0
    }
}

/** Brand text; every string on Home goes through here so the family can't be forgotten. */
@Composable
fun Label(
    text: String,
    size: TextUnit,
    modifier: Modifier = Modifier,
    weight: FontWeight = FontWeight.Bold,
    color: Color = Fg,
    maxLines: Int = 1,
    lineHeight: TextUnit = TextUnit.Unspecified,
    align: TextAlign? = null,
) = Text(
    text,
    fontFamily = Manrope,
    fontWeight = weight,
    fontSize = size,
    lineHeight = lineHeight,
    color = color,
    maxLines = maxLines,
    overflow = TextOverflow.Ellipsis,
    textAlign = align,
    modifier = modifier,
)

/**
 * The tvOS-style card: focus lifts it on a spring, tips it in the direction of travel, and runs one
 * band of light across it. In move mode it wiggles instead. Motion is transform-only, so it costs no layout.
 */
@Composable
fun FocusCard(
    label: String,
    onClick: () -> Unit,
    onFocus: () -> Unit,
    modifier: Modifier = Modifier,
    onLongClick: (() -> Unit)? = null,
    onFocusState: (Boolean) -> Unit = {},
    container: Color = Ink2,
    moving: Boolean = false,
    content: @Composable BoxScope.() -> Unit,
) {
    val reduce = reduceMotion()
    var focused by remember { mutableStateOf(false) }
    val scale by animateFloatAsState(
        if (moving) 1.17f else if (focused) 1.12f else 1f,
        if (reduce) snap() else spring(dampingRatio = .62f, stiffness = 420f),
        label = "lift",
    )
    val tilt = remember { Animatable(0f) }
    val sheen = remember { Animatable(1f) }
    LaunchedEffect(focused) {
        if (focused && !reduce) {
            launch {
                tilt.snapTo(1f)
                tilt.animateTo(0f, spring(dampingRatio = .5f, stiffness = 180f))
            }
            sheen.snapTo(0f)
            sheen.animateTo(1f, tween(750, easing = FastOutSlowInEasing))
        } else {
            tilt.snapTo(0f)
            sheen.snapTo(1f)
        }
    }
    val wiggle =
        if (moving && !reduce) {
            rememberInfiniteTransition(label = "wiggle").animateFloat(-1.1f, 1.1f, infiniteRepeatable(tween(130), RepeatMode.Reverse), label = "wiggle")
        } else {
            null
        }
    val border = Border(BorderStroke(if (moving) 5.dp else 3.dp, if (moving) BlueLight else Fg), shape = TileShape)
    Card(
        onClick = onClick,
        onLongClick = onLongClick,
        shape = CardDefaults.shape(TileShape),
        scale = CardDefaults.scale(focusedScale = 1f, pressedScale = .96f),
        border = CardDefaults.border(focusedBorder = border, pressedBorder = border),
        glow = CardDefaults.glow(focusedGlow = Glow(elevationColor = Color.Black.copy(alpha = .7f), elevation = 22.dp)),
        colors = CardDefaults.colors(containerColor = container, focusedContainerColor = container, pressedContainerColor = container),
        modifier =
            Modifier
                .zIndex(if (focused) 1f else 0f)
                .graphicsLayer {
                    scaleX = scale
                    scaleY = scale
                    rotationY = FocusTravel.x * 11f * tilt.value
                    rotationX = FocusTravel.y * -11f * tilt.value
                    rotationZ = wiggle?.value ?: 0f
                    cameraDistance = 14f * density
                }.then(modifier)
                .semantics { contentDescription = label }
                .onFocusChanged {
                    focused = it.isFocused
                    onFocusState(it.isFocused)
                    if (it.isFocused) onFocus()
                },
    ) {
        Box(
            Modifier.fillMaxSize().drawWithContent {
                drawContent()
                val t = sheen.value
                if (t < 1f) {
                    val x = size.width * (-.6f + 2.2f * t)
                    drawRect(
                        Brush.linearGradient(
                            listOf(Color.Transparent, Color.White.copy(alpha = .30f), Color.Transparent),
                            start = Offset(x - size.width * .35f, 0f),
                            end = Offset(x + size.width * .35f, size.height * .5f),
                        ),
                    )
                }
            },
            content = content,
        )
    }
}

/** An app tile with its name underneath while focused. */
@Composable
fun Tile(
    app: AppEntry,
    width: Dp,
    onFocus: () -> Unit,
    onClick: () -> Unit,
    onLongClick: (() -> Unit)?,
    moving: Boolean,
    // Focus rules (requesters, Down redirects) sit on the card, which is the focus target
    cardModifier: Modifier = Modifier,
) {
    var focused by remember { mutableStateOf(false) }
    val nameAlpha by animateFloatAsState(if (focused) 1f else 0f, tween(180), label = "name")
    Column(Modifier.zIndex(if (focused) 1f else 0f), horizontalAlignment = Alignment.CenterHorizontally) {
        FocusCard(
            label = app.label,
            onClick = onClick,
            onLongClick = onLongClick,
            onFocus = onFocus,
            onFocusState = { focused = it },
            container = if (app.banner == null && app.icon == null) GlassFill else Ink2,
            moving = moving,
            modifier = cardModifier.width(width).aspectRatio(16f / 9f),
        ) {
            Artwork(app, Modifier.fillMaxSize().alpha(if (app.hidden) .45f else 1f))
        }
        Label(app.label, 15.sp, Modifier.padding(top = 12.dp).width(width).alpha(nameAlpha), align = TextAlign.Center)
    }
}

/** App banner, its icon on ink, or its name on glass when it has neither. */
@Composable
fun Artwork(
    app: AppEntry,
    modifier: Modifier,
) {
    Box(modifier, contentAlignment = Alignment.Center) {
        when {
            app.banner != null -> Image(app.banner, null, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize())
            app.icon != null -> Image(app.icon, null, modifier = Modifier.size(52.dp))
            else -> Label(app.label, 15.sp, Modifier.padding(10.dp), maxLines = 2, align = TextAlign.Center)
        }
    }
}

@Composable
fun PillButton(
    text: String,
    onClick: () -> Unit,
    onFocus: () -> Unit,
    modifier: Modifier = Modifier,
    icon: Int? = null,
) {
    Surface(
        onClick = onClick,
        shape = ClickableSurfaceDefaults.shape(Pill),
        scale = ClickableSurfaceDefaults.scale(focusedScale = 1.08f),
        colors = glassColors(),
        border = glassBorder(Pill),
        modifier = modifier.height(48.dp).onFocusChanged { if (it.isFocused) onFocus() },
    ) {
        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(horizontal = 26.dp).fillMaxHeight()) {
            if (icon != null) {
                Icon(painterResource(icon), null, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(10.dp))
            }
            Text(text, fontFamily = Manrope, fontWeight = FontWeight.Bold, fontSize = 17.sp)
        }
    }
}

/** Glass at rest, solid white with ink text when focused: the same rule for every control. */
@Composable
fun glassColors() =
    ClickableSurfaceDefaults.colors(
        containerColor = GlassFill,
        contentColor = Fg,
        focusedContainerColor = Fg,
        focusedContentColor = Ink0,
        pressedContainerColor = Fg2,
        pressedContentColor = Ink0,
    )

@Composable
fun glassBorder(shape: androidx.compose.ui.graphics.Shape) =
    ClickableSurfaceDefaults.border(border = Border(BorderStroke(1.dp, GlassEdge), shape = shape), focusedBorder = Border.None)

/** Loads artwork off the main thread; null until it arrives. */
@Composable
fun rememberImage(url: String?): ImageBitmap? {
    val image by produceState<ImageBitmap?>(null, url) {
        // A weak connection drops some pictures: try again a few times, waiting longer each time
        for (wait in listOf(0L, 2_000L, 6_000L, 20_000L, 60_000L)) {
            delay(wait)
            value = url?.let { withContext(Dispatchers.IO) { loadImage(it)?.asImageBitmap() } }
            if (value != null || url == null) break
        }
    }
    return image
}
