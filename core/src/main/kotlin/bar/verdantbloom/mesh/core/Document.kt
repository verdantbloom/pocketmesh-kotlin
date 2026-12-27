package bar.verdantbloom.mesh.core

import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive

/*
 * A valid version 1 document. Nothing here is ever changed in place. Each part keeps the JSON it was read
 * from, so keys this app does not know are written back as they were.
 */

/** Values are linear 0..1, with glTF's defaults. */
class Material(
    val id: String,
    val name: String,
    val baseColor: DoubleArray,
    val metallic: Double,
    val roughness: Double,
    val emissive: DoubleArray,
    val alphaMode: String,
    val alphaCutoff: Double,
    val doubleSided: Boolean,
    internal val raw: JsonObject,
)

class DocMesh internal constructor(
    val id: String,
    val data: MeshData,
    private val raw: JsonObject,
    /** False while [raw] still says the same as [data]. */
    private val changed: Boolean,
) {
    fun with(data: MeshData) = if (data === this.data) this else DocMesh(id, data, raw, true)

    /** [rewrite] writes the numbers from memory even when nothing changed. */
    internal fun json(rewrite: Boolean = false): JsonObject {
        if (!changed && !rewrite) return raw
        val e = data.edgeAttrs
        val hasCornerAttrs = data.uv0 != null || data.color0 != null
        return raw.with(
            "id" to JsonPrimitive(id),
            "positions" to json(data.positions),
            "faceSizes" to json(data.faceSizes),
            "corners" to json(data.corners),
            "faceMaterial" to data.faceMaterial?.let(::json),
            "faceSmooth" to data.faceSmooth?.let(::json),
            "looseEdges" to data.looseEdges?.let(::json),
            "edgeAttrs" to if (e == null) null else raw.part("edgeAttrs").with(
                "edges" to json(e.edges),
                "crease" to e.crease?.let(::json),
                "sharp" to e.sharp?.let(::json),
                "seam" to e.seam?.let(::json),
            ),
            "cornerAttrs" to if (!hasCornerAttrs) null else raw.part("cornerAttrs").with(
                "uv0" to data.uv0?.let(::json),
                "color0" to data.color0?.let(::json),
            ),
        )
    }

    private fun JsonObject.part(key: String) = this[key] as? JsonObject ?: JsonObject(emptyMap())

    companion object {
        fun new(id: String, data: MeshData) = DocMesh(id, data, JsonObject(emptyMap()), true)
    }
}

class Modifier(val id: String, val type: String, val enabled: Boolean, val params: JsonObject)

class SceneObject internal constructor(
    val id: String,
    val name: String,
    /** An object earlier in the list. */
    val parent: String?,
    val mesh: String?,
    val translate: Vec3,
    /** Degrees; X is applied first, then Y, then Z. */
    val rotate: Vec3,
    val scale: Vec3,
    val visible: Boolean,
    val materialSlots: List<String>,
    val modifiers: List<Modifier>,
    internal val raw: JsonObject,
) {
    val label get() = name.ifBlank { id }
    val local get() = Transform.of(translate, rotate, scale)

    fun movedTo(place: Vec3) = SceneObject(
        id, name, parent, mesh, place, rotate, scale, visible, materialSlots, modifiers,
        raw.with("translate" to json(place)),
    )

    companion object {
        fun new(id: String, name: String, mesh: String?) = SceneObject(
            id, name, null, mesh, Vec3.ZERO, Vec3.ZERO, Vec3(1.0, 1.0, 1.0), true, emptyList(), emptyList(),
            json(
                "id" to JsonPrimitive(id), "name" to JsonPrimitive(name), "parent" to JsonNull,
                "mesh" to (mesh?.let(::JsonPrimitive) ?: JsonNull),
                "translate" to json(Vec3.ZERO), "rotate" to json(Vec3.ZERO), "scale" to json(Vec3(1.0, 1.0, 1.0)),
                "visible" to JsonPrimitive(true), "materialSlots" to JsonArray(emptyList()), "modifiers" to JsonArray(emptyList()),
            ),
        )
    }
}

class Document internal constructor(
    val name: String,
    val materials: List<Material>,
    val meshes: List<DocMesh>,
    val objects: List<SceneObject>,
    private val raw: JsonObject,
) {
    private val objectsById = objects.associateBy { it.id }
    private val meshesById = meshes.associateBy { it.id }

    fun objectById(id: String?): SceneObject? = objectsById[id]
    fun meshById(id: String?): DocMesh? = meshesById[id]
    fun meshOf(o: SceneObject?): MeshData? = meshById(o?.mesh)?.data

    /** From object space to world space, for every object. Parents come first in the list. */
    val worldTransforms: Map<String, Transform> by lazy {
        val out = HashMap<String, Transform>()
        for (o in objects) out[o.id] = o.parent?.let { out.getValue(it) * o.local } ?: o.local
        out
    }

    fun withMesh(id: String, data: MeshData) =
        Document(name, materials, meshes.map { if (it.id == id) it.with(data) else it }, objects, raw)

    fun withObject(changed: SceneObject) =
        Document(name, materials, meshes, objects.map { if (it.id == changed.id) changed else it }, raw)

    /** [rewrite] writes every number from memory; otherwise parts that never changed stay as they were read. */
    fun json(rewrite: Boolean = false) = raw.with(
        "materials" to JsonArray(materials.map { it.raw }),
        "meshes" to JsonArray(meshes.map { it.json(rewrite) }),
        "objects" to JsonArray(objects.map { it.raw }),
    )

    /** The text of a .pmesh file. */
    fun write(): String = json().toString()

    companion object {
        /** One cube of 20 mm at the origin. */
        fun default(): Document = Document(
            "Untitled", emptyList(), listOf(DocMesh.new("cube", MeshData.cube(20.0))), listOf(SceneObject.new("cube", "Cube", "cube")),
            json(
                "format" to JsonPrimitive("pocketmesh"), "version" to JsonPrimitive(1), "name" to JsonPrimitive("Untitled"),
                "materials" to JsonArray(emptyList()), "meshes" to JsonArray(emptyList()), "objects" to JsonArray(emptyList()),
                "extras" to JsonObject(emptyMap()),
            ),
        )
    }
}
