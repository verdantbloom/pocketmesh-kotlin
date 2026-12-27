package bar.verdantbloom.mesh.core

import kotlinx.serialization.SerializationException
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject

/** Reads and validates format version 1. Every rejection is a [MeshException]. */
object DocumentReader {
    private val UNITS = setOf("mm", "cm", "m", "in")
    private val ALPHA_MODES = setOf("OPAQUE", "MASK", "BLEND")

    fun read(text: String): Document {
        val json = try {
            Json.parseToJsonElement(text.removePrefix("\uFEFF"))
        } catch (e: SerializationException) {
            throw MeshException(ErrorCode.INVALID, "This file is not valid JSON", e)
        }
        val top = json as? JsonObject ?: invalid("This file is not a pocketmesh document")
        if (string(top["format"]) == "pocketcad") {
            invalid("This is a pocketcad CAD file. This app cannot import those yet; it opens .pmesh files")
        }
        if (string(top["format"]) != "pocketmesh") invalid("This file is not a pocketmesh document (wrong \"format\")")
        val version = number(top["version"]) ?: invalid("The document has no valid \"version\"")
        if (version > 1) invalid("This document has version ${show(top["version"])}, which is newer than this app: it reads version 1")
        if (version != 1.0) invalid("Version ${show(top["version"])} is not supported; this app reads version 1")
        syntaxProblem(top)?.let { invalid("This file is not valid JSON: $it") }

        val document = Fields("The document", top)
        val unit = document.text("displayUnit")
        if (unit != null && unit !in UNITS) document.bad("needs \"displayUnit\" to be mm, cm, m or in, not \"$unit\"")

        val materials = document.items("materials", "Material") { f, id, _ -> readMaterial(f, id) }
        val meshes = document.items("meshes", "Mesh") { f, id, _ -> DocMesh(id, readMesh(f), f.o, false) }
        val materialIds = materials.mapTo(HashSet()) { it.id }
        val meshIds = meshes.mapTo(HashSet()) { it.id }
        val objects = document.items("objects", "Object") { f, id, earlier -> readObject(f, id, earlier, meshIds, materialIds) }
        return Document(document.text("name").orEmpty(), materials, meshes, objects, top)
    }

    private fun readMaterial(f: Fields, id: String): Material {
        val mode = f.text("alphaMode") ?: "OPAQUE"
        if (mode !in ALPHA_MODES) f.bad("needs \"alphaMode\" to be OPAQUE, MASK or BLEND, not \"$mode\"")
        return Material(
            id,
            f.text("name").orEmpty(),
            f.optional("baseColor") { f.numbers(it, 4) } ?: doubleArrayOf(1.0, 1.0, 1.0, 1.0),
            f.optional("metallic", f::number) ?: 1.0,
            f.optional("roughness", f::number) ?: 1.0,
            f.optional("emissive") { f.numbers(it, 3) } ?: DoubleArray(3),
            mode,
            f.optional("alphaCutoff", f::number) ?: 0.5,
            f.optional("doubleSided", f::flag) ?: false,
            f.o,
        )
    }

    private fun readMesh(f: Fields): MeshData {
        val positions = f.numbers("positions")
        if (positions.size % 3 != 0) f.bad("needs x, y, z for each vertex, but \"positions\" has ${positions.size} numbers")
        val vertices = positions.size / 3
        val sizes = f.whole("faceSizes")
        val small = sizes.indexOfFirst { it < 3 }
        if (small >= 0) f.bad("has a face with ${sizes[small]} corners (face number ${small + 1}); a face needs at least 3")
        val corners = f.whole("corners")
        val total = sizes.sumOf { it.toLong() }
        if (total != corners.size.toLong()) f.bad("has ${corners.size} corners, but its \"faceSizes\" add up to $total")
        f.vertices("corners", corners, vertices)
        val lastFace = IntArray(vertices) { -1 }
        var c = 0
        for ((face, n) in sizes.withIndex()) repeat(n) {
            val v = corners[c++]
            if (lastFace[v] == face) f.bad("has a face that uses vertex $v more than once (face number ${face + 1})")
            lastFace[v] = face
        }

        val edgeAttrs = f.part("edgeAttrs")?.let { e ->
            val edges = e.pairs("edges", vertices)
            val count = edges.size / 2
            EdgeAttrs(
                edges,
                e.optional("crease") { e.numbers(it, count) },
                e.optional("sharp") { e.flags(it, count) },
                e.optional("seam") { e.flags(it, count) },
            )
        }
        val cornerAttrs = f.part("cornerAttrs")
        return MeshData(
            positions, sizes, corners,
            f.optional("faceMaterial") { f.whole(it, sizes.size) },
            f.optional("faceSmooth") { f.flags(it, sizes.size) },
            f.optional("looseEdges") { f.pairs(it, vertices) },
            edgeAttrs,
            cornerAttrs?.optional("uv0") { cornerAttrs.numbers(it, 2 * corners.size) },
            cornerAttrs?.optional("color0") { cornerAttrs.numbers(it, 4 * corners.size) },
        )
    }

    private fun readObject(f: Fields, id: String, earlier: Set<String>, meshes: Set<String>, materials: Set<String>): SceneObject {
        val parent = f.reference("parent")
        if (parent != null && parent !in earlier) f.bad("has the parent \"$parent\", which is not an earlier object")
        val mesh = f.reference("mesh")
        if (mesh != null && mesh !in meshes) f.bad("uses the mesh \"$mesh\", which does not exist")
        val scale = f.vector("scale")
        if (scale.x == 0.0 || scale.y == 0.0 || scale.z == 0.0) f.bad("has a 0 in \"scale\"")
        val slots = f.optional("materialSlots") { key ->
            f.list(key).map { e ->
                val slot = string(e) ?: f.bad("needs \"$key\" to be a list of material ids")
                if (slot !in materials) f.bad("uses the material \"$slot\", which does not exist")
                slot
            }
        }
        val modifiers = f.optional("modifiers") { key ->
            f.items(key, "modifier", "Object \"$id\", ") { m, modifierId, _ ->
                val type = m.text("type") ?: m.bad("has no \"type\"")
                val params = m.part("params") ?: m.bad("has no \"params\"")
                if (type == "boolean") {
                    val operand = params.reference("operand")
                    if (operand == null || operand !in earlier) m.bad("needs \"operand\" to be an earlier object")
                }
                Modifier(modifierId, type, m.flag("enabled"), params.o)
            }
        }
        return SceneObject(
            id, f.text("name").orEmpty(), parent, mesh, f.vector("translate"), f.vector("rotate"), scale,
            f.optional("visible", f::flag) ?: true, slots.orEmpty(), modifiers.orEmpty(), f.o,
        )
    }

    /** Reads the values of one JSON object. [label] starts every message about it. */
    private class Fields(val label: String, val o: JsonObject) {
        fun bad(problem: String): Nothing = invalid("$label $problem")

        fun <T> optional(key: String, read: (String) -> T): T? = if (key in o) read(key) else null

        fun text(key: String): String? = optional(key) { string(o[it]) ?: bad("needs \"$it\" to be text, not ${show(o[it])}") }

        fun flag(key: String): Boolean = boolean(o[key]) ?: bad("needs \"$key\" to be true or false, not ${show(o[key])}")

        fun number(key: String): Double = finite(o[key], key)

        fun list(key: String): JsonArray = o[key] as? JsonArray ?: bad("needs \"$key\" to be a list, not ${show(o[key])}")

        fun part(key: String): Fields? = optional(key) {
            Fields(label, o[it] as? JsonObject ?: bad("needs \"$it\" to be an object, not ${show(o[it])}"))
        }

        /** An id, or null when it is absent or null. */
        fun reference(key: String): String? = if (o[key] == null || o[key] is JsonNull) null else text(key)

        fun numbers(key: String, size: Int = -1): DoubleArray {
            val list = list(key)
            checkSize(key, list, size)
            return DoubleArray(list.size) { finite(list[it], key) }
        }

        fun vector(key: String) = numbers(key, 3).point(0)

        fun whole(key: String, size: Int = -1): IntArray {
            val list = list(key)
            checkSize(key, list, size)
            return IntArray(list.size) {
                val v = finite(list[it], key)
                if (v < 0 || v != Math.rint(v) || v > Int.MAX_VALUE) bad("needs whole numbers from 0 in \"$key\", but has ${show(list[it])}")
                v.toInt()
            }
        }

        fun flags(key: String, size: Int): IntArray = whole(key, size).onEach { if (it > 1) bad("needs only 0 and 1 in \"$key\", but has $it") }

        fun vertices(key: String, indices: IntArray, vertices: Int) {
            val wrong = indices.firstOrNull { it >= vertices } ?: return
            bad("uses vertex $wrong in \"$key\", but has only $vertices vertices (numbered from 0)")
        }

        fun pairs(key: String, vertices: Int): IntArray {
            val v = whole(key)
            if (v.size % 2 != 0) bad("needs pairs in \"$key\", but has ${v.size} numbers")
            vertices(key, v, vertices)
            for (i in v.indices step 2) if (v[i] == v[i + 1]) bad("has an edge from vertex ${v[i]} to itself in \"$key\"")
            return v
        }

        fun <T> items(key: String, kind: String, within: String = "", read: (Fields, String, Set<String>) -> T): List<T> {
            val seen = HashSet<String>()
            return list(key).mapIndexed { i, e ->
                val number = "$within$kind number ${i + 1}"
                val item = e as? JsonObject ?: invalid("$number is not an object")
                val id = string(item["id"])
                if (id.isNullOrEmpty()) invalid("$number has no \"id\"")
                val fields = Fields("$within$kind \"${id.take(64)}\"", item)
                if (id in seen) fields.bad("has an id that is used more than once")
                read(fields, id, seen).also { seen += id }
            }
        }

        private fun checkSize(key: String, list: JsonArray, size: Int) {
            if (size >= 0 && list.size != size) bad("needs $size numbers in \"$key\", but has ${list.size}")
        }

        private fun finite(e: JsonElement?, key: String): Double {
            val v = number(e) ?: bad("needs only numbers in \"$key\", but has ${show(e)}")
            if (!v.isFinite()) bad("has a number in \"$key\" that is too large")
            return v
        }
    }

    private fun invalid(message: String): Nothing = throw MeshException(ErrorCode.INVALID, message)
}
