package bar.verdantbloom.mesh.core

import kotlin.math.abs
import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertSame
import kotlin.test.assertTrue
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonObject

class ModifierTest {
    private val cube = MeshData.cube(2.0)
    private fun modifier(type: String, params: String = "{}", enabled: Boolean = true) =
        Modifier("m", type, enabled, Json.parseToJsonElement(params).jsonObject)

    private fun apply(mesh: MeshData, type: String, params: String = "{}"): MeshData {
        val before = mesh.positions.copyOf()
        val e = evaluate(mesh, listOf(modifier(type, params)))
        assertEquals(emptyList(), e.issues)
        assertContentEquals(before, mesh.positions, "the stored mesh must not change")
        return e.mesh
    }

    private fun quad(vararg p: Double) = MeshData(p, intArrayOf(4), intArrayOf(0, 1, 2, 3))

    @Test fun mirrorWithoutMergeStaysOutward() {
        val moved = cube.withPositions(DoubleArray(24) { cube.positions[it] + if (it % 3 == 0) 3.0 else 0.0 })
        val m = apply(moved, "mirror", """{"axes":[true,true,true]}""")
        assertEquals(64, m.vertexCount)
        assertTrue(m.topology.closed)
        // Three reflections, each turning the copies outward again.
        assertEquals(64.0, m.measure().volume, 1e-9)
    }

    @Test fun mirrorDropsFacesOnThePlaneAndSnaps() {
        val half = cube.withPositions(DoubleArray(24) { cube.positions[it] + if (it % 3 == 0) 1.0005 else 0.0 })
        val m = apply(half, "mirror", """{"axes":[true,false,false],"merge":true,"mergeDistance":0.001}""")
        assertEquals(12, m.vertexCount)
        assertEquals(11, m.faceCount)
        assertEquals(4, (0 until 12).count { m.positions[3 * it] == 0.0 })
    }

    @Test fun mirrorCarriesAttributes() {
        val q = MeshData(
            doubleArrayOf(0.0, 0.0, 0.0, 1.0, 0.0, 0.0, 1.0, 1.0, 0.0, 0.0, 1.0, 0.0), intArrayOf(4), intArrayOf(0, 1, 2, 3),
            faceMaterial = intArrayOf(2), looseEdges = intArrayOf(1, 3),
            edgeAttrs = EdgeAttrs(intArrayOf(0, 3, 1, 2), null, intArrayOf(1, 1), null),
            uv0 = doubleArrayOf(0.0, 0.0, 1.0, 0.0, 1.0, 1.0, 0.0, 1.0),
        )
        val m = apply(q, "mirror", """{"axes":[true,false,false],"merge":true,"mergeDistance":0}""")
        assertContentEquals(intArrayOf(0, 1, 2, 3, 0, 3, 5, 4), m.corners)
        assertContentEquals(intArrayOf(2, 2), m.faceMaterial)
        assertContentEquals(intArrayOf(1, 3, 4, 3), m.looseEdges)
        assertContentEquals(intArrayOf(0, 3, 1, 2, 4, 5), m.edgeAttrs!!.edges)
        assertContentEquals(doubleArrayOf(0.0, 0.0, 0.0, 1.0, 1.0, 1.0, 1.0, 0.0), m.uv0!!.copyOfRange(8, 16))
    }

    @Test fun quadsSplitOnTheShorterDiagonal() {
        assertContentEquals(intArrayOf(0, 1, 2, 0, 2, 3), quad(0.0, 0.0, 0.0, 1.0, 0.0, 0.0, 1.0, 1.0, 0.0, 0.0, 1.0, 0.0).triangulate().corners)
        assertContentEquals(intArrayOf(0, 1, 3, 1, 2, 3), quad(0.0, 0.0, 0.0, 1.0, 0.0, 0.0, 3.0, 3.0, 0.0, 0.0, 1.0, 0.0).triangulate().corners)
    }

    @Test fun concaveFacesAreClippedInside() {
        // An L with an extra corner in the middle of a straight side, standing upright.
        val outline = listOf(0 to 0, 2 to 0, 4 to 0, 4 to 1, 1 to 1, 1 to 3, 0 to 3)
        for (points in listOf(outline, outline.reversed())) {
            val m = MeshData(
                points.flatMap { (x, z) -> listOf(x.toDouble(), 5.0, z.toDouble()) }.toDoubleArray(),
                intArrayOf(7), IntArray(7) { it },
            )
            val t = apply(m, "triangulate")
            assertEquals(5, t.faceCount)
            assertEquals(6.0, t.measure().area, 1e-12)
            val side = m.faceNormal(0)
            for (f in 0 until 5) assertTrue(t.faceNormal(f) dot side > 0, "no triangle is flipped or flat")
        }
    }

    @Test fun subdivisionCounts() {
        for (level in 0..4) {
            val m = apply(cube, "subdivide", """{"levels":$level,"scheme":"catmull-clark"}""")
            assertEquals(6 * (1 shl (2 * level)), m.faceCount)
            assertTrue(m.topology.closed)
        }
    }

    @Test fun catmullClarkCubePoints() {
        val m = subdivideOnce(cube, smooth = true)
        // Old corner: (F + 2R + 0 P) / 3 with F = 1/3 and R = 2/3 of the corner. Edge point: (2 + 1) / 4 of its midpoint.
        assertEquals(5.0 / 9, abs(m.positions[0]), 1e-12)
        val edge = m.positions.point(8)
        assertEquals(listOf(0.0, 0.75, 0.75), listOf(abs(edge.x), abs(edge.y), abs(edge.z)).sorted())
    }

    @Test fun boundariesFollowTheCurveRule() {
        val m = subdivideOnce(quad(0.0, 0.0, 0.0, 8.0, 0.0, 0.0, 8.0, 8.0, 0.0, 0.0, 8.0, 0.0), smooth = true)
        assertEquals(Vec3(1.0, 1.0, 0.0), m.positions.point(0))
        assertEquals(4, (4..7).count { m.positions.point(it).let { p -> p.x == 4.0 || p.y == 4.0 } })
    }

    @Test fun nonManifoldVerticesStay() {
        val fan = MeshData(
            doubleArrayOf(0.0, 0.0, 0.0, 0.0, 0.0, 1.0, 1.0, 0.0, 0.0, 0.0, 1.0, 0.0, -1.0, 0.0, 0.0),
            intArrayOf(3, 3, 3), intArrayOf(0, 1, 2, 0, 1, 3, 0, 1, 4),
        )
        val m = subdivideOnce(fan, smooth = true)
        assertEquals(Vec3.ZERO, m.positions.point(0))
        assertEquals(Vec3.Z, m.positions.point(1))
    }

    @Test fun modifiersRunInOrderAndSkipsAreReported() {
        val e = evaluate(
            cube,
            listOf(
                modifier("array", """{"count":2,"offset":[5,0,0]}"""),
                modifier("triangulate", enabled = false),
                modifier("solidify", """{"thickness":1,"offset":0}"""),
                modifier("from-the-future"),
                modifier("array", """{"count":0,"offset":[5,0,0]}"""),
                modifier("subdivide", """{"levels":7,"scheme":"simple"}"""),
                modifier("mirror", """{"axes":[true]}"""),
                modifier("array", """{"count":100000000,"offset":[5,0,0]}"""),
            ),
        )
        assertEquals(12, e.mesh.faceCount)
        assertEquals(6, e.issues.size)
        assertEquals("Modifier \"m\" (from-the-future) was skipped: this app does not know that type.", e.issues[1])
        assertSame(cube, evaluate(cube, emptyList()).mesh)
    }

    @Test fun smoothNormalsSplitAtSharpEdges() {
        fun with(attrs: EdgeAttrs?) = MeshData(cube.positions, cube.faceSizes, cube.corners, faceSmooth = IntArray(6) { 1 }, edgeAttrs = attrs)
        val smooth = with(null).let { it.cornerNormals(it.normalGroups()) }
        assertTrue((smooth.point(0) - Vec3(-1.0, -1.0, -1.0).normalized()!!).length < 1e-12)
        // All four edges of the bottom are sharp, so it gets its own flat normal.
        val sharp = with(EdgeAttrs(intArrayOf(0, 1, 0, 3, 1, 2, 2, 3), null, IntArray(4) { 1 }, null)).let { it.cornerNormals(it.normalGroups()) }
        assertTrue((sharp.point(0) - Vec3(0.0, 0.0, -1.0)).length < 1e-12)
    }
}
