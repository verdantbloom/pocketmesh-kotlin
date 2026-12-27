package bar.verdantbloom.mesh.conformance

import bar.verdantbloom.mesh.core.Document
import bar.verdantbloom.mesh.core.DocumentReader
import bar.verdantbloom.mesh.core.Measures
import bar.verdantbloom.mesh.core.MeshException
import bar.verdantbloom.mesh.core.evaluate
import bar.verdantbloom.mesh.core.measure
import java.io.File
import kotlin.math.abs
import kotlin.math.sqrt
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.boolean
import kotlinx.serialization.json.double
import kotlinx.serialization.json.doubleOrNull
import kotlinx.serialization.json.int
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive

class Fixture(val name: String, val document: String, val expected: String)

/** [problem] is null when the fixture passed. */
class Outcome(val name: String, val problem: String?)

/** The rules of section 6 of the shared format, used by both the host and the device tests. */
object Conformance {
    private val KNOWN = setOf("level", "vertices", "edges", "faces", "closed", "volume", "area", "bbox", "error")

    /** Every fixture under [folder], including sub-folders. Fails when one has no expected file. */
    fun load(folder: File): List<Fixture> {
        require(folder.isDirectory) {
            "No fixtures at $folder. Check out verdantbloom/pocketcad and set POCKETCAD_MESH_FIXTURES to its fixtures/mesh."
        }
        return folder.walk().filter { it.extension == "pmesh" }.sorted().map {
            val expected = File(it.path.removeSuffix(".pmesh") + ".expected.json")
            Fixture(it.relativeTo(folder).path.removeSuffix(".pmesh"), it.readText(), expected.readText())
        }.toList()
    }

    fun run(fixture: Fixture) = Outcome(fixture.name, problem(fixture))

    private fun problem(fixture: Fixture): String? {
        val expected = Json.parseToJsonElement(fixture.expected).jsonObject
        (expected.keys - KNOWN).firstOrNull()?.let { return "this test cannot check \"$it\"" }
        val wantedError = expected["error"]?.jsonPrimitive?.content
        val document = try {
            DocumentReader.read(fixture.document)
        } catch (e: MeshException) {
            return when {
                wantedError == null -> "unexpected ${e.code}: ${e.message}"
                e.code != wantedError -> "expected $wantedError but got ${e.code}: ${e.message}"
                e.message.isNullOrBlank() -> "the error has no message"
                else -> null
            }
        }
        if (wantedError != null) return "expected $wantedError but it was accepted"

        val original = Json.parseToJsonElement(fixture.document)
        if (!same(original, Json.parseToJsonElement(document.write()))) return "load and save changed the document"
        // Also with every number written from memory, as happens after an edit.
        val rewritten = document.json(rewrite = true).toString()
        if (!same(original, DocumentReader.read(rewritten).json(rewrite = true))) return "load, save, load changed the document"

        return document.objects.mapNotNull { measure(document, it.id) }.singleOrNull()?.let { compare(it, expected) }
            ?: if (document.objects.size == 1) null else "this test needs exactly one object"
    }

    /** The object after its modifiers, in world space. Null when it has no mesh. */
    fun measure(document: Document, objectId: String): Measures? {
        val o = document.objectById(objectId) ?: return null
        val mesh = evaluate(document.meshOf(o) ?: return null, o.modifiers).mesh
        return mesh.withPositions(document.worldTransforms.getValue(objectId).points(mesh.positions)).measure()
    }

    private fun compare(got: Measures, expected: JsonObject): String? {
        val problems = ArrayList<String>()
        fun count(key: String, value: Int) = expected[key]?.jsonPrimitive?.int?.let { if (it != value) problems += "$key $value, expected $it" }
        count("vertices", got.vertices)
        count("edges", got.edges)
        count("faces", got.faces)
        expected["closed"]?.jsonPrimitive?.boolean?.let { if (it != got.closed) problems += "closed ${got.closed}, expected $it" }
        fun near(key: String, value: Double) = expected[key]?.jsonPrimitive?.double?.let {
            if (!(abs(value - it) <= 1e-3 * abs(it))) problems += "$key $value, expected $it"
        }
        near("volume", got.volume)
        near("area", got.area)
        expected["bbox"]?.jsonArray?.let { box ->
            val (lo, hi) = box.map { corner -> corner.jsonArray.map { it.jsonPrimitive.double } }
            val tolerance = 1e-3 * sqrt((0..2).sumOf { (hi[it] - lo[it]) * (hi[it] - lo[it]) })
            val b = got.bounds
            if (b == null || (0..2).any { !(abs(b.min[it] - lo[it]) <= tolerance && abs(b.max[it] - hi[it]) <= tolerance) }) {
                problems += "bounding box $b, expected $box"
            }
        }
        return problems.joinToString("; ").ifEmpty { null }
    }

    /** Equal, with numbers compared by value, so 1 and 1.0 are the same. */
    private fun same(a: JsonElement, b: JsonElement): Boolean = when (a) {
        is JsonObject -> b is JsonObject && a.keys == b.keys && a.all { (k, v) -> same(v, b.getValue(k)) }
        is JsonArray -> b is JsonArray && a.size == b.size && a.indices.all { same(a[it], b[it]) }
        is JsonPrimitive -> a == b || (b is JsonPrimitive && !a.isString && !b.isString && a.doubleOrNull != null && a.doubleOrNull == b.doubleOrNull)
    }
}
