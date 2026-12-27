package bar.verdantbloom.mesh.core

import kotlin.math.abs
import kotlin.math.max
import kotlin.math.sqrt

/** Newell normal of a face. Its length is twice the area. Relative to the first corner, for accuracy. */
fun newell(positions: DoubleArray, corners: IntArray, start: Int, n: Int): Vec3 {
    val o = 3 * corners[start]
    var nx = 0.0
    var ny = 0.0
    var nz = 0.0
    var q = 3 * corners[start + n - 1]
    for (i in 0 until n) {
        val p = 3 * corners[start + i]
        val ax = positions[q] - positions[o]
        val ay = positions[q + 1] - positions[o + 1]
        val az = positions[q + 2] - positions[o + 2]
        val bx = positions[p] - positions[o]
        val by = positions[p + 1] - positions[o + 1]
        val bz = positions[p + 2] - positions[o + 2]
        nx += ay * bz - az * by
        ny += az * bx - ax * bz
        nz += ax * by - ay * bx
        q = p
    }
    return Vec3(nx, ny, nz)
}

fun MeshData.faceNormal(f: Int) = newell(positions, corners, topology.starts[f], faceSizes[f])

/** Representative corner of the group that shares one normal. Corners of flat faces stand alone. */
internal fun MeshData.normalGroups(): IntArray {
    val smooth = faceSmooth
    if (smooth == null || 1 !in smooth) return IntArray(corners.size) { it }
    val t = topology
    val sharp = BooleanArray(t.edgeCount)
    edgeAttrs?.let { a ->
        a.sharp?.forEachIndexed { i, s ->
            val e = t.edgeBetween(a.edges[2 * i], a.edges[2 * i + 1])
            if (s != 0 && e >= 0) sharp[e] = true
        }
    }
    return t.cornerFans(corners) { e ->
        !sharp[e] && smooth[t.cornerFace[t.first[e]]] == 1 && smooth[t.cornerFace[t.second[e]]] == 1
    }
}

/**
 * Unit normal per corner: the face's Newell normal for flat faces, the area-weighted average for smooth ones,
 * split at sharp edges and at flat faces. Where there is no area it is (0, 0, 1), so every normal has length 1.
 */
internal fun MeshData.cornerNormals(groups: IntArray): DoubleArray {
    val sums = DoubleArray(3 * corners.size)
    for (f in faceSizes.indices) {
        val n = faceNormal(f)
        for (c in topology.starts[f] until topology.starts[f + 1]) {
            val g = 3 * groups[c]
            sums[g] += n.x
            sums[g + 1] += n.y
            sums[g + 2] += n.z
        }
    }
    val out = DoubleArray(sums.size)
    for (c in corners.indices) {
        val g = 3 * groups[c]
        val l = sqrt(sums[g] * sums[g] + sums[g + 1] * sums[g + 1] + sums[g + 2] * sums[g + 2])
        if (l > 0 && l.isFinite()) for (k in 0..2) out[3 * c + k] = sums[g + k] / l else out[3 * c + 2] = 1.0
    }
    return out
}

/** [corners] holds three indices into the mesh's corner list per triangle, [face] the face each came from. */
class Triangles(val corners: IntArray, val face: IntArray) {
    val count get() = face.size
}

/** Splits every face into n - 2 triangles that use all of its corners. */
fun MeshData.triangulate(): Triangles {
    val count = corners.size - 2 * faceSizes.size
    val out = IntArray(3 * count)
    val face = IntArray(count)
    var t = 0
    fun add(f: Int, a: Int, b: Int, c: Int) {
        out[3 * t] = a
        out[3 * t + 1] = b
        out[3 * t + 2] = c
        face[t++] = f
    }
    var s = 0
    for ((f, n) in faceSizes.withIndex()) {
        when (n) {
            3 -> add(f, s, s + 1, s + 2)
            // The shorter diagonal, first to third corner on a tie.
            4 -> if (squaredDistance(s, s + 2) <= squaredDistance(s + 1, s + 3)) {
                add(f, s, s + 1, s + 2)
                add(f, s, s + 2, s + 3)
            } else {
                add(f, s, s + 1, s + 3)
                add(f, s + 1, s + 2, s + 3)
            }
            else -> clipEars(s, n) { a, b, c -> add(f, a, b, c) }
        }
        s += n
    }
    return Triangles(out, face)
}

private fun MeshData.squaredDistance(i: Int, j: Int): Double {
    var sum = 0.0
    for (k in 0..2) (positions[3 * corners[i] + k] - positions[3 * corners[j] + k]).let { sum += it * it }
    return sum
}

/**
 * Ear clipping on the Newell plane. An ear is a corner that turns left and whose triangle holds no other
 * remaining corner, not even on its border. That last part keeps corners in the middle of a straight side, so
 * the result stays joined to the neighbouring faces. Bent or self-crossing faces may run out of ears; then the
 * corner that turns left the most is taken.
 */
private fun MeshData.clipEars(start: Int, n: Int, add: (Int, Int, Int) -> Unit) {
    val normal = newell(positions, corners, start, n)
    // Drop the axis along which the face is thinnest. Affine, so it changes neither turns nor containment.
    val drop = largestAxis(normal)
    val sign = if (normal[drop] < 0) -1 else 1
    val origin = positions.point(corners[start])
    val x = DoubleArray(n)
    val y = DoubleArray(n)
    var size = 0.0
    for (i in 0 until n) {
        val p = positions.point(corners[start + i]) - origin
        x[i] = p[(drop + 1) % 3]
        y[i] = sign * p[(drop + 2) % 3]
        size = max(size, max(abs(x[i]), abs(y[i])))
    }
    val tiny = 1e-12 * size * size
    fun turn(a: Int, b: Int, c: Int) = (x[b] - x[a]) * (y[c] - y[a]) - (y[b] - y[a]) * (x[c] - x[a])
    val next = IntArray(n) { (it + 1) % n }
    val previous = IntArray(n) { (it + n - 1) % n }
    fun same(p: Int, q: Int) = x[p] == x[q] && y[p] == y[q]
    fun isEar(b: Int): Boolean {
        val a = previous[b]
        val c = next[b]
        if (turn(a, b, c) <= tiny) return false
        var p = next[c]
        while (p != a) {
            val onCorner = same(p, a) || same(p, b) || same(p, c)
            if (!onCorner && turn(a, b, p) >= -tiny && turn(b, c, p) >= -tiny && turn(c, a, p) >= -tiny) return false
            p = next[p]
        }
        return true
    }
    var at = 0
    for (left in n downTo 4) {
        var ear = -1
        var widest = at
        var b = at
        for (i in 0 until left) {
            if (isEar(b)) {
                ear = b
                break
            }
            if (turn(previous[b], b, next[b]) > turn(previous[widest], widest, next[widest])) widest = b
            b = next[b]
        }
        if (ear < 0) ear = widest
        val a = previous[ear]
        val c = next[ear]
        add(start + a, start + ear, start + c)
        next[a] = c
        previous[c] = a
        // Going on after the next corner gives better shapes than a fan around one corner.
        at = next[c]
    }
    add(start + previous[at], start + at, start + next[at])
}

class Measures(
    val vertices: Int,
    val edges: Int,
    val faces: Int,
    val closed: Boolean,
    /** Only meaningful when [closed]. */
    val volume: Double,
    val area: Double,
    val bounds: Bounds?,
)

fun MeshData.measure(): Measures {
    val bounds = boundsOf(positions)
    val triangles = triangulate()
    // Measured from a point near the mesh, so that a mesh far from the origin loses no accuracy.
    val origin = bounds?.center ?: Vec3.ZERO
    var volume = 0.0
    var area = 0.0
    for (t in 0 until triangles.count) {
        val a = positions.point(corners[triangles.corners[3 * t]]) - origin
        val b = positions.point(corners[triangles.corners[3 * t + 1]]) - origin
        val c = positions.point(corners[triangles.corners[3 * t + 2]]) - origin
        area += ((b - a) cross (c - a)).length / 2
        volume += (a dot (b cross c)) / 6
    }
    return Measures(vertexCount, topology.edgeCount, faceCount, topology.closed, volume, area, bounds)
}
