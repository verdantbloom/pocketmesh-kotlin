package bar.verdantbloom.mesh.core

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class CameraTest {
    private val w = 1000
    private val h = 2000
    private val camera = OrbitCamera(Vec3(1.0, 2.0, 3.0), yaw = 25.0, pitch = 40.0, halfHeight = 60.0)

    private fun assertNear(a: Vec3, b: Vec3, tolerance: Double = 1e-9) = assertTrue((a - b).length <= tolerance, "$a, expected $b")

    @Test fun clipMatrixAgreesWithProject() {
        val p = Vec3(10.0, -4.0, 7.0)
        val origin = Vec3(3.0, 3.0, 3.0)
        val m = camera.clipMatrix(origin, 500.0, w, h)
        val d = p - origin
        val clip = (0..2).map { m[it] * d.x + m[4 + it] * d.y + m[8 + it] * d.z + m[12 + it] }
        val at = camera.project(p, w, h)
        assertEquals(at.x, (clip[0] + 1) / 2 * w, 1e-2)
        assertEquals(at.y, (1 - clip[1]) / 2 * h, 1e-2)
        assertEquals(-at.z / 500, clip[2], 1e-5)
    }

    @Test fun movementFollowsTheFinger() {
        val p = Vec3(10.0, -4.0, 7.0)
        val from = camera.project(p, w, h)
        val free = camera.project(p + camera.moveInView(30.0, -70.0, h), w, h)
        assertNear(free, from + Vec3(30.0, -70.0, 0.0))
        for (axis in listOf(Vec3.X, Vec3.Y, Vec3.Z)) {
            // Dragging along the picture of the axis keeps the point under the finger.
            val picture = camera.project(p + axis * 5.0, w, h) - from
            assertNear(camera.moveOnAxis(axis, picture.x, picture.y, h), axis * 5.0)
        }
    }

    @Test fun anAxisTowardsTheViewerFollowsUpAndDown() {
        val top = OrbitCamera(pitch = 90.0, halfHeight = 50.0)
        assertNear(top.moveOnAxis(Vec3.Z, 0.0, -100.0, h), Vec3(0.0, 0.0, 5.0))
        val bottom = OrbitCamera(pitch = -90.0, halfHeight = 50.0)
        assertNear(bottom.moveOnAxis(Vec3.Z, 0.0, -100.0, h), Vec3(0.0, 0.0, -5.0))
    }

    @Test fun panAndZoomKeepThePointUnderTheFinger() {
        val p = Vec3(10.0, -4.0, 7.0)
        val at = camera.project(p, w, h)
        val panned = camera.pan(12.0, 34.0, h).project(p, w, h)
        assertEquals(at.x + 12, panned.x, 1e-9)
        assertEquals(at.y + 34, panned.y, 1e-9)
        val zoomed = camera.zoom(3.0, at.x, at.y, w, h)
        assertEquals(20.0, zoomed.halfHeight, 1e-9)
        assertEquals(at.x, zoomed.project(p, w, h).x, 1e-9)
        assertEquals(at.y, zoomed.project(p, w, h).y, 1e-9)
    }

    @Test fun fitShowsEverything() {
        val b = Bounds(Vec3(-5.0, 0.0, 0.0), Vec3(5.0, 30.0, 2.0))
        val c = camera.fit(b, w, h)
        for (x in listOf(-5.0, 5.0)) for (y in listOf(0.0, 30.0)) for (z in listOf(0.0, 2.0)) {
            val at = c.project(Vec3(x, y, z), w, h)
            assertTrue(at.x in 0.0..w.toDouble() && at.y in 0.0..h.toDouble())
        }
        assertEquals(camera.halfHeight, camera.fit(Bounds(Vec3.X, Vec3.X), w, h).halfHeight)
    }
}
