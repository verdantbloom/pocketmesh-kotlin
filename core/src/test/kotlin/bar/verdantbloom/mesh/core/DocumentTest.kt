package bar.verdantbloom.mesh.core

import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertTrue
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive

class DocumentTest {
    private val mesh = """"id":"m","positions":[0,0,0,1,0,0,1,1,0,0,1,0],"faceSizes":[4],"corners":[0,1,2,3]"""
    private val place = """"translate":[0,0,0],"rotate":[0,0,0],"scale":[1,1,1]"""

    private fun document(meshes: String = "{$mesh}", objects: String = "", materials: String = "", more: String = "") =
        """{"format":"pocketmesh","version":1,"materials":[$materials],"meshes":[$meshes],"objects":[$objects]$more}"""

    private fun refused(text: String, message: String) {
        val e = assertFailsWith<MeshException> { DocumentReader.read(text) }
        assertEquals(ErrorCode.INVALID, e.code)
        assertEquals(message, e.message)
    }

    @Test fun messagesNameTheProblem() {
        refused("", "This file is not valid JSON")
        refused("[]", "This file is not a pocketmesh document")
        refused("""{"format":"pocketcad","version":1}""", "This is a pocketcad CAD file. This app cannot import those yet; it opens .pmesh files")
        refused("""{"format":"pocketmesh","version":2}""", "This document has version 2, which is newer than this app: it reads version 1")
        refused("""{"format":"pocketmesh","version":1}""", "The document needs \"materials\" to be a list, not missing")
        refused(document(more = ""","x":[nope]"""), "This file is not valid JSON: it has the word nope where a value should be")
        refused(document("{$mesh},{$mesh}"), "Mesh \"m\" has an id that is used more than once")
        refused(document("""{$mesh,"faceSmooth":[1,0]}"""), "Mesh \"m\" needs 1 numbers in \"faceSmooth\", but has 2")
        refused(document("""{$mesh,"faceSmooth":[2]}"""), "Mesh \"m\" needs only 0 and 1 in \"faceSmooth\", but has 2")
        refused(document("""{$mesh,"looseEdges":[0,9]}"""), "Mesh \"m\" uses vertex 9 in \"looseEdges\", but has only 4 vertices (numbered from 0)")
        refused(document("""{$mesh,"looseEdges":[2,2]}"""), "Mesh \"m\" has an edge from vertex 2 to itself in \"looseEdges\"")
        refused(document("""{$mesh,"cornerAttrs":{"uv0":[1]}}"""), "Mesh \"m\" needs 8 numbers in \"uv0\", but has 1")
        refused(document(mesh.replace("[4]", "[2,2]").let { "{$it}" }), "Mesh \"m\" has a face with 2 corners (face number 1); a face needs at least 3")
        refused(document(mesh.replace("2,3]", "2,1]").let { "{$it}" }), "Mesh \"m\" has a face that uses vertex 1 more than once (face number 1)")
        refused(document(mesh.replace("[0,0,0,", "[1e999,0,0,").let { "{$it}" }), "Mesh \"m\" has a number in \"positions\" that is too large")
        refused(document(objects = """{"id":"o","mesh":"z",$place}"""), "Object \"o\" uses the mesh \"z\", which does not exist")
        refused(document(objects = """{"id":"o",${place.replace("[1,1,1]", "[1,0,1]")}}"""), "Object \"o\" has a 0 in \"scale\"")
        refused(document(objects = """{"id":"o",$place,"materialSlots":["red"]}"""), "Object \"o\" uses the material \"red\", which does not exist")
        refused(
            document(objects = """{"id":"o",$place,"modifiers":[{"id":"cut","type":"boolean","enabled":true,"params":{"operand":"o"}}]}"""),
            "Object \"o\", modifier \"cut\" needs \"operand\" to be an earlier object",
        )
        refused(document(more = ""","x":${"[".repeat(300)}${"]".repeat(300)}"""), "This file is not valid JSON: its lists are nested too deeply")
        assertFailsWith<MeshException> { DocumentReader.read("[".repeat(100_000)) }
    }

    @Test fun everythingSurvivesARewrite() {
        val text = document(
            """{$mesh,"faceMaterial":[1],"faceSmooth":[1],"looseEdges":[0,2],"edgeAttrs":{"edges":[0,1],"crease":[0.5],"sharp":[1],"seam":[0],"q":1},
               "cornerAttrs":{"uv0":[0,0,1,0,1,1,0,1],"color0":[1,0,0,1,1,0,0,1,1,0,0,1,1,0,0,1],"q":[2]},"note":{"a":null}}""",
        )
        val once = DocumentReader.read(text)
        assertEquals(Json.parseToJsonElement(text), once.json())
        assertEquals(Json.parseToJsonElement(text), once.json(rewrite = true))
    }

    @Test fun numbersKeepTheirValue() {
        val p = doubleArrayOf(0.1, -0.0, 1e-20, 1e300, 123456789.123, 1.0 / 3)
        val m = MeshData(p, IntArray(0), IntArray(0))
        val back = DocumentReader.read(Document.default().withMesh("cube", m).write()).meshes[0].data
        for (i in p.indices) assertTrue(p[i] == back.positions[i])
    }

    private class Glb(bytes: ByteArray) {
        private val data: ByteBuffer = ByteBuffer.wrap(bytes).order(ByteOrder.LITTLE_ENDIAN)
        private val jsonLength = data.getInt(12)
        val json = Json.parseToJsonElement(bytes.copyOfRange(20, 20 + jsonLength).decodeToString()).jsonObject

        init {
            assertEquals(bytes.size, data.getInt(8))
        }

        private fun JsonObject.int(key: String) = getValue(key).jsonPrimitive.content.toInt()
        fun part(list: String, i: Int) = json.getValue(list).jsonArray[i].jsonObject

        fun floats(accessor: Int): List<Float> {
            val a = part("accessors", accessor)
            val size = when (a.getValue("type").jsonPrimitive.content) { "VEC2" -> 2; "VEC3" -> 3; else -> 4 }
            val start = 28 + jsonLength + part("bufferViews", a.int("bufferView")).int("byteOffset")
            return List(a.int("count") * size) { data.getFloat(start + 4 * it) }
        }

        fun attribute(mesh: Int, primitive: Int, name: String) =
            floats(part("meshes", mesh).getValue("primitives").jsonArray[primitive].jsonObject.getValue("attributes").jsonObject.int(name))
    }

    @Test fun glbIsInMetresWithYUp() {
        val text = document(
            """{$mesh,"cornerAttrs":{"uv0":[0,0.25,1,0,1,1,0,1]}}""",
            """{"id":"p","name":"Parent","translate":[1000,2000,3000],"rotate":[0,0,90],"scale":[1,2,3]},{"id":"c","parent":"p","mesh":"m",$place}""",
        )
        val export = DocumentReader.read(text).toGlb()
        assertEquals(2, export.triangles)
        val glb = Glb(export.bytes)
        val parent = glb.part("nodes", 0)
        fun numbers(key: String) = parent.getValue(key).jsonArray.map { it.jsonPrimitive.content.toDouble() }
        assertEquals(listOf(1.0, 3.0, -2.0), numbers("translation"))
        assertEquals(listOf(1.0, 3.0, 2.0), numbers("scale"))
        assertEquals("[1]", parent["children"].toString())
        numbers("rotation").zip(listOf(0.0, Math.sqrt(0.5), 0.0, Math.sqrt(0.5))).forEach { (a, b) -> assertEquals(b, a, 1e-12) }
        assertContentEquals(listOf(0f, 0f, 0f, 0.001f, 0f, 0f, 0.001f, 0f, -0.001f, 0f, 0f, -0.001f), glb.attribute(0, 0, "POSITION"))
        assertEquals(listOf(0f, 1f, 0f), glb.attribute(0, 0, "NORMAL").take(3))
        assertEquals(0.75f, glb.attribute(0, 0, "TEXCOORD_0")[1])
    }

    @Test fun glbHasOnePrimitivePerMaterial() {
        val cube = MeshData.cube(2.0)
        val m = MeshData(cube.positions, cube.faceSizes, cube.corners, faceMaterial = intArrayOf(1, 0, 0, 0, 0, 0))
        val text = document(
            objects = """{"id":"o","mesh":"m",$place,"materialSlots":["red"]}""",
            materials = """{"id":"red","name":"Red","baseColor":[1,0,0,1],"alphaMode":"MASK"}""",
        )
        val glb = Glb(DocumentReader.read(text).withMesh("m", m).toGlb().bytes)
        assertEquals(2, glb.part("meshes", 0).getValue("primitives").jsonArray.size)
        assertEquals(5 * 4 * 3, glb.attribute(0, 0, "POSITION").size)
        assertEquals("Red", glb.part("materials", 0).getValue("name").jsonPrimitive.content)
        assertEquals("Default", glb.part("materials", 1).getValue("name").jsonPrimitive.content)
    }
}
