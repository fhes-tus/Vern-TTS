package com.veritas.reader.ui.screens

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.VectorConverter
import androidx.compose.animation.core.spring
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedback
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.onPlaced
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.unit.toSize
import androidx.compose.ui.zIndex
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch

/*
 * Arranging books by hand (owner, 21 December 2026): press and hold a book, then move it.
 *  - The book lifts (a little larger, with a shadow) and stays under the finger wherever it goes, across rows too:
 *    the gesture belongs to the whole list, so a book moving to another row does not end it.
 *  - It takes another book's place once the finger is over that book's middle; the others slide aside.
 *  - Let go and it glides into its place. Held without moving, it is picked instead (selection).
 */
@Stable
internal class LibraryReorderState(private val scope: CoroutineScope) {
    var draggingId by mutableStateOf<String?>(null)
        private set
    var settlingId by mutableStateOf<String?>(null)
        private set
    /** The finger, in root coordinates. */
    var pointer by mutableStateOf(Offset.Zero)
        private set
    private var grab = Offset.Zero
    /** Each book's place, as state: the dragged book is redrawn the moment its own place moves (no one-frame jump). */
    internal val rects = androidx.compose.runtime.mutableStateMapOf<String, Rect>()
    internal val indices = HashMap<String, Int>()
    internal val drop = Animatable(Offset.Zero, Offset.VectorConverter)
    internal var listOrigin = Offset.Zero
    val active: Boolean get() = draggingId != null || settlingId != null

    fun bookAt(root: Offset): String? = rects.entries.firstOrNull { it.value.contains(root) }?.key

    fun start(id: String, root: Offset) {
        grab = root - (rects[id]?.topLeft ?: root)
        pointer = root
        draggingId = id
    }

    fun move(root: Offset) { pointer = root }

    /** Where the dragged book is drawn, relative to the place it is laid out in. */
    fun dragOffset(id: String): Offset = pointer - grab - (rects[id]?.topLeft ?: Offset.Zero)

    /** The book under the finger's middle that the dragged one should swap with, if any. */
    fun target(): String? {
        val dragging = draggingId ?: return null
        return rects.entries.firstOrNull { (id, rect) ->
            id != dragging && Rect(rect.left + rect.width * .2f, rect.top + rect.height * .2f,
                rect.right - rect.width * .2f, rect.bottom - rect.height * .2f).contains(pointer)
        }?.key
    }

    /** The finger let go: the book glides from where it is drawn into its place. */
    fun finish() {
        val id = draggingId ?: return
        val from = dragOffset(id)
        settlingId = id
        draggingId = null
        scope.launch {
            drop.snapTo(from)
            drop.animateTo(Offset.Zero, spring(dampingRatio = .78f, stiffness = Spring.StiffnessMediumLow))
            if (settlingId == id) settlingId = null
        }
    }
}

@Composable
internal fun rememberLibraryReorderState(): LibraryReorderState {
    val scope = rememberCoroutineScope()
    return remember { LibraryReorderState(scope) }
}

/** The whole list's gesture: hold to pick or lift a book, move to arrange it. */
@Composable
internal fun Modifier.libraryReorderGestures(
    state: LibraryReorderState, enabled: Boolean, haptic: HapticFeedback,
    onSelect: (String) -> Unit, onSwap: (dragged: String, target: String) -> Boolean, onDrop: () -> Unit
): Modifier {
    // The gesture outlives recompositions (a drag must not restart when the order changes), so it reads the latest
    // callbacks, and through them the latest order of books.
    val select by androidx.compose.runtime.rememberUpdatedState(onSelect)
    val swap by androidx.compose.runtime.rememberUpdatedState(onSwap)
    val drop by androidx.compose.runtime.rememberUpdatedState(onDrop)
    return reorderGestures(state, enabled, haptic, { select(it) }, { a, b -> swap(a, b) }, { drop() })
}

private fun Modifier.reorderGestures(
    state: LibraryReorderState, enabled: Boolean, haptic: HapticFeedback,
    onSelect: (String) -> Unit, onSwap: (dragged: String, target: String) -> Boolean, onDrop: () -> Unit
): Modifier = onGloballyPositioned { state.listOrigin = it.positionInRoot() }
    .then(if (!enabled) Modifier else Modifier.pointerInput(state) {
        awaitEachGesture {
            val down = awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
            val book = state.bookAt(down.position + state.listOrigin) ?: return@awaitEachGesture
            val slop = viewConfiguration.touchSlop
            // Held still for the long-press time: picked or lifted. Moving first is a scroll, lifting first a tap.
            var moved = false
            val held = withTimeoutOrNull(viewConfiguration.longPressTimeoutMillis) {
                while (true) {
                    val event = awaitPointerEvent(PointerEventPass.Initial)
                    val change = event.changes.firstOrNull { it.id == down.id }
                    if (change == null || !change.pressed) return@withTimeoutOrNull false
                    if ((change.position - down.position).getDistance() > slop) { moved = true; return@withTimeoutOrNull false }
                }
                @Suppress("UNREACHABLE_CODE") false
            } ?: true
            if (!held || moved) return@awaitEachGesture
            haptic.performHapticFeedback(HapticFeedbackType.LongPress)
            var dragging = false
            while (true) {
                val event = awaitPointerEvent(PointerEventPass.Initial)
                val change = event.changes.firstOrNull { it.id == down.id } ?: break
                // Measured from where the finger went down, not from the change: a consumed change reports no movement,
                // which kept every hold a "select" (owner, 21 December 2026).
                val travel = change.position - down.position
                // The card under the finger must not also take this as a tap or a long press.
                event.changes.forEach { it.consume() }
                if (!change.pressed) {
                    if (dragging) { state.finish(); onDrop() } else onSelect(book)
                    break
                }
                val root = change.position + state.listOrigin
                if (!dragging && travel.getDistance() > slop) { dragging = true; state.start(book, down.position + state.listOrigin) }
                if (dragging) {
                    state.move(root)
                    state.target()?.let { target ->
                        val dragged = state.draggingId
                        if (dragged != null && onSwap(dragged, target)) haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                    }
                }
            }
        }
    })

/** One book of the arrangeable list: lifts while dragged, glides to its new place when the order changes. */
@Composable
internal fun Modifier.libraryReorderItem(state: LibraryReorderState, id: String, index: Int, reduceMotion: Boolean): Modifier {
    val placement = remember { Animatable(Offset.Zero, Offset.VectorConverter) }
    // Set during placement, read in the same frame's drawing: the book is drawn at its old place from the very first
    // frame at its new one, so it never flashes at the new place before gliding there.
    val startFrom = remember { mutableStateOf<Offset?>(null) }
    val scope = rememberCoroutineScope()
    val dragging = state.draggingId == id
    val settling = state.settlingId == id
    // A lifted book that changes row is a new tile: it starts lifted instead of growing again from flat.
    val lift = remember { Animatable(if (dragging) 1f else 0f) }
    androidx.compose.runtime.LaunchedEffect(dragging) {
        lift.animateTo(if (dragging) 1f else 0f, spring(dampingRatio = .8f, stiffness = Spring.StiffnessMediumLow))
    }
    return this
        .onPlaced { coordinates: LayoutCoordinates ->
            val rect = Rect(coordinates.positionInRoot(), coordinates.size.toSize())
            val old = state.rects[id]
            val oldIndex = state.indices[id]
            state.indices[id] = index
            if (old?.topLeft != rect.topLeft) state.rects[id] = rect
            if (old != null && oldIndex != null && oldIndex != index && state.active && !dragging && !settling && !reduceMotion) {
                val from = (startFrom.value ?: placement.value) + (old.topLeft - rect.topLeft)
                startFrom.value = from
                scope.launch {
                    placement.snapTo(from)
                    startFrom.value = null
                    placement.animateTo(Offset.Zero, spring(dampingRatio = .9f, stiffness = Spring.StiffnessMediumLow))
                }
            }
        }
        .zIndex(if (dragging || settling) 100f else 0f)
        .graphicsLayer {
            val shift = when {
                dragging -> state.dragOffset(id)
                settling -> state.drop.value
                else -> startFrom.value ?: placement.value
            }
            translationX = shift.x
            translationY = shift.y
            val grow = if (reduceMotion) 0f else .06f * lift.value
            scaleX = 1f + grow
            scaleY = 1f + grow
            shadowElevation = 28f * lift.value
        }
}
