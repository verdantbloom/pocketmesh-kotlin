package bar.verdantbloom.mesh.core

import kotlin.math.abs
import kotlin.math.hypot

/** Finds what is under a finger. Positions and [radius] are in pixels. */
class Picker(private val display: Display, private val camera: OrbitCamera, private val width: Int, private val height: Int) {
    class Hit(val objectId: String, val face: Int, val depth: Double)

    private val pixels = display.items.map { item ->
        val p = item.world.positions
        DoubleArray(p.size).also { out ->
            for (v in 0 until p.size / 3) camera.project(p.point(v), width, height).let { for (k in 0..2) out[3 * v + k] = it[k] }
        }
    }

    /** Nearest face under the point, seen from either side. */
    fun face(x: Double, y: Double): Hit? = nearest(x, y, trianglesNear(x, y, 0.0))

    /** The vertex, edge or face of the edited object at the point; nothing behind another face counts. */
    fun element(x: Double, y: Double, mode: SelectMode, radius: Double): Int? {
        val index = display.items.indexOfFirst { it.objectId == display.state.objectId }
        if (index < 0) return null
        val mesh = display.items[index].world
        val p = pixels[index]
        // A visible vertex or edge, with its distance from the finger and the nearest point on it.
        class Candidate(val id: Int, val gap: Double, val at: Vec3)

        val near = ArrayList<Candidate>()
        when (mode) {
            SelectMode.FACE -> return face(x, y)?.takeIf { it.objectId == display.state.objectId }?.face
            SelectMode.VERTEX -> for (v in 0 until mesh.vertexCount) {
                val gap = hypot(p[3 * v] - x, p[3 * v + 1] - y)
                if (gap <= radius) near += Candidate(v, gap, p.point(v))
            }
            SelectMode.EDGE -> for (e in 0 until mesh.topology.edgeCount) {
                val a = p.point(mesh.topology.edges[2 * e])
                val d = p.point(mesh.topology.edges[2 * e + 1]) - a
                val length = d.x * d.x + d.y * d.y
                val s = if (length > 0) (((x - a.x) * d.x + (y - a.y) * d.y) / length).coerceIn(0.0, 1.0) else 0.0
                val at = a + d * s
                val gap = hypot(at.x - x, at.y - y)
                if (gap <= radius) near += Candidate(e, gap, at)
            }
        }
        val triangles = trianglesNear(x, y, radius)
        // The faces that meet at the point have the same depth as the point; allow for rounding.
        val slack = camera.mmPerPixel(height) / 2
        // Where the ends of several edges are equally near, the one that comes closest to the viewer is meant.
        return near.sortedWith(compareBy<Candidate> { it.gap }.thenByDescending { it.at.z })
            .firstOrNull { c -> (nearest(c.at.x, c.at.y, triangles)?.depth ?: c.at.z) <= c.at.z + slack }?.id
    }

    /** Item and triangle numbers, in pairs, of the triangles that come within [radius] of the point. */
    private fun trianglesNear(x: Double, y: Double, radius: Double): IntArray {
        val out = Ints()
        display.items.forEachIndexed { i, item ->
            val p = pixels[i]
            for (t in 0 until item.triangles.count) {
                val a = 3 * item.world.corners[item.triangles.corners[3 * t]]
                val b = 3 * item.world.corners[item.triangles.corners[3 * t + 1]]
                val c = 3 * item.world.corners[item.triangles.corners[3 * t + 2]]
                if (minOf(p[a], p[b], p[c]) > x + radius || maxOf(p[a], p[b], p[c]) < x - radius) continue
                if (minOf(p[a + 1], p[b + 1], p[c + 1]) > y + radius || maxOf(p[a + 1], p[b + 1], p[c + 1]) < y - radius) continue
                out.add(i)
                out.add(t)
            }
        }
        return out.toArray()
    }

    private fun nearest(x: Double, y: Double, among: IntArray): Hit? {
        var best: Hit? = null
        for (n in among.indices step 2) {
            val item = display.items[among[n]]
            val p = pixels[among[n]]
            val t = among[n + 1]
            val a = 3 * item.world.corners[item.triangles.corners[3 * t]]
            val b = 3 * item.world.corners[item.triangles.corners[3 * t + 1]]
            val c = 3 * item.world.corners[item.triangles.corners[3 * t + 2]]
            val bx = p[b] - p[a]
            val by = p[b + 1] - p[a + 1]
            val cx = p[c] - p[a]
            val cy = p[c + 1] - p[a + 1]
            val area = bx * cy - by * cx
            // Seen from the side there is nothing to hit.
            if (abs(area) < 1e-9) continue
            val u = ((x - p[a]) * cy - (y - p[a + 1]) * cx) / area
            val v = (bx * (y - p[a + 1]) - by * (x - p[a])) / area
            // A little slack, so that a point on the seam of two triangles hits at least one.
            if (u < -1e-9 || v < -1e-9 || u + v > 1 + 1e-9) continue
            val depth = p[a + 2] + u * (p[b + 2] - p[a + 2]) + v * (p[c + 2] - p[a + 2])
            if (best == null || depth > best.depth) best = Hit(item.objectId, item.triangles.face[t], depth)
        }
        return best
    }
}
