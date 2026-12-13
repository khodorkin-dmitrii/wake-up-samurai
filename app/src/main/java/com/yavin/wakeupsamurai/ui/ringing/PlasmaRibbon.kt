package com.yavin.wakeupsamurai.ui.ringing

import android.content.res.Resources
import android.graphics.BitmapFactory
import android.graphics.BitmapShader
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Shader
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.toArgb
import com.yavin.wakeupsamurai.R
import kotlin.math.hypot
import kotlin.math.min
import kotlin.math.roundToInt

internal const val MAX_ROUTE_POINTS = 6
private const val MAX_SECTIONS = MAX_ROUTE_POINTS + 4 // two gradient stops and two caps
private const val GLOW_HALF_WIDTH = 3.25f
private const val BLUE_STOP = 0.1f
private const val MAGENTA_STOP = 0.58f

/** Parallel cross sections partition the strip into disjoint slabs along the gradient axis.
 * Bend noise is perpendicular to that axis. Even the vertical rise has projected slope
 * bounded by 0.12 * 1.35 * PI < 1, so generated routes always advance along it.
 */
internal class RibbonGeometry {
    val positions = FloatArray(4 * MAX_SECTIONS)
    val fractions = FloatArray(MAX_SECTIONS)
    private val projection = FloatArray(MAX_ROUTE_POINTS)
    private val stretch = FloatArray(MAX_ROUTE_POINTS)
    var sections = 0
        private set
    private val centers = FloatArray(MAX_SECTIONS * 2)
    private val normals = FloatArray(MAX_SECTIONS * 2)
    private var axisX = 0f
    private var axisY = 0f
    private var capLimit = 0f

    fun build(points: FloatArray, count: Int, halfWidth: Float, full: Boolean = false): Int {
        sections = 0
        if (count < 2 || halfWidth <= 0f) return 0
        val last = 2 * (count - 1)
        val dx = points[last] - points[0]
        val dy = points[last + 1] - points[1]
        val length = hypot(dx, dy)
        if (length < 0.001f) return 0
        val ux = dx / length
        val uy = dy / length
        var previous = 0
        projection[0] = 0f
        stretch[0] = 1f
        for (i in 1 until count) {
            val x = points[2 * i] - points[0]
            val y = points[2 * i + 1] - points[1]
            val along = if (i == count - 1) length else x * ux + y * uy
            projection[i] = along
            stretch[i] = 1f
            val advance = along - projection[previous]
            if (advance <= 0f) continue
            val segment = hypot(points[2 * i] - points[2 * previous], points[2 * i + 1] - points[2 * previous + 1])
            // Compensate for oblique slices, limiting spikes at steep turns.
            val scale = min(1.5f, segment / advance)
            stretch[previous] = maxOf(stretch[previous], scale)
            stretch[i] = scale
            previous = i
        }

        axisX = ux
        axisY = uy
        capLimit = length * 0.5f
        section(points[0], points[1], -uy, ux, 1f, 0f)
        section(points[0], points[1], -uy, ux, stretch[0], 0f)
        previous = 0
        for (i in 1 until count) {
            val from = projection[previous] / length
            val to = projection[i] / length
            if (to <= from) continue
            val x = points[2 * i]
            val y = points[2 * i + 1]
            for (stopIndex in 0..1) {
                val stop = if (stopIndex == 0) BLUE_STOP else MAGENTA_STOP
                if (stop <= from || stop >= to) continue
                val t = (stop - from) / (to - from)
                val sx = points[2 * previous]
                val sy = points[2 * previous + 1]
                val scale = stretch[previous] + (stretch[i] - stretch[previous]) * t
                section(sx + (x - sx) * t, sy + (y - sy) * t, -uy, ux, scale, stop)
            }
            section(x, y, -uy, ux, stretch[i], to)
            previous = i
        }
        section(points[last], points[last + 1], -uy, ux, 1f, 1f)
        resize(halfWidth, full)
        return sections
    }

    private fun section(x: Float, y: Float, nx: Float, ny: Float, width: Float, t: Float) {
        val k = sections * 2
        centers[k] = x
        centers[k + 1] = y
        normals[k] = nx * width
        normals[k + 1] = ny * width
        fractions[sections++] = t
    }

    fun resize(halfWidth: Float, full: Boolean = false) {
        // Full ribbons fade the white core here too. A glow-sized cap extends it past the glass.
        val cap = min(if (full) halfWidth / GLOW_HALF_WIDTH * 0.2f else halfWidth * 0.65f, capLimit)
        for (i in 0 until sections) {
            val shift = when (i) {
                0 -> -cap
                sections - 1 -> cap
                else -> 0f
            }
            val x = centers[2 * i] + axisX * shift
            val y = centers[2 * i + 1] + axisY * shift
            val dx = normals[2 * i] * halfWidth
            val dy = normals[2 * i + 1] * halfWidth
            positions[4 * i] = x - dx
            positions[4 * i + 1] = y - dy
            positions[4 * i + 2] = x + dx
            positions[4 * i + 3] = y + dy
        }
    }
}

// Signed distances in base stroke widths. The outside samples retain one transparent texel.
private val bands = floatArrayOf(
    -3.25f * 231 / 255, -0.56f, -0.44f, -0.16f, -0.08f,
    0.08f, 0.16f, 0.44f, 0.56f, 3.25f * 243 / 255,
)

internal class ArcMesh {
    val geometry = RibbonGeometry()
    var routeDirty = true
    var width = Float.NaN
    var mode: PlasmaRenderer? = null
    var positions = FloatArray(0)
    var colors = IntArray(0)
    var intensity = Float.NaN
    var blue = Color.Unspecified
    var magenta = Color.Unspecified
    var primary = Color.Unspecified
    var solid = false
    var glowOff = false

    fun invalidateRoute() { routeDirty = true }
}

internal class PlasmaRibbon(resources: Resources) {
    private val bitmap = BitmapFactory.decodeResource(resources, R.drawable.plasma_glow_profile)
    private val paint = Paint(Paint.FILTER_BITMAP_FLAG).apply {
        shader = BitmapShader(bitmap, Shader.TileMode.CLAMP, Shader.TileMode.CLAMP)
    }
    private fun coordinates(columns: Int, trimmed: Boolean) = FloatArray(MAX_SECTIONS * columns * 2) {
        val column = it / 2 % columns
        when {
            it % 2 == 1 -> 2f
            columns > 2 -> 128f + bands[column] * 255f / 6.5f
            trimmed -> if (column == 0) 12.5f else 249.5f
            else -> if (column == 0) 0.5f else 255.5f
        }
    }
    private val originalUv = coordinates(2, false)
    private val trimmedUv = coordinates(2, true)
    private val fullUv = coordinates(bands.size, true)
    private val indices = ShortArray((MAX_SECTIONS - 1) * (bands.size - 1) * 6).apply {
        var k = 0
        for (row in 0 until MAX_SECTIONS - 1) for (col in 0 until bands.lastIndex) {
            val a = row * bands.size + col
            val b = a + bands.size
            this[k++] = a.toShort()
            this[k++] = b.toShort()
            this[k++] = (a + 1).toShort()
            this[k++] = (a + 1).toShort()
            this[k++] = b.toShort()
            this[k++] = (b + 1).toShort()
        }
    }

    // Match the bilinear alpha at V=2 for source-over compensation in the body.
    private val profile = FloatArray(bands.size) { i ->
        val x = fullUv[i * 2] - 0.5f
        val left = x.toInt()
        fun alpha(u: Int) = ((bitmap.getPixel(u, 1) ushr 24) + (bitmap.getPixel(u, 2) ushr 24)) / 510f
        alpha(left) * (1f - (x - left)) + alpha(left + 1) * (x - left)
    }

    fun draw(
        canvas: Canvas, mesh: ArcMesh, points: FloatArray, count: Int, width: Float, intensity: Float,
        primary: Color, blue: Color, magenta: Color, config: PlasmaDiagnosticsConfig,
    ) {
        val mode = config.renderer
        val full = mode == PlasmaRenderer.FULL_RIBBON
        val columns = if (full) bands.size else 2
        val g = mesh.geometry
        val changed = mesh.routeDirty || mesh.mode != mode
        val sizeChanged = mesh.width != width
        if (mesh.routeDirty) {
            g.build(points, count, width * GLOW_HALF_WIDTH, full)
            mesh.routeDirty = false
        } else if (sizeChanged || mesh.mode != mode) {
            g.resize(width * GLOW_HALF_WIDTH, full)
        }
        mesh.width = width
        val n = g.sections
        if (n == 0) return
        val floats = n * columns * 2
        if (mesh.colors.size < floats) {
            mesh.colors = IntArray(MAX_SECTIONS * columns * 2)
            mesh.positions = FloatArray(mesh.colors.size)
        }
        val original = mode == PlasmaRenderer.TEXTURED_RIBBON
        val positions = if (original) g.positions else mesh.positions
        if (!original && (changed || sizeChanged)) {
            for (i in 0 until n) for (j in 0 until columns) {
                val d = if (full) bands[j] else if (j == 0) bands.first() else bands.last()
                val t = 0.5f + d / 6.5f
                val k = 2 * (i * columns + j)
                val a = 4 * i
                positions[k] = g.positions[a] + (g.positions[a + 2] - g.positions[a]) * t
                positions[k + 1] = g.positions[a + 1] + (g.positions[a + 3] - g.positions[a + 1]) * t
            }
        }
        val solid = config.gradientOff
        if (changed || mesh.intensity != intensity || mesh.solid != solid || mesh.glowOff != config.glowOff ||
            mesh.primary != primary || mesh.blue != blue || mesh.magenta != magenta
        ) {
            mesh.mode = mode
            mesh.intensity = intensity
            mesh.solid = solid
            mesh.glowOff = config.glowOff
            mesh.primary = primary
            mesh.blue = blue
            mesh.magenta = magenta
            val end = lerp(Color.Magenta, primary, 0.08f).toArgb()
            val b = blue.toArgb()
            val m = magenta.toArgb()
            for (i in 0 until n) {
                val t = g.fractions[i]
                val rgb = when {
                    solid -> m
                    t <= BLUE_STOP -> mix(-1, b, t / BLUE_STOP)
                    t <= MAGENTA_STOP -> mix(b, m, (t - BLUE_STOP) / (MAGENTA_STOP - BLUE_STOP))
                    else -> mix(m, end, (t - MAGENTA_STOP) / (1f - MAGENTA_STOP))
                }
                val cap = i == 0 || i == n - 1
                for (j in 0 until columns) {
                    mesh.colors[i * columns + j] = when {
                        cap -> rgb and 0xffffff
                        full -> composite(rgb, j, intensity, config.glowOff)
                        else -> ((255f * 0.46f * intensity).roundToInt() shl 24) or (rgb and 0xffffff)
                    }
                }
            }
        }
        val uv = if (full) fullUv else if (original) originalUv else trimmedUv
        canvas.drawVertices(
            if (full) Canvas.VertexMode.TRIANGLES else Canvas.VertexMode.TRIANGLE_STRIP,
            floats, positions, 0, uv, 0, mesh.colors, 0,
            if (full) indices else null, 0, if (full) (n - 1) * bands.lastIndex * 6 else 0, paint,
        )
    }

    private fun composite(rgb: Int, j: Int, intensity: Float, glowOff: Boolean): Int {
        val distance = kotlin.math.abs(bands[j])
        val glow = if (glowOff) 0f else 0.46f * intensity
        if (distance > 0.5f) return ((255 * glow).roundToInt() shl 24) or (rgb and 0xffffff)
        val body = intensity * 0.5f
        val white = if (distance < 0.12f) intensity * 0.92f else 0f
        val alpha = white + (1 - white) * (body + (1 - body) * glow * profile[j])
        val corrected = min(1f, alpha / profile[j])
        return ((255 * corrected).roundToInt() shl 24) or mix(rgb, -1, white / alpha)
    }

    private fun mix(a: Int, b: Int, t: Float): Int {
        fun channel(shift: Int): Int {
            val start = (a ushr shift) and 255
            return (start + (((b ushr shift) and 255) - start) * t).roundToInt()
        }
        return (channel(16) shl 16) or (channel(8) shl 8) or channel(0)
    }
}
