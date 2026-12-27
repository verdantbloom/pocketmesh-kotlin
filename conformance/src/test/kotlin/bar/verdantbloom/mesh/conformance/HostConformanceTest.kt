package bar.verdantbloom.mesh.conformance

import bar.verdantbloom.mesh.core.DocumentReader
import bar.verdantbloom.mesh.core.toGlb
import java.io.File
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class HostConformanceTest {
    private val folder = File(System.getProperty("pocketmesh.fixtures"))

    @Test fun sharedFixtures() {
        val fixtures = Conformance.load(folder)
        val failed = fixtures.map(Conformance::run).filter { it.problem != null }
        val invalid = fixtures.count { it.name.startsWith("invalid") }
        println("Shared fixtures: ${fixtures.size - failed.size} of ${fixtures.size} passed ($invalid of them must be rejected)")
        assertEquals("", failed.joinToString("\n") { "${it.name}: ${it.problem}" })
        assertTrue(fixtures.size > invalid && invalid > 0, "both kinds of fixture must be present in $folder")
    }

    /** Leaves the files in build/glb, where tools/gltf checks them with the Khronos validator. */
    @Test fun everyFixtureExports() {
        val out = File("build/glb").apply { deleteRecursively(); mkdirs() }
        for (f in Conformance.load(folder).filter { !it.name.startsWith("invalid") }) {
            File(out, "${f.name}.glb").writeBytes(DocumentReader.read(f.document).toGlb().bytes)
        }
    }
}
