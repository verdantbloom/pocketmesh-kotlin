package bar.verdantbloom.mesh

import android.util.Log
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import bar.verdantbloom.mesh.conformance.Conformance
import bar.verdantbloom.mesh.conformance.Fixture
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

/** The same fixtures and rules as the host tests, on the device. */
@RunWith(AndroidJUnit4::class)
class DeviceConformanceTest {
    private fun load(folder: String, prefix: String = ""): List<Fixture> {
        val assets = InstrumentationRegistry.getInstrumentation().context.assets
        fun read(name: String) = assets.open("$folder/$name").use { it.readBytes().decodeToString() }
        return assets.list(folder).orEmpty().filter { it.endsWith(".pmesh") }.sorted().map {
            val name = it.removeSuffix(".pmesh")
            Fixture(prefix + name, read(it), read("$name.expected.json"))
        }
    }

    @Test fun sharedFixtures() {
        val invalid = load("fixtures/invalid", "invalid/")
        val fixtures = load("fixtures") + invalid
        assertTrue("both kinds of fixture must be present", invalid.isNotEmpty() && fixtures.size > invalid.size)
        val failed = fixtures.map(Conformance::run).filter { it.problem != null }
        Log.i("pocketmesh", "Shared fixtures: ${fixtures.size - failed.size} of ${fixtures.size} passed (${invalid.size} of them must be rejected)")
        assertEquals("", failed.joinToString("\n") { "${it.name}: ${it.problem}" })
    }
}
