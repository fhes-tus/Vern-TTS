package com.veritas.reader.ui.screens

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.VectorConverter
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.pager.PagerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.graphics.layer.GraphicsLayer
import androidx.compose.ui.graphics.layer.drawLayer
import androidx.compose.ui.graphics.rememberGraphicsLayer
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.util.VelocityTracker
import androidx.compose.ui.input.pointer.util.addPointerInputChange
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin

/*
 * Page curl that follows the finger (owner, 21 December 2026, after Librera's turn; Vern's own code, Librera is GPL).
 *
 * The page is held at its left edge (the spine) and lifted where the finger takes it: by the top or bottom corner, or,
 * from the middle of the edge, by the edge itself, leaning a little with the finger. It bends round a roll whose axis
 * stands across the line from the page's corner to where that corner is now, so a drag up or down tilts the fold the
 * way paper would. Past the roll the page lies over itself, its back paper with the print faintly through it.
 *
 * Everything is worked out in "book" coordinates (left to right as the book reads, spine at x = 0); right-to-left
 * books are drawn mirrored. The pages are the pager's own live drawings (hardware display lists), so the text stays
 * sharp and nothing is copied into bitmaps.
 */

/** The fold for a page of [width] whose [corner] now lies at [point]; null while the page lies flat. */
internal data class CurlFold(
    /** Unit vector from the lifted corner's place towards where it was: the page's free side. */
    val nx: Float, val ny: Float,
    /** Where the bend starts, on the fold line. */
    val lx: Float, val ly: Float,
    /** The roll's radius. */
    val radius: Float,
    val distance: Float
) {
    val degrees: Float get() = (atan2(ny, nx) * 180.0 / PI).toFloat()

    companion object {
        fun of(width: Float, corner: Offset, point: Offset): CurlFold? {
            val vx = corner.x - point.x
            val vy = corner.y - point.y
            val dist = hypot(vx, vy)
            if (dist < .5f) return null
            val nx = vx / dist
            val ny = vy / dist
            val pi = PI.toFloat()
            // A slim roll while the page starts to lift and as it lands, fullest in the middle of the turn.
            val radius = max(.01f, min(width * .16f, min(dist / pi, (2 * width - dist) / pi)))
            val start = (dist + pi * radius) / 2
            return CurlFold(nx, ny, corner.x - start * nx, corner.y - start * ny, radius, dist)
        }
    }
}

/**
 * Where the lifted corner may be: the page stays bound at the spine and in one piece, so the corner is never further
 * from the spine than the page is wide, nor from the spine's other end than the page's diagonal.
 */
internal fun keepOnPage(point: Offset, corner: Offset, width: Float, height: Float): Offset {
    var p = point
    val hinge = Offset(0f, corner.y)
    val reach = p - hinge
    val d = reach.getDistance()
    if (d > width) p = hinge + reach * (width / d)
    val far = Offset(0f, if (corner.y < height / 2) height else 0f)
    if (corner.y <= 0f || corner.y >= height) {
        val diagonal = hypot(width, height)
        val r2 = p - far
        val d2 = r2.getDistance()
        if (d2 > diagonal) p = far + r2 * (diagonal / d2)
    }
    return p
}

/** Which way a drag at this point holds the page: by a corner, or by its edge between them. */
internal fun grabCorner(grabY: Float, width: Float, height: Float): Pair<Offset, Boolean> = when {
    grabY < height * EDGE_BAND -> Offset(width, 0f) to false
    grabY > height * (1 - EDGE_BAND) -> Offset(width, height) to false
    else -> Offset(width, grabY) to true
}

/** A part of a page that moves sideways by itself, such as a wide table: where it stands, and which ways it can still go. */
internal data class SidewaysArea(val bounds: Rect, val canGoBack: Boolean, val canGoOn: Boolean)

/** Whether a drag from [down] moves one of the [areas] and so leaves the page alone. [bookX] is how far it went as the book reads: less than 0 is onwards. */
internal fun movesSidewaysArea(down: Offset, bookX: Float, areas: List<SidewaysArea>): Boolean =
    areas.any { down in it.bounds && if (bookX < 0) it.canGoOn else it.canGoBack }

private const val EDGE_BAND = .3f
/** How far the fold may lean from upright when the page is held by its edge: about 15 degrees. */
private const val EDGE_LEAN = .27f
/** Slices of the roll: enough that its curve never shows steps, about one per 3 px of radius (12 to 28). */
private fun rollStrips(radius: Float) = (radius / 3f).toInt().coerceIn(12, 28)

@Stable
internal class CornerCurlState(val pager: PagerState, private val scope: CoroutineScope) {
    internal val layers = HashMap<Int, GraphicsLayer>()
    internal var place: LayoutCoordinates? = null
    internal val sideways = HashMap<ScrollState, LayoutCoordinates>()

    /** Those on the page in sight. The pages beside it are laid out too, but nothing of them is inside this place. */
    internal fun sidewaysAreas(): List<SidewaysArea> {
        val page = place?.takeIf { it.isAttached } ?: return emptyList()
        return sideways.filterValues { it.isAttached }.map { (scroll, area) ->
            SidewaysArea(page.localBoundingBoxOf(area), scroll.canScrollBackward, scroll.canScrollForward)
        }
    }

    var active by mutableStateOf(false)
        private set
    internal var point by mutableStateOf(Offset.Zero)
    internal var corner = Offset.Zero
    internal var byEdge = false
    internal var topPage = 0
    internal var underPage = 0
    /** True when the shown page is lifted away (to the next page); false when the previous page comes back over it. */
    internal var forward = true
    internal var size = Size.Zero
    private val anim = Animatable(0f)
    /**
     * Pictures of the two pages, taken once when a turn starts (owner's phone, 21 December 2026: redrawing the live
     * page once per roll slice, paper texture and all, took the GPU far past the frame budget). Bending a picture as
     * one mesh costs the same every frame, as Librera's turn does.
     */
    internal var topImage by mutableStateOf<android.graphics.Bitmap?>(null)
    internal var underImage by mutableStateOf<android.graphics.Bitmap?>(null)

    private fun turnedOver() = Offset(-corner.x, corner.y)

    internal fun canTurn(delta: Int) = pager.currentPage + delta in 0 until pager.pageCount

    internal fun begin(delta: Int, grab: Offset) {
        val (c, edge) = grabCorner(grab.y, size.width, size.height)
        corner = c; byEdge = edge
        forward = delta > 0
        val current = pager.currentPage
        topPage = if (forward) current else current - 1
        underPage = if (forward) current + 1 else current
        point = if (forward) corner else turnedOver()
        topImage = null; underImage = null
        val top = layers[topPage]; val under = layers[underPage]
        scope.launch {
            topImage = runCatching { top?.toImageBitmap()?.asAndroidBitmap() }.getOrNull()
            underImage = runCatching { under?.toImageBitmap()?.asAndroidBitmap() }.getOrNull()
        }
        active = true
    }

    /** The finger at [finger] after travelling [travel] from [grab]: the corner catches up with it gradually. */
    internal fun follow(finger: Offset, grab: Offset, travel: Float, catchUp: Float) {
        val k = max(0f, 1f - travel / max(1f, min(size.width * .6f, catchUp)))
        val start = if (forward) corner else turnedOver()
        var p = Offset(finger.x + (start.x - grab.x) * k, finger.y + (start.y - grab.y) * k)
        if (byEdge) {
            val room = max(0f, corner.x - p.x) * EDGE_LEAN
            p = Offset(p.x, corner.y + ((finger.y - grab.y) * .25f).coerceIn(-room, room))
        }
        point = keepOnPage(p, corner, size.width, size.height)
    }

    /** The finger let go moving at [velocity] px/s: the page finishes its turn or falls back, keeping that speed. */
    internal fun release(velocity: Offset, flingSpeed: Float) {
        val velocityX = velocity.x
        // As Librera: a fifth of the way, or a flick, is enough to turn; less and the page falls back.
        val done = (corner.x - point.x) / (corner.x - turnedOver().x)
        val turn = if (forward) velocityX < -flingSpeed || (velocityX <= flingSpeed && done > .2f)
            else velocityX > flingSpeed || (velocityX >= -flingSpeed && done < .8f)
        // Forward: the shown page lands turned over. Back: the previous page lands flat over the shown one.
        val target = if (forward == turn) turnedOver() else corner
        val pageChanges = turn
        // A short glide that slows to a stop, longer the further the page has to go (120 to 400 ms), as Librera's.
        val way = abs(target.x - point.x) / abs(corner.x - turnedOver().x)
        settle(target, lift = 0f, millis = (120 + 280 * way).toInt(), easing = Decelerate) {
            if (pageChanges) pager.scrollToPage(if (forward) pager.currentPage + 1 else pager.currentPage - 1)
        }
    }

    /** The turn is abandoned (a pinch began): the page lies back down where it was, no page change. */
    internal fun fallBack() {
        val target = if (forward) corner else turnedOver()
        settle(target, lift = 0f, millis = 160, easing = Decelerate) {}
    }

    /** A turn by a key, a tap or the voice moving on: lifted by the bottom corner, curving up a little as it goes. */
    fun turn(delta: Int) {
        if (active || size.width <= 0f || !canTurn(delta)) {
            if (!active && canTurn(delta)) scope.launch { pager.scrollToPage(pager.currentPage + delta) }
            return
        }
        begin(delta, Offset(size.width, size.height))
        val target = if (forward) turnedOver() else corner
        settle(target, lift = size.height * .12f, millis = 420) {
            pager.scrollToPage(pager.currentPage + delta)
        }
    }

    private fun settle(target: Offset, lift: Float, millis: Int, easing: androidx.compose.animation.core.Easing = FastOutSlowInEasing,
        landed: suspend () -> Unit) {
        val from = point
        scope.launch {
            anim.snapTo(0f)
            anim.animateTo(1f, tween(millis.coerceAtLeast(60), easing = easing)) {
                val t = value
                point = Offset(from.x + (target.x - from.x) * t, from.y + (target.y - from.y) * t - lift * sin(PI.toFloat() * t))
            }
            landed()
            // Let the pager draw the page it now shows before the turning picture goes.
            withFrameNanos { }
            withFrameNanos { }
            active = false
            topImage = null; underImage = null
        }
    }

    fun cancel() {
        scope.launch { anim.stop() }
        active = false
    }
}

@Composable
internal fun rememberCornerCurlState(pager: PagerState): CornerCurlState {
    val scope = androidx.compose.runtime.rememberCoroutineScope()
    return remember(pager) { CornerCurlState(pager, scope) }
}

/** Wraps one page: its drawing is kept as a display list the curl can draw anywhere. */
@Composable
internal fun CurlPage(state: CornerCurlState, page: Int, content: @Composable () -> Unit) {
    val layer = rememberGraphicsLayer()
    DisposableEffect(state, page, layer) {
        state.layers[page] = layer
        onDispose { if (state.layers[page] === layer) state.layers.remove(page) }
    }
    Box(Modifier.fillMaxSize().drawWithContent {
        layer.record { this@drawWithContent.drawContent() }
        drawLayer(layer)
    }) { CompositionLocalProvider(LocalPageCurl provides state, content = content) }
}

private val LocalPageCurl = staticCompositionLocalOf<CornerCurlState?> { null }

/** Goes before the `horizontalScroll` of [scroll]: a drag it can still follow is not taken by the page curl. */
@Composable
internal fun Modifier.movesUnderPageCurl(scroll: ScrollState): Modifier {
    val curl = LocalPageCurl.current ?: return this
    DisposableEffect(curl, scroll) { onDispose { curl.sideways.remove(scroll) } }
    return onGloballyPositioned { curl.sideways[scroll] = it }
}

/**
 * Takes horizontal drags for the curl. A drag is the curl's once it has gone further across than down; until then the
 * page underneath keeps the touch, so taps, long presses and selection work as before. Two fingers leave it alone, and
 * so does a drag that a wide table can follow.
 */
internal fun Modifier.cornerCurlGestures(state: CornerCurlState, enabled: Boolean, rtl: Boolean): Modifier =
    if (!enabled) this else onGloballyPositioned { state.place = it }.pointerInput(state, rtl) {
        // The corner reaches the finger within a short distance, so the page feels held, not dragged behind.
        val catchUp = 64.dp.toPx()
        val flingSpeed = 400.dp.toPx()
        awaitEachGesture {
            val down = awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
            if (state.active) return@awaitEachGesture
            fun book(o: Offset) = if (rtl) Offset(size.width - o.x, o.y) else o
            val grab = book(down.position)
            // As it was when the finger landed: a table that reaches its end under the finger keeps the drag.
            val sideways = state.sidewaysAreas()
            var moved = Offset.Zero
            var decided = false
            // Dragged past the first or last page: nothing turns, and it is not a tap on the page either.
            var nowhere = false
            val tracker = VelocityTracker()
            tracker.addPointerInputChange(down)
            while (true) {
                val event = awaitPointerEvent(PointerEventPass.Initial)
                if (event.changes.count { it.pressed } > 1) {
                    // A second finger: this is a pinch, not a turn. The page goes back to where it lay.
                    if (decided) state.fallBack()
                    return@awaitEachGesture
                }
                val change = event.changes.firstOrNull { it.id == down.id } ?: break
                tracker.addPointerInputChange(change)
                if (nowhere) change.consume()
                if (!change.pressed) {
                    if (decided) {
                        // On a busy phone most of a quick swipe arrives only here.
                        state.follow(book(change.position), grab, (book(change.position) - grab).getDistance(), catchUp)
                        val v = tracker.calculateVelocity()
                        state.release(Offset(v.x * if (rtl) -1f else 1f, v.y), flingSpeed)
                    }
                    break
                }
                val finger = book(change.position)
                if (!decided && !nowhere) {
                    moved = finger - grab
                    when (curlDragAxis(moved, viewConfiguration.touchSlop)) {
                        CurlDragAxis.Horizontal -> {
                            val delta = if (moved.x < 0) 1 else -1
                            if (movesSidewaysArea(down.position, moved.x, sideways)) return@awaitEachGesture
                            if (state.canTurn(delta)) {
                                state.size = Size(size.width.toFloat(), size.height.toFloat())
                                state.begin(delta, grab)
                                decided = true
                            } else {
                                nowhere = true
                                change.consume()
                            }
                        }
                        CurlDragAxis.Vertical -> return@awaitEachGesture
                        CurlDragAxis.Undecided -> Unit
                    }
                }
                if (decided) {
                    change.consume()
                    state.follow(finger, grab, (finger - grab).getDistance(), catchUp)
                }
            }
        }
    }

/** Draws the turn over the pager while a page is turning; nothing at all otherwise. */
@Composable
internal fun CornerCurlOverlay(state: CornerCurlState, paper: Color, modifier: Modifier = Modifier) {
    val rtl = LocalLayoutDirection.current == LayoutDirection.Rtl
    val mesh = remember { CurlMesh() }
    Box(modifier.fillMaxSize()
        .testTag(if (state.active) "book-curl-turning" else "book-curl-idle")
        .drawBehind {
            state.size = size
            if (!state.active) return@drawBehind
            val top = state.topImage
            val fold = CurlFold.of(size.width, state.corner, state.point)
            if (top == null || fold == null) {
                // The pictures arrive a frame after the turn starts; until then the page lies flat as it was.
                drawRect(paper)
                state.layers[state.topPage]?.let { drawLayer(it) }
                return@drawBehind
            }
            drawCurlMesh(top, state.underImage, fold, paper, rtl, mesh)
        })
}

// Librera's grid: fine enough that a thin roll's light changes smoothly instead of in blocks.
private const val MESH_W = 32
private const val MESH_H = 64
/** Android's DecelerateInterpolator: fast at first, slowing to rest. */
private val Decelerate = androidx.compose.animation.core.Easing { 1f - (1f - it) * (1f - it) }

/** The page as a grid of points, bent round the roll: its front, and its back where it has turned over. */
private class CurlMesh {
    val front = FloatArray((MESH_W + 1) * (MESH_H + 1) * 2)
    val back = FloatArray(front.size)
    val frontLight = IntArray((MESH_W + 1) * (MESH_H + 1))
    val backLight = IntArray(frontLight.size)
    val paint = android.graphics.Paint(android.graphics.Paint.FILTER_BITMAP_FLAG or android.graphics.Paint.ANTI_ALIAS_FLAG)
    val faint = android.graphics.Paint(android.graphics.Paint.FILTER_BITMAP_FLAG).apply { alpha = 36 }
    var paperBitmap: android.graphics.Bitmap? = null
    var paperColor = 0

    fun paper(color: Int): android.graphics.Bitmap {
        val ready = paperBitmap
        if (ready != null && paperColor == color) return ready
        return android.graphics.Bitmap.createBitmap(2, 2, android.graphics.Bitmap.Config.ARGB_8888).apply { eraseColor(color) }
            .also { paperBitmap = it; paperColor = color }
    }
}

private fun grey(light: Float): Int {
    val v = (255 * light.coerceIn(0f, 1f)).toInt()
    return android.graphics.Color.argb(255, v, v, v)
}

private fun DrawScope.drawCurlMesh(top: android.graphics.Bitmap, under: android.graphics.Bitmap?, fold: CurlFold, paper: Color, rtl: Boolean, mesh: CurlMesh) {
    val w = size.width
    val h = size.height
    val r = fold.radius
    val pi = PI.toFloat()
    val half = pi * r / 2
    val greyEnd = w * .6f
    var k = 0
    for (j in 0..MESH_H) {
        val y = h * j / MESH_H
        for (i in 0..MESH_W) {
            val sx = w * i / MESH_W
            val bx = if (rtl) w - sx else sx
            val d = (bx - fold.lx) * fold.nx + (y - fold.ly) * fold.ny
            // Front: up to the top of the roll. Points past it gather there, so their triangles vanish.
            val df = min(d, half)
            val movedF = if (df <= 0f) df else r * sin(df / r)
            val lightF = if (df <= 0f) 1f else 1f - .4f * sin(df / r)
            // Back: from the top of the roll on, round it and then flat over the page.
            val db = max(d, half)
            val movedB: Float
            val lightB: Float
            if (db < pi * r) {
                movedB = r * sin(db / r)
                lightB = min(1f, .62f - .5f * kotlin.math.cos(db / r))
            } else {
                movedB = pi * r - db
                lightB = 1f - .14f * min(1f, (db - pi * r) / greyEnd)
            }
            val fx = bx + (movedF - d) * fold.nx
            val fy = y + (movedF - d) * fold.ny
            val bxx = bx + (movedB - d) * fold.nx
            val byy = y + (movedB - d) * fold.ny
            mesh.front[2 * k] = if (rtl) w - fx else fx; mesh.front[2 * k + 1] = fy
            mesh.back[2 * k] = if (rtl) w - bxx else bxx; mesh.back[2 * k + 1] = byy
            mesh.frontLight[k] = grey(lightF)
            mesh.backLight[k] = grey(lightB)
            k++
        }
    }
    // The page underneath, then the shade the lifted page casts on it beside the roll.
    if (under != null) drawImage(under.asImageBitmap()) else drawRect(paper)
    withTransform({
        if (rtl) scale(-1f, 1f, center)
        translate(fold.lx, fold.ly)
        rotate(fold.degrees, Offset.Zero)
    }) {
        val span = hypot(w, h) * 2
        val shadow = max(1f, r + min(r * 2.5f, w * .18f))
        drawRect(Brush.horizontalGradient(listOf(Color.Black.copy(alpha = .28f), Color.Transparent), startX = r, endX = r + shadow),
            topLeft = Offset(r, -span), size = Size(shadow, span * 2))
    }
    val canvas = drawContext.canvas.nativeCanvas
    canvas.drawBitmapMesh(top, MESH_W, MESH_H, mesh.front, 0, mesh.frontLight, 0, mesh.paint)
    // The leaf's back: paper lit by the roll, with the print faintly through it.
    canvas.drawBitmapMesh(mesh.paper(paper.toArgb()), MESH_W, MESH_H, mesh.back, 0, mesh.backLight, 0, mesh.paint)
    canvas.drawBitmapMesh(top, MESH_W, MESH_H, mesh.back, 0, null, 0, mesh.faint)
}
