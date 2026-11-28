package com.aislebyte.mira.ui

import androidx.compose.foundation.Canvas
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.graphics.Paint
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.boundsInWindow
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import com.aislebyte.core.*
import kotlin.math.sin

internal class SceneAnchors {
    val points = mutableStateMapOf<LayerTarget, Offset>()
}

internal val LocalSceneAnchors = staticCompositionLocalOf<SceneAnchors?> { null }

@Composable
internal fun Modifier.sceneAnchor(target: LayerTarget, endpoint: Offset? = null): Modifier {
    val anchors = LocalSceneAnchors.current ?: return this
    var layout by remember(anchors, target) { mutableStateOf<LayoutCoordinates?>(null) }
    fun update(coordinates: LayoutCoordinates) {
        val bounds = coordinates.boundsInRoot()
        val point = when (target) {
            LayerTarget.INPUT -> Offset(bounds.left + bounds.width * .1f, bounds.center.y)
            LayerTarget.REPLY -> endpoint?.let(coordinates::localToRoot)
            else -> bounds.center
        }
        if (bounds.isEmpty || point == null || !bounds.contains(point)) anchors.points.remove(target)
        else anchors.points[target] = point
    }
    DisposableEffect(anchors, target) { onDispose { anchors.points.remove(target) } }
    SideEffect { layout?.takeIf { it.isAttached }?.let(::update) }
    return onGloballyPositioned { layout = it; update(it) }
}

internal val LocalDrawnStroke = staticCompositionLocalOf<((LayerCue) -> Unit)?> { null }

/** Only pixels are redrawn. The original measurement, semantics and event handling stay on the host. */
@Composable
internal fun Modifier.sceneLayers(target: LayerTarget, layers: List<LayerCue>, progress: Float): Modifier {
    if (layers.none { it.op != LayerOp.CURSOR && it.from == target }) return this
    val report = LocalDrawnStroke.current
    val placement = if (report != null && layers.any { it.from == target && it.trace != null })
        remember { arrayOfNulls<LayoutCoordinates>(1) } else null
    val host = if (placement == null) this else onGloballyPositioned { placement[0] = it }
    return host.drawWithContent {
        drawContent()
        val visible = placement?.get(0)?.takeIf { it.isAttached }?.let { coordinates ->
            val clipped = coordinates.boundsInWindow()
            if (clipped.isEmpty) Rect.Zero else Rect(coordinates.windowToLocal(clipped.topLeft), coordinates.windowToLocal(clipped.bottomRight))
        }
        for (cue in layers) {
            if (cue.from != target || cue.op == LayerOp.CURSOR) continue
            val phase = cue.phase(progress) ?: continue
            val weight = sin(Math.PI * phase).toFloat()
            val area = cue.region
            val bounds = if (area != null) {
                Rect(size.width * area.left / 100f, size.height * area.top / 100f,
                    size.width * area.right / 100f, size.height * area.bottom / 100f)
            } else {
                val top = when (cue.op) {
                    LayerOp.GHOST -> size.height * .20f
                    LayerOp.SLICE -> size.height * .52f
                    else -> 0f
                }
                Rect(0f, top, size.width, if (cue.op == LayerOp.DIM) size.height else top + size.height * .22f)
            }
            val pose = cue.pose
            if (pose != null) {
                val drewStroke = drawAuthoredLayer(bounds, pose, cue.trace, phase, visible) { this@drawWithContent.drawContent() }
                if (drewStroke) report?.invoke(cue)
                continue
            }
            if (cue.op == LayerOp.DIM) {
                drawRect(Color.Black.copy(alpha = .16f * weight), bounds.topLeft, bounds.size)
                continue
            }
            val canvas = drawContext.canvas
            val opacity = if (cue.op == LayerOp.GHOST || cue.op == LayerOp.MIRROR) .32f else .65f
            canvas.saveLayer(bounds, Paint().apply { alpha = weight * opacity })
            try {
                clipRect(bounds.left, bounds.top, bounds.right, bounds.bottom) {
                    val shift = minOf(6.dp.toPx(), bounds.width / 4f) * weight
                    when (cue.op) {
                        LayerOp.MIRROR -> scale(-1f, 1f, bounds.center) { this@drawWithContent.drawContent() }
                        LayerOp.WEAVE -> {
                            clipRect(bottom = bounds.center.y) {
                                translate(left = shift) { this@drawWithContent.drawContent() }
                            }
                            clipRect(top = bounds.center.y) {
                                translate(left = -shift) { this@drawWithContent.drawContent() }
                            }
                        }
                        LayerOp.GHOST, LayerOp.SLICE -> {
                            val dx = if (cue.op == LayerOp.GHOST) -5.dp.toPx() * weight else 6.dp.toPx() * weight
                            translate(left = dx) { this@drawWithContent.drawContent() }
                        }
                        LayerOp.CURSOR, LayerOp.DIM, LayerOp.TRACE, LayerOp.WARP -> Unit
                    }
                }
            } finally {
                canvas.restore()
            }
        }
    }
}

/** Clip the segment itself: a diagonal's bounding box can overlap an otherwise empty viewport corner. */
private fun Rect.containsSegment(start: Offset, end: Offset): Boolean {
    val delta = end - start
    var enter = 0f
    var leave = 1f
    fun clipAxis(p: Float, d: Float, low: Float, high: Float): Boolean {
        if (d == 0f) return p in low..high
        val a = (low - p) / d
        val b = (high - p) / d
        enter = maxOf(enter, minOf(a, b))
        leave = minOf(leave, maxOf(a, b))
        return enter < leave
    }
    return clipAxis(start.x, delta.x, left, right) && clipAxis(start.y, delta.y, top, bottom) &&
        delta.getDistance() * (leave - enter) >= 1f
}

private fun DrawScope.drawAuthoredLayer(
    bounds: Rect, pose: LayerPose, trace: LayerTrace?, phase: Float, visible: Rect?, drawOriginal: () -> Unit
): Boolean {
    var drewStroke = false
    val weight = pose.weight(phase)
    val alpha = pose.opacity / 100f * weight
    val zoom = 1f + (pose.zoom / 100f - 1f) * weight
    clipRect(bounds.left, bounds.top, bounds.right, bounds.bottom) {
        withTransform({
            translate(bounds.width * pose.dx / 100f * weight, bounds.height * pose.dy / 100f * weight)
            rotate(pose.degrees * weight, bounds.center)
            scale(zoom, zoom, bounds.center)
        }) {
            if (trace != null) {
                val color = when (trace.ink) {
                    TraceInk.ASH -> Color(0xFFB8B7BD)
                    TraceInk.RUST -> Color(0xFFAB6460)
                    TraceInk.ICE -> Color(0xFF87B5BB)
                }.copy(alpha = alpha)
                fun point(p: TracePoint) = Offset(bounds.left + bounds.width * p.x / 10f,
                    bounds.top + bounds.height * p.y / 10f)
                val t = phase * phase * (3f - 2f * phase)
                fun vertex(index: Int): Offset {
                    val end = point(trace.points[index])
                    val start = trace.origin?.let { point(it.points[index]) } ?: return end
                    return start + (end - start) * t
                }
                val fraction = when (trace.playback) {
                    StrokePlayback.STILL -> 1f
                    StrokePlayback.WRITE -> t
                    StrokePlayback.ERASE -> 1f - t
                }
                val segments = fraction * trace.points.lastIndex
                val clip = visible?.intersect(bounds)
                val radians = Math.toRadians((pose.degrees * weight).toDouble())
                val cosine = kotlin.math.cos(radians).toFloat()
                val sine = kotlin.math.sin(radians).toFloat()
                fun onHost(point: Offset): Offset {
                    val d = (point - bounds.center) * zoom
                    return bounds.center + Offset(d.x * cosine - d.y * sine + bounds.width * pose.dx / 100f * weight,
                        d.x * sine + d.y * cosine + bounds.height * pose.dy / 100f * weight)
                }
                for (index in 1 until trace.points.size) {
                    val segment = (segments - (index - 1)).coerceIn(0f, 1f)
                    if (segment <= 0f) break
                    val start = vertex(index - 1)
                    val end = start + (vertex(index) - start) * segment
                    val width = 1.5.dp.toPx()
                    drawLine(color, start, end, width)
                    if (!drewStroke && clip != null && !clip.isEmpty && alpha >= 1f / 255 && clip.containsSegment(onHost(start), onHost(end))) {
                        val half = width / 2
                        drewStroke = !drawContext.canvas.nativeCanvas.quickReject(
                            minOf(start.x, end.x) - half, minOf(start.y, end.y) - half,
                            maxOf(start.x, end.x) + half, maxOf(start.y, end.y) + half)
                    }
                }
            } else {
                val canvas = drawContext.canvas
                canvas.saveLayer(bounds, Paint().apply { this.alpha = alpha })
                try {
                    clipRect(bounds.left, bounds.top, bounds.right, bounds.bottom) { drawOriginal() }
                } finally {
                    canvas.restore()
                }
            }
        }
    }
    return drewStroke
}

@Composable
internal fun LayerCursors(anchors: SceneAnchors?, layers: List<LayerCue>, progress: Float, color: Color, modifier: Modifier, route: RouteLeg? = null) {
    if (anchors == null) return
    val paths = layers.filter { it.op == LayerOp.CURSOR && it.phase(progress) != null &&
        it.from in anchors.points && it.to in anchors.points }
    if (paths.isEmpty() && route == null) return
    var origin by remember { mutableStateOf(Offset.Unspecified) }
    Canvas(modifier.testTag(if (route == null) "scene_layer_cursor" else "scene_route_mark").onGloballyPositioned { origin = it.positionInRoot() }) {
        if (origin == Offset.Unspecified) return@Canvas
        if (route != null) {
            val from = anchors.points[route.from]
            val to = anchors.points[route.to]
            if (from != null && to != null) drawRouteMark(route, from - origin, to - origin, progress, color)
        }
        for (cue in paths) {
            val start = anchors.points[cue.from] ?: continue
            val end = anchors.points[cue.to] ?: continue
            val t = cue.phase(progress) ?: continue
            val curve = t * t * (3f - 2f * t)
            val point = start + (end - start) * curve - origin
            drawLine(color.copy(alpha = .65f * sin(Math.PI * t).toFloat()), point,
                point + Offset(0f, 6.dp.toPx()), strokeWidth = 2.dp.toPx())
        }
    }
}

private fun DrawScope.drawRouteMark(leg: RouteLeg, start: Offset, end: Offset, progress: Float, ink: Color) {
    val t = progress.coerceIn(0f, 1f)
    val travel = leg.travelAt(t)
    val u = travel * travel * (3f - 2f * travel)
    val vector = end - start
    val length = vector.getDistance()
    var center = start + vector * u
    if (length > 1f && leg.bend != RouteBend.LINE) {
        val side = if (leg.bend == RouteBend.LEFT) 1f else -1f
        val arc = side * minOf(24.dp.toPx(), length * .18f) * (4f * u * (1f - u))
        center += Offset(vector.y, -vector.x) * (arc / length)
    }
    val enter = if (leg.first) minOf(1f, t * 5) else 1f
    val leave = if (leg.last) minOf(1f, (1f - t) * 5) else 1f
    val color = ink.copy(alpha = .68f * enter * leave)
    val unit = 1.dp.toPx()
    when (leg.glyph) {
        SceneGlyph.DOT -> drawCircle(color, 2.5f * unit, center)
        SceneGlyph.RING -> drawCircle(color, 4 * unit, center, style = Stroke(1.5f * unit))
        SceneGlyph.BLOCK -> drawRect(color, center - Offset(2 * unit, 2 * unit), Size(4 * unit, 4 * unit))
        SceneGlyph.CURSOR -> drawLine(color, center - Offset(0f, 3 * unit), center + Offset(0f, 3 * unit), 2 * unit)
    }
}
