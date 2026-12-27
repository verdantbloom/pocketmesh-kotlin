package bar.verdantbloom.mesh.core

import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.sin
import kotlin.math.sqrt

data class Vec3(val x: Double, val y: Double, val z: Double) {
    operator fun get(k: Int) = when (k) {
        0 -> x
        1 -> y
        else -> z
    }

    operator fun plus(o: Vec3) = Vec3(x + o.x, y + o.y, z + o.z)
    operator fun minus(o: Vec3) = Vec3(x - o.x, y - o.y, z - o.z)
    operator fun times(s: Double) = Vec3(x * s, y * s, z * s)
    infix fun dot(o: Vec3) = x * o.x + y * o.y + z * o.z
    infix fun cross(o: Vec3) = Vec3(y * o.z - z * o.y, z * o.x - x * o.z, x * o.y - y * o.x)
    val length get() = sqrt(this dot this)

    /** Null when there is no direction. */
    fun normalized(): Vec3? = length.let { if (it > 0 && it.isFinite()) this * (1 / it) else null }

    companion object {
        val ZERO = Vec3(0.0, 0.0, 0.0)
        val X = Vec3(1.0, 0.0, 0.0)
        val Y = Vec3(0.0, 1.0, 0.0)
        val Z = Vec3(0.0, 0.0, 1.0)
    }
}

/** Point number [i] of a flat x, y, z list. */
fun DoubleArray.point(i: Int) = Vec3(this[3 * i], this[3 * i + 1], this[3 * i + 2])

data class Bounds(val min: Vec3, val max: Vec3) {
    val center get() = (min + max) * 0.5
    val diagonal get() = (max - min).length
    operator fun plus(o: Bounds) = Bounds(
        Vec3(minOf(min.x, o.min.x), minOf(min.y, o.min.y), minOf(min.z, o.min.z)),
        Vec3(maxOf(max.x, o.max.x), maxOf(max.y, o.max.y), maxOf(max.z, o.max.z)),
    )
}

/** Null when there are no points. */
fun boundsOf(positions: DoubleArray): Bounds? {
    if (positions.isEmpty()) return null
    val lo = DoubleArray(3) { Double.POSITIVE_INFINITY }
    val hi = DoubleArray(3) { Double.NEGATIVE_INFINITY }
    for (i in positions.indices) {
        val k = i % 3
        if (positions[i] < lo[k]) lo[k] = positions[i]
        if (positions[i] > hi[k]) hi[k] = positions[i]
    }
    return Bounds(lo.point(0), hi.point(0))
}

/** Sine and cosine in degrees, exact at quarter turns. */
fun sinDeg(degrees: Double): Double = when (val d = degrees.mod(360.0)) {
    0.0, 180.0, 360.0 -> 0.0
    90.0 -> 1.0
    270.0 -> -1.0
    else -> sin(d * PI / 180)
}

fun cosDeg(degrees: Double): Double = when (val d = degrees.mod(360.0)) {
    90.0, 270.0 -> 0.0
    0.0, 360.0 -> 1.0
    180.0 -> -1.0
    else -> cos(d * PI / 180)
}

/** An affine transform: the images of the three axes, and the translation. */
data class Transform(val x: Vec3, val y: Vec3, val z: Vec3, val move: Vec3) {
    fun direction(d: Vec3) = x * d.x + y * d.y + z * d.z
    fun point(p: Vec3) = direction(p) + move
    val determinant get() = x dot (y cross z)

    /** Applies [o] first, then this. */
    operator fun times(o: Transform) = Transform(direction(o.x), direction(o.y), direction(o.z), point(o.move))

    /** The direction whose image is [d], or null when this transform flattens space. */
    fun directionBack(d: Vec3): Vec3? {
        val det = determinant
        if (det == 0.0 || !det.isFinite()) return null
        return Vec3(d dot (y cross z), d dot (z cross x), d dot (x cross y)) * (1 / det)
    }

    fun points(positions: DoubleArray): DoubleArray {
        val out = DoubleArray(positions.size)
        for (i in out.indices step 3) {
            val a = positions[i]
            val b = positions[i + 1]
            val c = positions[i + 2]
            out[i] = x.x * a + y.x * b + z.x * c + move.x
            out[i + 1] = x.y * a + y.y * b + z.y * c + move.y
            out[i + 2] = x.z * a + y.z * b + z.z * c + move.z
        }
        return out
    }

    companion object {
        val IDENTITY = Transform(Vec3.X, Vec3.Y, Vec3.Z, Vec3.ZERO)

        /** T * Rz * Ry * Rx * S, angles in degrees. */
        fun of(translate: Vec3, rotate: Vec3, scale: Vec3): Transform {
            val cx = cosDeg(rotate.x)
            val sx = sinDeg(rotate.x)
            val cy = cosDeg(rotate.y)
            val sy = sinDeg(rotate.y)
            val cz = cosDeg(rotate.z)
            val sz = sinDeg(rotate.z)
            return Transform(
                Vec3(cz * cy, sz * cy, -sy) * scale.x,
                Vec3(cz * sy * sx - sz * cx, sz * sy * sx + cz * cx, cy * sx) * scale.y,
                Vec3(cz * sy * cx + sz * sx, sz * sy * cx - cz * sx, cy * cx) * scale.z,
                translate,
            )
        }
    }
}

internal fun largestAxis(v: Vec3) = (0..2).maxBy { abs(v[it]) }
