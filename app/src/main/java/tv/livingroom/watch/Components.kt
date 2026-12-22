package tv.livingroom.watch

import android.content.Context
import android.text.InputType
import android.view.KeyEvent
import android.view.inputmethod.EditorInfo
import android.view.inputmethod.InputMethodManager
import android.widget.EditText
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.BiasAlignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.layout
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.sp
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import coil.compose.AsyncImage
import coil.request.ImageRequest
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.graphics.Canvas
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.drawscope.CanvasDrawScope
import androidx.compose.ui.graphics.painter.ColorPainter
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.LayoutDirection
import kotlin.math.roundToInt
import tv.livingroom.ui.FocusScale
import tv.livingroom.ui.Motion
import tv.livingroom.ui.Palette
import tv.livingroom.ui.drawFocusGlow
import tv.livingroom.ui.rememberBlurHashPainter

/**
 * The picture behind every screen. Its gradients are painted once into a small picture and
 * stretched, so the TV's graphics chip fills the screen once or twice a frame instead of seven
 * times: on weak TV boxes that fill work, not the app's code, is what limits scrolling.
 */
@Composable
fun FullBackdrop(url: String?, strong: Boolean = false, hash: String? = null) {
    // With no photo the baked picture is the whole, solid background; with one it's the dark
    // scrims laid over the photo.
    val glow = url == null
    var photoShown by remember(url) { mutableStateOf(false) }
    Box(
        Modifier
            .fillMaxSize()
            .drawWithCache {
                val baked = bakeBackdrop(size, glow, strong)
                val target = IntSize(size.width.roundToInt(), size.height.roundToInt())
                onDrawWithContent {
                    if (glow) {
                        drawImage(baked, dstSize = target, filterQuality = FilterQuality.Low)
                    } else {
                        // Before the photo starts loading, plain ink stands in for it.
                        if (!photoShown) drawRect(Ink)
                        drawContent()
                        drawImage(baked, dstSize = target, filterQuality = FilterQuality.Low)
                    }
                }
            }
    ) {
        if (url != null) {
            val context = LocalContext.current
            val request = remember(url) { ImageRequest.Builder(context).data(url).crossfade(240).build() }
            // The picture's BlurHash (or ink) as the fade's starting picture, so nothing shows through mid-fade.
            val blur = rememberBlurHashPainter(hash, InkPainter, width = 32, height = 18)
            AsyncImage(
                model = request,
                contentDescription = null,
                contentScale = ContentScale.Crop,
                alignment = Alignment.TopCenter,
                placeholder = blur,
                error = InkPainter,
                onLoading = { photoShown = blur !== InkPainter },
                onSuccess = { photoShown = true },
                onError = { photoShown = false },
                modifier = Modifier.fillMaxSize()
            )
        }
    }
}

/** Paints the backdrop's gradients at a quarter of [size]; they're soft enough to stretch back up. */
private fun bakeBackdrop(size: Size, glow: Boolean, strong: Boolean): ImageBitmap {
    val width = (size.width / 4f).roundToInt().coerceAtLeast(1)
    val height = (size.height / 4f).roundToInt().coerceAtLeast(1)
    val bitmap = ImageBitmap(width, height)
    // The glow positions were laid out in screen pixels.
    val k = width / size.width.coerceAtLeast(1f)
    CanvasDrawScope().draw(Density(1f), LayoutDirection.Ltr, Canvas(bitmap), Size(width.toFloat(), height.toFloat())) {
        if (glow) {
            drawRect(Ink)
            drawRect(Brush.radialGradient(listOf(Color(0x40FFB05C), Color.Transparent), center = Offset(260f * k, 120f * k), radius = 1100f * k))
            drawRect(Brush.radialGradient(listOf(Color(0x335C8EFF), Color.Transparent), center = Offset(1700f * k, 950f * k), radius = 1000f * k))
        }
        drawRect(
            Brush.horizontalGradient(
                0f to Color(if (strong) 0xF207080C else 0xE607080C),
                0.45f to Color(if (strong) 0xB307080C else 0x8007080C),
                1f to Color(0x2607080C)
            )
        )
        drawRect(
            Brush.verticalGradient(
                0f to Color(0x4007080C),
                0.4f to Color(0x0007080C),
                1f to Color(0xF507080C)
            )
        )
    }
    return bitmap
}

@Composable
fun TvButton(
    label: String,
    modifier: Modifier = Modifier,
    icon: Int? = null,
    primary: Boolean = false,
    selected: Boolean = false,
    focusRequester: FocusRequester? = null,
    large: Boolean = false,
    /** Off for a button as wide as its panel, which would swell past the panel's padding. */
    grow: Boolean = true,
    /** Takes focus as soon as it's on screen. */
    autoFocus: Boolean = false,
    onFocus: () -> Unit = {},
    onClick: () -> Unit
) {
    val interaction = remember { MutableInteractionSource() }
    val focused by interaction.collectIsFocusedAsState()
    val scale by animateFloatAsState(if (focused && grow) FocusScale.Button else 1f, Motion.focus(), label = "button")
    val own = remember { FocusRequester() }
    val requester = focusRequester ?: own
    LaunchedEffect(autoFocus) { if (autoFocus) runCatching { requester.requestFocus() } }
    // The main action wears the logo's amber, so it reads as the thing to press even before it has focus.
    val background = when {
        focused -> Color.White
        primary -> Accent
        selected -> Color.White.copy(alpha = 0.18f)
        else -> Color.White.copy(alpha = 0.09f)
    }
    val content = if (focused || primary) OnFocus else Cream
    Row(
        modifier
            .focusRequester(requester)
            .onFocusChanged { if (it.isFocused) onFocus() }
            .graphicsLayer { scaleX = scale; scaleY = scale }
            .heightIn(min = if (large) 40.dp else 34.dp)
            .clip(Pill)
            .background(background)
            .border(1.dp, if (focused || primary) Color.Transparent else Line, Pill)
            .clickable(interaction, indication = null, onClick = onClick)
            .padding(horizontal = if (large) 20.dp else 16.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(7.dp)
    ) {
        if (icon != null) {
            Image(
                painterResource(icon),
                contentDescription = null,
                colorFilter = ColorFilter.tint(content),
                modifier = Modifier.size(16.dp)
            )
        }
        if (selected && icon == null) {
            Box(Modifier.size(6.dp).clip(CircleShape).background(if (focused) OnFocus else Accent))
        }
        if (label.isNotEmpty()) {
            Text(label, style = if (large) TvType.button.copy(fontSize = 15.sp) else TvType.button, color = content, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
    }
}

private val Pill = RoundedCornerShape(percent = 50)

/**
 * A round button with only an icon, like the secondary actions on a movie page. Its name is
 * spoken by TalkBack and shown right under it while it has focus, or over it with [labelAbove].
 * The name takes no room in the layout, so the screen leaves [CircleLabelRoom] free for it.
 */
@Composable
fun CircleButton(
    icon: Int,
    label: String,
    modifier: Modifier = Modifier,
    selected: Boolean = false,
    size: Dp = 40.dp,
    labelAbove: Boolean = false,
    focusRequester: FocusRequester? = null,
    onFocus: () -> Unit = {},
    onClick: () -> Unit
) {
    val interaction = remember { MutableInteractionSource() }
    val focused by interaction.collectIsFocusedAsState()
    val scale by animateFloatAsState(if (focused) FocusScale.Tile else 1f, Motion.focus(), label = "circle")
    val tint = when {
        focused -> OnFocus
        selected -> Accent
        else -> Cream
    }
    Box {
        Box(
            modifier
                .then(if (focusRequester != null) Modifier.focusRequester(focusRequester) else Modifier)
                .onFocusChanged { if (it.isFocused) onFocus() }
                .graphicsLayer { scaleX = scale; scaleY = scale }
                .size(size)
                .clip(CircleShape)
                .background(if (focused) Color.White else Color(0x99282A34))
                .border(1.dp, if (focused) Color.Transparent else Line, CircleShape)
                .clickable(interaction, indication = null, onClickLabel = label, onClick = onClick),
            contentAlignment = Alignment.Center
        ) {
            Image(painterResource(icon), contentDescription = label, colorFilter = ColorFilter.tint(tint), modifier = Modifier.size(size * 0.45f))
        }
        if (focused) {
            Text(
                label,
                style = TvType.small.copy(fontWeight = FontWeight.SemiBold),
                color = Cream,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier
                    .align(if (labelAbove) Alignment.TopCenter else Alignment.BottomCenter)
                    // The button already says its name.
                    .clearAndSetSemantics { }
                    // Centred on the button at its own width, without widening the row.
                    .layout { measurable, _ ->
                        val text = measurable.measure(Constraints(maxWidth = 220.dp.roundToPx()))
                        val gap = 6.dp.roundToPx()
                        layout(0, 0) { text.place(-text.width / 2, if (labelAbove) -text.height - gap else gap) }
                    }
            )
        }
    }
}

/** What a row of [CircleButton]s keeps free under itself for the focused one's name. */
val CircleLabelRoom = 22.dp

/**
 * A wide 16:9 card with the film's backdrop, its name and how far through it is: the Continue
 * watching row. The name sits on the picture, so the row never changes height on focus.
 */
@Composable
fun StillCard(
    movie: Movie,
    imageUrl: String?,
    modifier: Modifier = Modifier,
    width: Dp = 200.dp,
    autoFocus: Boolean = false,
    onFocus: () -> Unit = {},
    onClick: () -> Unit
) {
    val interaction = remember { MutableInteractionSource() }
    val focused by interaction.collectIsFocusedAsState()
    val scale by animateFloatAsState(if (focused) FocusScale.Card else 1f, Motion.focus(), label = "still")
    val requester = remember { FocusRequester() }
    LaunchedEffect(autoFocus) {
        if (autoFocus) runCatching { requester.requestFocus() }
    }
    Column(
        modifier
            .width(width)
            .focusRequester(requester)
            .onFocusChanged { if (it.isFocused) onFocus() }
            .clickable(interaction, indication = null, onClick = onClick)
    ) {
        Box(
            Modifier
                .fillMaxWidth()
                .aspectRatio(16f / 9f)
                .graphicsLayer { scaleX = scale; scaleY = scale }
                .drawBehind { if (focused) drawFocusGlow(12.dp) }
                .clip(RoundedCornerShape(12.dp))
                .border(if (focused) 2.dp else 0.5.dp, if (focused) Color.White else Line, RoundedCornerShape(12.dp))
        ) {
            if (imageUrl != null) {
                val context = LocalContext.current
                val request = remember(imageUrl) { ImageRequest.Builder(context).data(imageUrl).allowRgb565(true).build() }
                val blur = rememberBlurHashPainter(movie.backdropHash, PosterBlankPainter)
                AsyncImage(
                    model = request,
                    contentDescription = null,
                    contentScale = ContentScale.Crop,
                    placeholder = blur,
                    error = PosterBlankPainter,
                    modifier = Modifier.fillMaxSize()
                )
            } else {
                Box(Modifier.fillMaxSize().background(PosterBlank))
            }
            Box(
                Modifier
                    .align(Alignment.BottomCenter)
                    .fillMaxWidth()
                    .height(56.dp)
                    .background(Brush.verticalGradient(listOf(Color.Transparent, Color(0xD9000000))))
            )
            Column(Modifier.align(Alignment.BottomStart).padding(horizontal = 10.dp, vertical = 8.dp)) {
                Text(movie.cardTitle, style = TvType.button, color = Cream, maxLines = 1, overflow = TextOverflow.Ellipsis)
                if (movie.progress > 0.02f) {
                    Spacer(Modifier.height(5.dp))
                    ProgressBar(movie.progress, track = Color.White.copy(alpha = 0.3f))
                }
            }
        }
        Spacer(Modifier.height(6.dp))
        val left = (movie.runtimeTicks - movie.positionTicks).coerceAtLeast(0L)
        Text(
            if (movie.positionTicks > 0 && movie.runtimeTicks > 0) "${runtimeLabel(left)} left" else movie.year?.toString().orEmpty(),
            style = TvType.small,
            color = if (focused) Cream else Muted,
            maxLines = 1,
            modifier = Modifier.graphicsLayer { translationY = if (focused) 4.dp.toPx() else 0f }
        )
    }
}

/** Room to the left of a row for its first card's frame and glow, which a scrolling row otherwise cuts off. */
val RowSpill = 24.dp

/** Lets a row reach [RowSpill] into the page's margin. Its start padding needs the same added, so nothing moves. */
fun Modifier.spillStart(): Modifier = layout { measurable, constraints ->
    val spill = RowSpill.roundToPx()
    val placeable = measurable.measure(constraints.copy(maxWidth = constraints.maxWidth + spill))
    layout((placeable.width - spill).coerceAtLeast(0), placeable.height) { placeable.place(-spill, 0) }
}

/** A person on a movie page: their photo in a circle (their initials when there is none), and their name under it. */
@Composable
fun PersonCircle(name: String, role: String, imageUrl: String? = null, autoFocus: Boolean = false, onFocus: () -> Unit = {}, onClick: () -> Unit) {
    val interaction = remember { MutableInteractionSource() }
    val focused by interaction.collectIsFocusedAsState()
    val scale by animateFloatAsState(if (focused) FocusScale.Tile else 1f, Motion.focus(), label = "person")
    val requester = remember { FocusRequester() }
    LaunchedEffect(autoFocus) {
        if (autoFocus) runCatching { requester.requestFocus() }
    }
    val initials = name.split(' ').filter { it.isNotBlank() }.let { parts ->
        (parts.firstOrNull()?.take(1).orEmpty() + if (parts.size > 1) parts.last().take(1) else "").uppercase()
    }
    // A steady colour per name, from a few quiet ones, so the row isn't a wall of grey.
    val tone = PersonTones[(name.hashCode() and 0x7fffffff) % PersonTones.size]
    Column(
        Modifier
            .width(84.dp)
            .focusRequester(requester)
            .onFocusChanged { if (it.isFocused) onFocus() }
            .clickable(interaction, indication = null, onClick = onClick),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Box(
            Modifier
                .graphicsLayer { scaleX = scale; scaleY = scale }
                .size(64.dp)
                .clip(CircleShape)
                .background(if (focused) Color.White else tone)
                .border(if (focused) 3.dp else 1.dp, if (focused) Color.White else Line, CircleShape),
            contentAlignment = Alignment.Center
        ) {
            // The initials stay underneath, so they show while the photo loads and if it never does.
            Text(initials, style = TvType.title, color = if (focused) OnFocus else Cream)
            if (imageUrl != null) {
                AsyncImage(
                    model = imageUrl,
                    contentDescription = null,
                    contentScale = ContentScale.Crop,
                    // Portraits are taller than the circle, with the face above the middle.
                    alignment = BiasAlignment(0f, -0.5f),
                    modifier = Modifier.fillMaxSize()
                )
            }
        }
        Spacer(Modifier.height(8.dp))
        Text(name, style = TvType.small, color = if (focused) Cream else Muted, maxLines = 2, overflow = TextOverflow.Ellipsis, textAlign = TextAlign.Center)
        if (role.isNotBlank()) Text(role, style = TvType.small, color = Faint, maxLines = 1, overflow = TextOverflow.Ellipsis, textAlign = TextAlign.Center)
    }
}

private val PersonTones = listOf(Color(0xFF4A3F35), Color(0xFF35404A), Color(0xFF4A3535), Color(0xFF354A40), Color(0xFF40354A), Color(0xFF2F4550))

@Composable
fun PosterCard(
    movie: Movie,
    imageUrl: String?,
    modifier: Modifier = Modifier,
    width: Dp? = 108.dp,
    showTitle: Boolean = true,
    autoFocus: Boolean = false,
    onFocus: () -> Unit = {},
    onClick: () -> Unit
) {
    val interaction = remember { MutableInteractionSource() }
    val focused by interaction.collectIsFocusedAsState()
    val scale by animateFloatAsState(if (focused) FocusScale.Card else 1f, Motion.focus(), label = "poster")
    val requester = remember { FocusRequester() }
    LaunchedEffect(autoFocus) {
        if (autoFocus) runCatching { requester.requestFocus() }
    }
    Column(
        modifier
            .then(if (width != null) Modifier.width(width) else Modifier)
            .focusRequester(requester)
            .onFocusChanged { if (it.isFocused) onFocus() }
            .clickable(interaction, indication = null, onClick = onClick)
    ) {
        Box(
            Modifier
                .fillMaxWidth()
                .aspectRatio(2f / 3f)
                .graphicsLayer { scaleX = scale; scaleY = scale }
                // A few flat translucent layers instead of a real 18dp shadow, which weak TV GPUs
                // redraw on every frame of the zoom. Only redraws, never re-lays out, on focus.
                .drawBehind { if (focused) drawFocusGlow() }
                .clip(RoundedCornerShape(10.dp))
                .border(if (focused) 2.dp else 0.5.dp, if (focused) Color.White else Line, RoundedCornerShape(10.dp))
        ) {
            if (imageUrl != null) {
                val context = LocalContext.current
                // Posters have no transparency, so 16-bit pixels halve their memory and upload cost.
                val request = remember(imageUrl) { ImageRequest.Builder(context).data(imageUrl).allowRgb565(true).build() }
                // The BlurHash (or the blank colour) is only painted until the poster arrives, not under it every frame.
                val blur = rememberBlurHashPainter(movie.posterHash, PosterBlankPainter)
                AsyncImage(
                    model = request,
                    contentDescription = null,
                    contentScale = ContentScale.Crop,
                    placeholder = blur,
                    error = PosterBlankPainter,
                    modifier = Modifier.fillMaxSize()
                )
            } else {
                Box(Modifier.fillMaxSize().background(PosterBlank))
                Text(
                    movie.cardTitle,
                    style = TvType.small,
                    color = Cream,
                    modifier = Modifier.align(Alignment.Center).padding(8.dp)
                )
            }
            if (movie.progress > 0.02f) {
                ProgressBar(movie.progress, Modifier.align(Alignment.BottomCenter).padding(horizontal = 8.dp, vertical = 7.dp))
            }
            Row(Modifier.align(Alignment.TopEnd).padding(5.dp), horizontalArrangement = Arrangement.spacedBy(3.dp)) {
                if (movie.favorite) Badge(R.drawable.ic_heart, Accent)
                if (movie.played) Badge(R.drawable.ic_check)
            }
        }
        if (showTitle) {
            // Fixed height, and the title slides down with a layer move, so focusing a poster
            // doesn't make the whole grid row measure itself again.
            Spacer(Modifier.height(6.dp))
            Text(
                movie.cardTitle,
                style = TvType.small,
                color = if (focused) Cream else Muted,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.graphicsLayer { translationY = if (focused) 4.dp.toPx() else 0f }
            )
        }
    }
}

private val InkPainter = ColorPainter(Ink)
val PosterBlank = Palette.Blank
val PosterBlankPainter = ColorPainter(PosterBlank)

/** How far through a title someone is: a thin amber bar. Its track is dark on a picture; on the page use [PageTrack]. */
@Composable
fun ProgressBar(progress: Float, modifier: Modifier = Modifier, track: Color = Color.Black.copy(alpha = 0.5f)) {
    Box(
        modifier
            .fillMaxWidth()
            .height(3.dp)
            .clip(RoundedCornerShape(2.dp))
            .background(track)
    ) {
        Box(Modifier.fillMaxHeight().fillMaxWidth(progress.coerceIn(0f, 1f)).background(Accent))
    }
}

/** A progress bar's track straight on the dark page, where a black one can't be seen. */
val PageTrack = Color.White.copy(alpha = 0.22f)

/** A small outlined label, like "4K" or "PG-13". */
@Composable
fun Badges(labels: List<String>) {
    if (labels.isEmpty()) return
    Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
        labels.forEach { Chip(it) }
    }
}

/** A round mark on a picture: a favorite, or something already watched. */
@Composable
fun Badge(icon: Int, tint: Color = Cream, modifier: Modifier = Modifier) {
    Box(
        modifier.size(18.dp).clip(CircleShape).background(Color.Black.copy(alpha = 0.62f)),
        contentAlignment = Alignment.Center
    ) {
        Image(painterResource(icon), contentDescription = null, colorFilter = ColorFilter.tint(tint), modifier = Modifier.size(11.dp))
    }
}

@Composable
fun Chip(text: String) {
    if (text.isBlank()) return
    Text(
        text,
        style = TvType.small,
        color = Cream,
        modifier = Modifier
            .clip(RoundedCornerShape(5.dp))
            .border(0.75.dp, Color.White.copy(alpha = 0.35f), RoundedCornerShape(5.dp))
            .padding(horizontal = 6.dp, vertical = 2.dp)
    )
}

@Composable
fun MetaLine(movie: Movie, showEnds: Boolean = true) {
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
        val bits = buildList {
            movie.year?.let { add(it.toString()) }
            runtimeLabel(movie.runtimeTicks).takeIf { it.isNotBlank() }?.let { add(it) }
            movie.communityRating?.let { add("★ %.1f".format(it)) }
        }
        Text(bits.joinToString("  ·  "), style = TvType.body, color = Cream)
        if (movie.officialRating.isNotBlank()) Chip(movie.officialRating)
        if (showEnds && movie.runtimeTicks > 0) {
            val left = (movie.runtimeTicks - movie.positionTicks).coerceAtLeast(0L)
            Text("Ends at ${endsLabel(left)}", style = TvType.body)
        }
    }
}

@Composable
fun Kicker(text: String, modifier: Modifier = Modifier) {
    Text(text.uppercase(), style = TvType.kicker, modifier = modifier.padding(bottom = 6.dp))
}

@Composable
fun RailItem(
    label: String,
    icon: Int,
    selected: Boolean,
    expanded: Boolean,
    focusRequester: FocusRequester,
    onClick: () -> Unit
) {
    val interaction = remember { MutableInteractionSource() }
    val focused by interaction.collectIsFocusedAsState()
    val tint = when {
        focused -> OnFocus
        selected -> Cream
        else -> Muted
    }
    Row(
        Modifier
            .focusRequester(focusRequester)
            .fillMaxWidth()
            .height(40.dp)
            .clip(RoundedCornerShape(20.dp))
            .background(
                when {
                    focused -> Color.White
                    selected -> Color.White.copy(alpha = 0.14f)
                    else -> Color.Transparent
                }
            )
            .clickable(interaction, indication = null, onClick = onClick)
            .padding(horizontal = 11.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Image(painterResource(icon), contentDescription = label, colorFilter = ColorFilter.tint(tint), modifier = Modifier.size(20.dp))
        if (expanded) Text(label, style = TvType.button, color = tint, maxLines = 1)
    }
}

/**
 * One setting. [on] draws a switch instead of the value, and [opens] adds the arrow of a row that
 * leads somewhere else; a row with neither steps through its values. [help] shows to the right of
 * the row while it has focus.
 */
@Composable
fun SettingRow(
    label: String,
    value: String,
    modifier: Modifier = Modifier,
    on: Boolean? = null,
    opens: Boolean = false,
    help: String = "",
    focusRequester: FocusRequester? = null,
    onClick: () -> Unit
) {
    val interaction = remember { MutableInteractionSource() }
    val focused by interaction.collectIsFocusedAsState()
    Box(modifier) {
        Row(
            Modifier
                .then(if (focusRequester != null) Modifier.focusRequester(focusRequester) else Modifier)
                .width(SettingWidth)
                .clip(RoundedCornerShape(12.dp))
                .background(if (focused) Color.White else Color.White.copy(alpha = 0.06f))
                .clickable(interaction, indication = null, onClick = onClick)
                .semantics { if (on != null) stateDescription = value }
                .padding(horizontal = 16.dp, vertical = 11.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(label, style = TvType.button, color = if (focused) OnFocus else Cream, modifier = Modifier.weight(1f))
            if (on != null) {
                Switch(on, focused)
            } else {
                Text(value, style = TvType.body, color = if (focused) Color(0xFF333333) else Muted, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
            if (opens) Text("  ›", style = TvType.button, color = if (focused) OnFocus else Faint)
        }
        if (focused && help.isNotBlank()) {
            Column(
                // Level with the row's middle, in the empty right side of the page, taking no room in the list.
                Modifier.align(Alignment.CenterEnd).layout { measurable, _ ->
                    val text = measurable.measure(Constraints(maxWidth = 290.dp.roundToPx()))
                    layout(0, 0) { text.place(40.dp.roundToPx(), -text.height / 2) }
                }
            ) {
                Text(label, style = TvType.title)
                Text(help, style = TvType.body, modifier = Modifier.padding(top = 6.dp))
            }
        }
    }
}

private val SettingWidth = 520.dp

/** A plain on/off switch, drawn only: the row it sits in takes the press. */
@Composable
private fun Switch(on: Boolean, focused: Boolean) {
    val track = when {
        on -> Accent
        focused -> Color(0xFFB9B9BD)
        else -> PageTrack
    }
    Box(
        Modifier.size(width = 36.dp, height = 20.dp).clip(CircleShape).background(track).padding(2.dp),
        contentAlignment = if (on) Alignment.CenterEnd else Alignment.CenterStart
    ) {
        Box(Modifier.size(16.dp).clip(CircleShape).background(if (on) OnFocus else Color.White))
    }
}

@Composable
fun TextEntryDialog(
    title: String,
    initial: String,
    hint: String,
    password: Boolean,
    note: String = "",
    onDismiss: () -> Unit,
    onDone: (String) -> Unit
) {
    Dialog(onDismissRequest = onDismiss, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        Column(
            Modifier
                .width(440.dp)
                .clip(RoundedCornerShape(22.dp))
                .background(Color(0xF2181A21))
                .border(1.dp, Line, RoundedCornerShape(22.dp))
                .padding(24.dp)
        ) {
            Text(title, style = TvType.headline)
            if (note.isNotBlank()) Text(note, style = TvType.body, modifier = Modifier.padding(top = 6.dp))
            Spacer(Modifier.height(16.dp))
            AndroidView(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(44.dp)
                    .clip(RoundedCornerShape(12.dp))
                    .background(Color.White.copy(alpha = 0.1f))
                    .border(1.dp, Color.White.copy(alpha = 0.6f), RoundedCornerShape(12.dp))
                    .padding(horizontal = 12.dp),
                factory = { context ->
                    EditText(context).apply {
                        setText(initial)
                        setSelection(text.length)
                        this.hint = hint
                        setHintTextColor(android.graphics.Color.parseColor("#80F7F4EF"))
                        setTextColor(android.graphics.Color.parseColor("#F7F4EF"))
                        setBackgroundColor(android.graphics.Color.TRANSPARENT)
                        textSize = 15f
                        isSingleLine = true
                        imeOptions = EditorInfo.IME_ACTION_DONE or EditorInfo.IME_FLAG_NO_EXTRACT_UI
                        inputType = if (password) {
                            InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_PASSWORD
                        } else {
                            InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_URI
                        }
                        setOnEditorActionListener { view, action, event ->
                            val enter = event?.keyCode == KeyEvent.KEYCODE_ENTER && event.action == KeyEvent.ACTION_DOWN
                            if (action == EditorInfo.IME_ACTION_DONE || enter) {
                                onDone(view.text.toString())
                                true
                            } else false
                        }
                        post {
                            requestFocus()
                            val ime = context.getSystemService(Context.INPUT_METHOD_SERVICE) as InputMethodManager
                            ime.showSoftInput(this, InputMethodManager.SHOW_IMPLICIT)
                        }
                    }
                }
            )
            Spacer(Modifier.height(10.dp))
            Text("Press Done on the keyboard to continue, or Back to cancel.", style = TvType.small)
        }
    }
}

@Composable
fun PickerDialog(
    title: String,
    options: List<String>,
    selected: Int,
    note: String = "",
    onDismiss: () -> Unit,
    onPick: (Int) -> Unit
) {
    Dialog(onDismissRequest = onDismiss, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        val first = remember { FocusRequester() }
        LaunchedEffect(Unit) { runCatching { first.requestFocus() } }
        Column(
            Modifier
                .width(360.dp)
                .heightIn(max = 460.dp)
                .clip(RoundedCornerShape(22.dp))
                .background(Color(0xF2181A21))
                .border(1.dp, Line, RoundedCornerShape(22.dp))
                .padding(20.dp)
        ) {
            Text(title, style = TvType.headline)
            if (note.isNotBlank()) Text(note, style = TvType.body, modifier = Modifier.padding(top = 6.dp))
            Spacer(Modifier.height(if (note.isBlank()) 12.dp else 16.dp))
            LazyColumn(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                itemsIndexed(options) { index, option ->
                    TvButton(
                        option,
                        Modifier.fillMaxWidth(),
                        selected = index == selected,
                        grow = false,
                        focusRequester = if (index == selected.coerceAtLeast(0)) first else null
                    ) { onPick(index) }
                }
            }
        }
    }
}
