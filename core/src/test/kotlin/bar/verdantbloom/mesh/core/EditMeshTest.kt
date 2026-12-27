package bar.verdantbloom.mesh.core

import kotlin.random.Random
import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class EditMeshTest {
    private fun checked(m: EditMesh) = m.also { assertEquals(emptyList(), it.validate()) }

    private fun MeshData.extruded(vararg faces: Int, by: Vec3 = Vec3.ZERO): MeshData {
        val work = checked(EditMesh.of(this))
        val tops = work.extrude(faces.toList()).toSet()
        checked(work)
        val out = work.toMesh(this)
        checked(EditMesh.of(out))
        val selected = work.faces().withIndex().filter { it.value in tops }.map { it.index }.toSet()
        val moving = Selection(SelectMode.FACE, selected).vertices(out)
        return out.withPositions(DoubleArray(out.positions.size) { out.positions[it] + if (moving[it / 3]) by[it % 3] else 0.0 })
    }

    private fun assertCounts(vertices: Int, edges: Int, faces: Int, m: MeshData) =
        assertEquals(listOf(vertices, edges, faces), listOf(m.vertexCount, m.topology.edgeCount, m.faceCount))

    @Test fun cube() {
        val m = MeshData.cube(20.0)
        val measured = m.measure()
        assertCounts(8, 12, 6, m)
        assertTrue(measured.closed)
        assertEquals(8000.0, measured.volume, 8000 * 1e-5)
        assertEquals(2400.0, measured.area, 1e-9)
        val back = checked(EditMesh.of(m)).toMesh(m)
        assertContentEquals(m.positions, back.positions)
        assertContentEquals(m.corners, back.corners)
    }

    @Test fun extrudeOneFace() {
        val m = MeshData.cube(20.0).extruded(1, by = Vec3(0.0, 0.0, 5.0))
        assertCounts(12, 20, 10, m)
        assertTrue(m.topology.closed)
        assertEquals(8000.0 + 400 * 5, m.measure().volume, 1e-6)
    }

    @Test fun extrudeTwoNeighboursAsOneRegion() {
        // Top and front share an edge, so no wall appears between them.
        val m = MeshData.cube(2.0).extruded(1, 2, by = Vec3(0.0, -1.0, 1.0))
        assertCounts(8 + 6, 12 + 7 + 6 - 1, 6 + 6, m)
        assertTrue(m.topology.closed)
    }

    @Test fun extrudeEveryFaceKeepsTheCube() = assertCounts(8, 12, 6, MeshData.cube(2.0).extruded(0, 1, 2, 3, 4, 5))

    @Test fun extrudeLoneQuadGivesAClosedBox() {
        val quad = MeshData(doubleArrayOf(0.0, 0.0, 0.0, 2.0, 0.0, 0.0, 2.0, 3.0, 0.0, 0.0, 3.0, 0.0), intArrayOf(4), intArrayOf(0, 1, 2, 3))
        val m = quad.extruded(0, by = Vec3(0.0, 0.0, 4.0))
        assertCounts(8, 12, 6, m)
        assertTrue(m.topology.closed)
        assertEquals(24.0, m.measure().volume, 1e-12)
    }

    @Test fun extrudeKeepsAttributes() {
        val cube = MeshData.cube(2.0)
        val m = MeshData(
            cube.positions, cube.faceSizes, cube.corners,
            faceMaterial = IntArray(6) { it }, faceSmooth = intArrayOf(0, 1, 0, 0, 0, 0),
            edgeAttrs = EdgeAttrs(intArrayOf(0, 1, 4, 5), doubleArrayOf(0.25, 0.5), null, null),
            uv0 = DoubleArray(48) { it.toDouble() },
        ).extruded(1)
        assertContentEquals(intArrayOf(0, 2, 3, 4, 5, 1, 1, 1, 1, 1), m.faceMaterial)
        assertEquals(5, m.faceSmooth!!.sum())
        // The old top edge, the new one above it, and the one at the bottom.
        assertContentEquals(intArrayOf(0, 1, 4, 5, 8, 9), m.edgeAttrs!!.edges)
        assertContentEquals(doubleArrayOf(0.25, 0.5, 0.5), m.edgeAttrs.crease)
        assertEquals(2 * m.corners.size, m.uv0!!.size)
        assertEquals((8..15).map { it.toDouble() }, m.uv0.slice(40..47))
    }

    @Test fun nonManifoldAndLooseParts() {
        val fan = MeshData(
            doubleArrayOf(0.0, 0.0, 0.0, 0.0, 0.0, 1.0, 1.0, 0.0, 0.0, 0.0, 1.0, 0.0, -1.0, 0.0, 0.0, 5.0, 5.0, 5.0),
            intArrayOf(3, 3, 3), intArrayOf(0, 1, 2, 0, 1, 3, 0, 1, 4), looseEdges = intArrayOf(4, 5),
        )
        val back = checked(EditMesh.of(fan)).toMesh(fan)
        assertCounts(6, 8, 3, back)
        assertContentEquals(intArrayOf(4, 5), back.looseEdges)
        fan.extruded(0, by = Vec3(0.0, -1.0, 0.0))
    }

    @Test fun randomEditsKeepEveryLinkAndStayClosed() {
        for (seed in 1..40) {
            val random = Random(seed)
            var m = MeshData.cube(10.0)
            var single = true
            repeat(25) {
                val n = if (random.nextInt(3) == 0) random.nextInt(2, 5) else 1
                if (n > 1) single = false
                val faces = IntArray(n) { random.nextInt(m.faceCount) }.distinct().toIntArray()
                m = m.extruded(*faces, by = Vec3(random.nextDouble(-1.0, 1.0), random.nextDouble(-1.0, 1.0), random.nextDouble(-1.0, 1.0)))
                assertTrue(m.topology.closed, "seed $seed, step $it")
                if (single) assertEquals(2, m.vertexCount - m.topology.edgeCount + m.faceCount, "seed $seed, step $it")
            }
        }
    }
}
