package bar.verdantbloom.mesh.core

import kotlin.math.abs
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject

/** Largest result a modifier may produce, counted in corners or vertices. Protects the phone's memory. */
const val MAX_RESULT = 500_000

/** [issues] has one line for each enabled modifier that was skipped, with the reason. */
class Evaluation(val mesh: MeshData, val issues: List<String>)

private class Skip(message: String) : Exception(message)

private fun need(ok: Boolean, message: () -> String) {
    if (!ok) throw Skip(message())
}

/** Applies the enabled modifiers in order. One that is unknown or cannot run is skipped and reported. */
fun evaluate(mesh: MeshData, modifiers: List<Modifier>): Evaluation {
    var out = mesh
    val issues = ArrayList<String>()
    for (m in modifiers.filter { it.enabled }) {
        try {
            out = when (m.type) {
                "mirror" -> mirror(out, m.params)
                "array" -> array(out, m.params)
                "triangulate" -> triangulated(out)
                "subdivide" -> subdivide(out, m.params)
                "solidify", "boolean" -> throw Skip("this app cannot compute it yet")
                else -> throw Skip("this app does not know that type")
            }
        } catch (e: Skip) {
            issues += "Modifier \"${m.id}\" (${m.type}) was skipped: ${e.message}."
        }
    }
    return Evaluation(out, issues)
}

private fun checkSize(mesh: MeshData, factor: Double) =
    need(maxOf(mesh.corners.size, mesh.vertexCount) * factor <= MAX_RESULT) { "the result would be too large for this app" }

private fun wholeNumber(e: JsonElement?): Int? = number(e)?.takeIf { it == Math.rint(it) && abs(it) <= Int.MAX_VALUE }?.toInt()

private fun mirror(mesh: MeshData, params: JsonObject): MeshData {
    val axes = (params["axes"] as? JsonArray)?.map(::boolean)
    if (axes == null || axes.size != 3 || null in axes) throw Skip("\"axes\" must be three true or false values")
    val merge = if ("merge" in params) boolean(params["merge"]) else false
    need(merge != null) { "\"merge\" must be true or false" }
    val distance = if (merge == true) number(params["mergeDistance"]) ?: -1.0 else null
    need(distance == null || (distance >= 0 && distance.isFinite())) { "\"mergeDistance\" must be 0 or more" }
    checkSize(mesh, (1 shl axes.count { it == true }).toDouble())
    return (0..2).filter { axes[it] == true }.fold(mesh) { m, axis -> mirror(m, axis, distance) }
}

/** Appends a copy reflected through the plane where coordinate [axis] is 0, with reversed winding. */
internal fun mirror(mesh: MeshData, axis: Int, mergeDistance: Double?): MeshData {
    val n = mesh.vertexCount
    val old = mesh.positions
    fun shared(v: Int) = mergeDistance != null && abs(old[3 * v + axis]) <= mergeDistance

    // The mirror image of each vertex. A shared vertex is its own image.
    var count = n
    val image = IntArray(n) { if (shared(it)) it else count++ }
    val positions = old.copyOf(3 * count)
    for (v in 0 until n) {
        if (image[v] == v) positions[3 * v + axis] = 0.0
        else for (k in 0..2) positions[3 * image[v] + k] = if (k == axis) -old[3 * v + k] else old[3 * v + k]
    }

    val t = mesh.topology
    val copied = mesh.faceSizes.indices.filter { f ->
        (t.starts[f] until t.starts[f + 1]).any { image[mesh.corners[it]] != mesh.corners[it] }
    }.toIntArray()
    // For each new corner, the corner it copies: the same first corner, then backwards.
    val from = Ints(mesh.corners.size)
    for (f in copied) for (i in 0 until mesh.faceSizes[f]) {
        from.add(t.starts[f] + (mesh.faceSizes[f] - i) % mesh.faceSizes[f])
    }
    val corners = from.toArray()
    val loose = mesh.looseEdges?.let { edges ->
        val extra = Ints()
        for (i in edges.indices step 2) if (image[edges[i]] != edges[i] || image[edges[i + 1]] != edges[i + 1]) {
            extra.add(image[edges[i]])
            extra.add(image[edges[i + 1]])
        }
        edges + extra.toArray()
    }
    return MeshData(
        positions,
        mesh.faceSizes + mesh.faceSizes.pick(copied),
        mesh.corners + IntArray(corners.size) { image[mesh.corners[corners[it]]] },
        mesh.faceMaterial?.let { it + it.pick(copied) },
        mesh.faceSmooth?.let { it + it.pick(copied) },
        loose,
        mesh.edgeAttrs?.map { a, b, emit ->
            emit(a, b)
            emit(image[a], image[b])
        },
        mesh.uv0?.let { it + it.pick(corners, 2) },
        mesh.color0?.let { it + it.pick(corners, 4) },
    )
}

/** Copy k is moved by k * offset. Nothing is merged. */
private fun array(mesh: MeshData, params: JsonObject): MeshData {
    val count = wholeNumber(params["count"]) ?: 0
    need(count >= 1) { "\"count\" must be a whole number from 1" }
    val offset = (params["offset"] as? JsonArray)?.mapNotNull(::number)?.filter { it.isFinite() }
    if (offset == null || offset.size != 3) throw Skip("\"offset\" must be three numbers")
    checkSize(mesh, count.toDouble())
    val n = mesh.vertexCount
    fun IntArray.repeated(step: Int = 0) = IntArray(size * count) { this[it % size] + it / size * step }
    fun DoubleArray.repeated() = DoubleArray(size * count) { this[it % size] }
    val p = mesh.positions
    return MeshData(
        DoubleArray(p.size * count) { p[it % p.size] + it / p.size * offset[it % 3] },
        mesh.faceSizes.repeated(),
        mesh.corners.repeated(n),
        mesh.faceMaterial?.repeated(),
        mesh.faceSmooth?.repeated(),
        mesh.looseEdges?.repeated(n),
        mesh.edgeAttrs?.map { a, b, emit -> for (k in 0 until count) emit(a + k * n, b + k * n) },
        mesh.uv0?.repeated(),
        mesh.color0?.repeated(),
    )
}

/** Replaces every face by triangles. Vertices, loose edges and the attributes of old edges stay. */
internal fun triangulated(mesh: MeshData): MeshData {
    val t = mesh.triangulate()
    return MeshData(
        mesh.positions,
        IntArray(t.count) { 3 },
        mesh.corners.pick(t.corners),
        mesh.faceMaterial?.pick(t.face),
        mesh.faceSmooth?.pick(t.face),
        mesh.looseEdges,
        mesh.edgeAttrs,
        mesh.uv0?.pick(t.corners, 2),
        mesh.color0?.pick(t.corners, 4),
    )
}

private fun subdivide(mesh: MeshData, params: JsonObject): MeshData {
    val levels = wholeNumber(params["levels"]) ?: -1
    need(levels in 0..6) { "\"levels\" must be a whole number from 0 to 6" }
    val scheme = string(params["scheme"])
    need(scheme == "catmull-clark" || scheme == "simple") { "\"scheme\" must be \"catmull-clark\" or \"simple\"" }
    checkSize(mesh, Math.scalb(1.0, 2 * levels))
    return (1..levels).fold(mesh) { m, _ -> subdivideOnce(m, scheme == "catmull-clark") }
}

/**
 * One level. Vertices come out in the order old vertices, edge points, face points. Each n-corner face becomes
 * n quads: (vertex, next edge point, face point, previous edge point).
 *
 * The smooth rules are those of Catmull and Clark, "Recursively generated B-spline surfaces on arbitrary
 * topological meshes", 1978, with cubic B-spline curve rules on boundaries. Loose edges are passed on as they
 * are and do not influence the surface.
 */
internal fun subdivideOnce(mesh: MeshData, smooth: Boolean): MeshData {
    val t = mesh.topology
    val p = mesh.positions
    val corners = mesh.corners
    val n = mesh.vertexCount
    val firstFacePoint = n + t.faceEdges
    val out = p.copyOf(3 * (firstFacePoint + mesh.faceCount))
    for (f in mesh.faceSizes.indices) for (k in 0..2) {
        var sum = 0.0
        for (c in t.starts[f] until t.starts[f + 1]) sum += p[3 * corners[c] + k]
        out[3 * (firstFacePoint + f) + k] = sum / mesh.faceSizes[f]
    }
    fun facePoint(corner: Int, k: Int) = out[3 * (firstFacePoint + t.cornerFace[corner]) + k]
    for (e in 0 until t.faceEdges) for (k in 0..2) {
        val ends = p[3 * t.edges[2 * e] + k] + p[3 * t.edges[2 * e + 1] + k]
        out[3 * (n + e) + k] =
            if (smooth && t.uses[e] == 2) (ends + facePoint(t.first[e], k) + facePoint(t.second[e], k)) / 4 else ends / 2
    }
    if (smooth) moveVertices(mesh, ::facePoint, out)

    val quads = IntArray(4 * corners.size)
    for (c in corners.indices) {
        quads[4 * c] = corners[c]
        quads[4 * c + 1] = n + t.cornerEdge[c]
        quads[4 * c + 2] = firstFacePoint + t.cornerFace[c]
        quads[4 * c + 3] = n + t.cornerEdge[t.previousCorner(c)]
    }
    return MeshData(
        out,
        IntArray(corners.size) { 4 },
        quads,
        mesh.faceMaterial?.pick(t.cornerFace),
        mesh.faceSmooth?.pick(t.cornerFace),
        mesh.looseEdges,
        mesh.edgeAttrs?.map { a, b, emit ->
            val e = t.edgeBetween(a, b)
            if (e in 0 until t.faceEdges) {
                emit(a, n + e)
                emit(n + e, b)
            } else {
                emit(a, b)
            }
        },
        mesh.uv0?.let { subdivideCorners(mesh, it, 2) },
        mesh.color0?.let { subdivideCorners(mesh, it, 4) },
    )
}

/** Moves the old vertices in [out], whose first entries are still the old positions. */
private fun moveVertices(mesh: MeshData, facePoint: (corner: Int, k: Int) -> Double, out: DoubleArray) {
    val t = mesh.topology
    val p = mesh.positions
    val n = mesh.vertexCount
    val faces = IntArray(n)
    val fans = IntArray(n)
    val boundary = IntArray(n)
    val crowded = BooleanArray(n)
    val faceSum = DoubleArray(p.size)
    val midpointSum = DoubleArray(p.size)
    val boundarySum = DoubleArray(p.size)
    val fan = t.cornerFans(mesh.corners)
    for (c in mesh.corners.indices) {
        val v = mesh.corners[c]
        faces[v]++
        if (fan[c] == c) fans[v]++
        for (k in 0..2) faceSum[3 * v + k] += facePoint(c, k)
    }
    for (e in 0 until t.faceEdges) for (side in 0..1) {
        val v = t.edges[2 * e + side]
        val other = t.edges[2 * e + 1 - side]
        if (t.uses[e] == 1) boundary[v]++
        if (t.uses[e] > 2) crowded[v] = true
        for (k in 0..2) {
            midpointSum[3 * v + k] += (p[3 * v + k] + p[3 * other + k]) / 2
            if (t.uses[e] == 1) boundarySum[3 * v + k] += p[3 * other + k]
        }
    }
    for (v in 0 until n) {
        // Anything but a single fan of faces is non-manifold and stays.
        if (crowded[v] || fans[v] != 1) continue
        val m = faces[v]
        for (i in 3 * v..3 * v + 2) {
            if (boundary[v] == 0) out[i] = (faceSum[i] / m + 2 * midpointSum[i] / m + (m - 3) * p[i]) / m
            else if (boundary[v] == 2) out[i] = boundarySum[i] / 8 + 3 * p[i] / 4
        }
    }
}

/** Corner values are interpolated linearly inside each face. */
private fun subdivideCorners(mesh: MeshData, values: DoubleArray, size: Int): DoubleArray {
    val t = mesh.topology
    val out = DoubleArray(4 * values.size)
    for (c in mesh.corners.indices) {
        val f = t.cornerFace[c]
        for (k in 0 until size) {
            val here = values[size * c + k]
            var sum = 0.0
            for (i in t.starts[f] until t.starts[f + 1]) sum += values[size * i + k]
            val at = 4 * size * c + k
            out[at] = here
            out[at + size] = (here + values[size * t.nextCorner(c) + k]) / 2
            out[at + 2 * size] = sum / mesh.faceSizes[f]
            out[at + 3 * size] = (here + values[size * t.previousCorner(c) + k]) / 2
        }
    }
    return out
}
