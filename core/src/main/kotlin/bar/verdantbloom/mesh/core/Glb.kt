package bar.verdantbloom.mesh.core

import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive

/** [issues] has one line for each modifier that was left out. */
class GlbExport(val bytes: ByteArray, val triangles: Int, val issues: List<String>)

/**
 * Writes the scene as binary glTF 2.0: modifiers applied, triangulated, one node per object, one primitive per
 * material slot in use, in metres with Y up. The same document always gives the same bytes.
 */
fun Document.toGlb(): GlbExport = GlbWriter(this).write()

private class GlbWriter(private val document: Document) {
    private class Chunk(val offset: Int, val data: ByteArray)

    private val chunks = ArrayList<Chunk>()
    private var length = 0
    private val bufferViews = ArrayList<JsonElement>()
    private val accessors = ArrayList<JsonElement>()
    private val meshes = ArrayList<JsonElement>()
    private val materials = ArrayList<JsonElement>()
    private val materialNumbers = HashMap<String?, Int>()
    private val issues = ArrayList<String>()
    private var triangles = 0

    fun write(): GlbExport {
        val objects = document.objects
        val children = objects.indices.filter { objects[it].parent != null }.groupBy { objects[it].parent }
        val nodes = objects.map { o ->
            json(
                "name" to text(o.name),
                *transform(o),
                "children" to children[o.id]?.toIntArray()?.let(::json),
                "mesh" to if (o.visible) mesh(o)?.let(::JsonPrimitive) else null,
            )
        }
        val roots = objects.indices.filter { objects[it].parent == null }
        val gltf = json(
            "asset" to json("version" to JsonPrimitive("2.0"), "generator" to JsonPrimitive("pocketmesh-kotlin")),
            "scene" to JsonPrimitive(0),
            "scenes" to JsonArray(listOf(json("name" to text(document.name), "nodes" to list(roots.map { JsonPrimitive(it) })))),
            "nodes" to list(nodes),
            "meshes" to list(meshes),
            "materials" to list(materials),
            "accessors" to list(accessors),
            "bufferViews" to list(bufferViews),
            "buffers" to if (length == 0) null else JsonArray(listOf(json("byteLength" to JsonPrimitive(length)))),
        )
        return GlbExport(pack(gltf), triangles, issues)
    }

    /** glTF does not allow empty lists. */
    private fun list(items: List<JsonElement>) = if (items.isEmpty()) null else JsonArray(items)

    private fun text(s: String) = if (s.isEmpty()) null else JsonPrimitive(s)

    private fun pack(gltf: JsonObject): ByteArray {
        val text = gltf.toString().toByteArray()
        val textLength = (text.size + 3) / 4 * 4
        val total = 20 + textLength + if (length > 0) 8 + length else 0
        val out = ByteBuffer.allocate(total).order(ByteOrder.LITTLE_ENDIAN)
        out.putInt(0x46546C67).putInt(2).putInt(total).putInt(textLength).putInt(0x4E4F534A).put(text)
        while (out.position() < 20 + textLength) out.put(' '.code.toByte())
        if (length > 0) {
            out.putInt(length).putInt(0x004E4942)
            val start = out.position()
            for (c in chunks) out.position(start + c.offset).also { out.put(c.data) }
        }
        return out.array()
    }

    private fun accessor(data: ByteArray, componentType: Int, type: String, count: Int, vararg extra: Pair<String, JsonElement?>): JsonElement {
        val isIndex = type == "SCALAR"
        bufferViews += json(
            "buffer" to JsonPrimitive(0),
            "byteOffset" to JsonPrimitive(length),
            "byteLength" to JsonPrimitive(data.size),
            "target" to JsonPrimitive(if (isIndex) 34963 else 34962),
        )
        chunks += Chunk(length, data)
        length = Math.addExact(length, (data.size + 3) / 4 * 4)
        accessors += json(
            "bufferView" to JsonPrimitive(bufferViews.size - 1),
            "componentType" to JsonPrimitive(componentType),
            "count" to JsonPrimitive(count),
            "type" to JsonPrimitive(type),
            *extra,
        )
        return JsonPrimitive(accessors.size - 1)
    }

    private fun floats(data: FloatArray, type: String, size: Int, vararg extra: Pair<String, JsonElement?>): JsonElement {
        val bytes = ByteBuffer.allocate(data.size * 4).order(ByteOrder.LITTLE_ENDIAN)
        bytes.asFloatBuffer().put(data)
        return accessor(bytes.array(), 5126, type, data.size / size, *extra)
    }

    private fun mesh(o: SceneObject): Int? {
        val source = document.meshOf(o) ?: return null
        val evaluation = evaluate(source, o.modifiers)
        issues += evaluation.issues.map { "\"${o.label}\": $it" }
        val mesh = evaluation.mesh
        val split = mesh.triangulate()
        if (split.count == 0) return null
        triangles += split.count
        val groups = mesh.normalGroups()
        val normals = mesh.cornerNormals(groups)
        // Corners share a glTF vertex when position and normal agree and nothing else differs.
        val apart = mesh.uv0 != null || mesh.color0 != null
        val bySlot = (0 until split.count).groupBy { mesh.faceMaterial?.get(split.face[it]) ?: 0 }.toSortedMap()
        val primitives = bySlot.map { (slot, list) ->
            val number = HashMap<Int, Int>()
            val used = Ints(list.size * 3)
            val indices = IntArray(list.size * 3) {
                val c = split.corners[3 * list[it / 3] + it % 3]
                number.getOrPut(if (apart) c else groups[c]) { used.add(c); used.size - 1 }
            }
            primitive(o, slot, mesh, normals, used.toArray(), indices)
        }
        meshes += json("name" to text(o.name), "primitives" to JsonArray(primitives))
        return meshes.size - 1
    }

    private fun primitive(o: SceneObject, slot: Int, mesh: MeshData, normals: DoubleArray, used: IntArray, indices: IntArray): JsonElement {
        val positions = FloatArray(used.size * 3)
        val directions = FloatArray(used.size * 3)
        for ((i, c) in used.withIndex()) {
            put(positions, i, mesh.positions.point(mesh.corners[c]) * 0.001)
            put(directions, i, normals.point(c))
        }
        if (positions.any { !it.isFinite() }) {
            throw EditException("\"${o.label}\" is too large for a GLB file, which stores 32-bit numbers")
        }
        val bounds = boundsOf(DoubleArray(positions.size) { positions[it].toDouble() })!!
        // 65535 itself is reserved.
        val short = used.size <= 65535
        val bytes = ByteBuffer.allocate(indices.size * if (short) 2 else 4).order(ByteOrder.LITTLE_ENDIAN)
        for (i in indices) if (short) bytes.putShort(i.toShort()) else bytes.putInt(i)
        return json(
            "attributes" to json(
                "POSITION" to floats(positions, "VEC3", 3, "min" to json(bounds.min), "max" to json(bounds.max)),
                "NORMAL" to floats(directions, "VEC3", 3),
                "TEXCOORD_0" to mesh.uv0?.let { uv ->
                    floats(FloatArray(used.size * 2) { (if (it % 2 == 0) uv[2 * used[it / 2]] else 1 - uv[2 * used[it / 2] + 1]).toFloat() }, "VEC2", 2)
                },
                "COLOR_0" to mesh.color0?.let { color ->
                    floats(FloatArray(used.size * 4) { color[4 * used[it / 4] + it % 4].coerceIn(0.0, 1.0).toFloat() }, "VEC4", 4)
                },
            ),
            "indices" to accessor(bytes.array(), if (short) 5123 else 5125, "SCALAR", indices.size),
            "material" to JsonPrimitive(material(o.materialSlots.getOrNull(slot))),
        )
    }

    /** Z up to Y up. Adding 0 turns -0 into 0. */
    private fun yUp(v: Vec3) = Vec3(v.x, v.z, 0.0 - v.y)

    private fun put(out: FloatArray, i: Int, v: Vec3) = yUp(v).let { for (k in 0..2) out[3 * i + k] = it[k].toFloat() }

    /** Defaults are left out. */
    private fun transform(o: SceneObject): Array<Pair<String, JsonElement?>> {
        val cx = cosDeg(o.rotate.x / 2)
        val sx = sinDeg(o.rotate.x / 2)
        val cy = cosDeg(o.rotate.y / 2)
        val sy = sinDeg(o.rotate.y / 2)
        val cz = cosDeg(o.rotate.z / 2)
        val sz = sinDeg(o.rotate.z / 2)
        val axis = yUp(Vec3(sx * cy * cz - cx * sy * sz, cx * sy * cz + sx * cy * sz, cx * cy * sz - sx * sy * cz))
        val w = cx * cy * cz + sx * sy * sz
        return arrayOf(
            "translation" to if (o.translate == Vec3.ZERO) null else json(yUp(o.translate) * 0.001),
            "rotation" to if (o.rotate == Vec3.ZERO) null else json(doubleArrayOf(axis.x, axis.y, axis.z, w)),
            "scale" to if (o.scale == Vec3(1.0, 1.0, 1.0)) null else json(Vec3(o.scale.x, o.scale.z, o.scale.y)),
        )
    }

    private fun material(id: String?): Int = materialNumbers.getOrPut(id) {
        val m = document.materials.find { it.id == id }
        materials += if (m == null) PLAIN else json(
            "name" to text(m.name),
            "pbrMetallicRoughness" to json(
                "baseColorFactor" to json(clamped(m.baseColor)),
                "metallicFactor" to json(m.metallic.coerceIn(0.0, 1.0)),
                "roughnessFactor" to json(m.roughness.coerceIn(0.0, 1.0)),
            ),
            "emissiveFactor" to if (m.emissive.any { it > 0 }) json(clamped(m.emissive)) else null,
            "alphaMode" to if (m.alphaMode == "OPAQUE") null else JsonPrimitive(m.alphaMode),
            // glTF allows the cutoff only together with MASK.
            "alphaCutoff" to if (m.alphaMode == "MASK") json(m.alphaCutoff.coerceAtLeast(0.0)) else null,
            "doubleSided" to if (m.doubleSided) JsonPrimitive(true) else null,
        )
        materials.size - 1
    }

    private fun clamped(v: DoubleArray) = DoubleArray(v.size) { v[it].coerceIn(0.0, 1.0) }

    private companion object {
        /** Used for faces whose slot is empty. glTF's own default is fully metallic, which looks black in many viewers. */
        val PLAIN = json(
            "name" to JsonPrimitive("Default"),
            "pbrMetallicRoughness" to json(
                "baseColorFactor" to json(doubleArrayOf(0.8, 0.8, 0.8, 1.0)),
                "metallicFactor" to json(0.0),
                "roughnessFactor" to json(0.5),
            ),
        )
    }
}
