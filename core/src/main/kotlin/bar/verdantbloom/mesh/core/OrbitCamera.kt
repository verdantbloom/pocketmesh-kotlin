package bar.verdantbloom.mesh.core

import kotlin.math.max
import kotlin.math.min

/**
 * An orthographic turntable camera with Z up. Immutable, so the UI thread can hand it to the render
 * thread. Drags are in pixels with y pointing down, as touch events report them.
 */
data class OrbitCamera(
    val target: Vec3 = Vec3.ZERO,
    val yaw: Double = -60.0,
    val pitch: Double = 30.0,
    /** Half of the visible height in millimetres. */
    val halfHeight: Double = 50.0,
) {
    /** From the target towards the viewer. */
    val toViewer: Vec3 get() = Vec3(cosDeg(pitch) * cosDeg(yaw), cosDeg(pitch) * sinDeg(yaw), sinDeg(pitch))
    val right: Vec3 get() = Vec3(-sinDeg(yaw), cosDeg(yaw), 0.0)
    val up: Vec3 get() = Vec3(-sinDeg(pitch) * cosDeg(yaw), -sinDeg(pitch) * sinDeg(yaw), cosDeg(pitch))

    fun mmPerPixel(viewHeight: Int) = 2 * halfHeight / viewHeight

    fun orbit(dx: Double, dy: Double, viewHeight: Int): OrbitCamera {
        val degreesPerPixel = 240.0 / viewHeight
        return copy(
            yaw = (yaw - dx * degreesPerPixel).mod(360.0),
            pitch = (pitch + dy * degreesPerPixel).coerceIn(-90.0, 90.0),
        )
    }

    fun pan(dx: Double, dy: Double, viewHeight: Int) = copy(target = target - moveInView(dx, dy, viewHeight))

    /** Zooms by [factor] and keeps the point under the pixel ([x], [y]) where it is. */
    fun zoom(factor: Double, x: Double, y: Double, viewWidth: Int, viewHeight: Int): OrbitCamera {
        val next = (halfHeight / factor).coerceIn(1e-3, 1e7)
        val change = 2 * (halfHeight - next) / viewHeight
        val shift = right * ((x - viewWidth / 2.0) * change) + up * ((viewHeight / 2.0 - y) * change)
        return copy(target = target + shift, halfHeight = next)
    }

    /** Shows all of [bounds] from the current direction. A single point is centred without zooming. */
    fun fit(bounds: Bounds, viewWidth: Int, viewHeight: Int): OrbitCamera {
        if (bounds.diagonal == 0.0) return copy(target = bounds.center)
        val shorter = min(1.0, viewWidth.toDouble() / max(1, viewHeight))
        return copy(target = bounds.center, halfHeight = (bounds.diagonal / 2 * 1.25 / shorter).coerceIn(1e-3, 1e7))
    }

    /** Pixel position of a point; z is its distance from the target towards the viewer, in millimetres. */
    fun project(p: Vec3, viewWidth: Int, viewHeight: Int): Vec3 {
        val d = p - target
        val scale = 1 / mmPerPixel(viewHeight)
        return Vec3(viewWidth / 2.0 + (d dot right) * scale, viewHeight / 2.0 - (d dot up) * scale, d dot toViewer)
    }

    /** How far things move in the plane of the screen when the finger moves by ([dx], [dy]). */
    fun moveInView(dx: Double, dy: Double, viewHeight: Int): Vec3 = (right * dx - up * dy) * mmPerPixel(viewHeight)

    /**
     * Movement along the unit vector [axis] whose picture follows the finger. An axis that points at the viewer
     * has almost no picture; then dragging up moves towards the viewer.
     */
    fun moveOnAxis(axis: Vec3, dx: Double, dy: Double, viewHeight: Int): Vec3 {
        val x = axis dot right
        val y = axis dot up
        val seen = x * x + y * y
        val mm = mmPerPixel(viewHeight)
        if (seen < 0.15 * 0.15) return axis * (if (axis dot toViewer > 0) -dy * mm else dy * mm)
        return axis * ((x * dx - y * dy) * mm / seen)
    }

    /**
     * Column-major clip matrix for points given relative to [origin]. [depth] is how far in front of
     * and behind the target things are still drawn.
     */
    fun clipMatrix(origin: Vec3, depth: Double, viewWidth: Int, viewHeight: Int): FloatArray {
        val o = origin - target
        val rows = listOf(right * (viewHeight / (halfHeight * viewWidth)), up * (1 / halfHeight), toViewer * (-1 / depth))
        val m = FloatArray(16)
        rows.forEachIndexed { row, axis ->
            for (k in 0..2) m[4 * k + row] = axis[k].toFloat()
            m[12 + row] = (axis dot o).toFloat()
        }
        m[15] = 1f
        return m
    }
}
