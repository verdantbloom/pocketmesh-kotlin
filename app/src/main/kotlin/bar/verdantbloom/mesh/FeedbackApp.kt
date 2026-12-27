package bar.verdantbloom.mesh

import bar.verdantbloom.mesh.feedback.withoutNames
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put

/** Where this app's feedback goes. */
internal const val FEEDBACK_APP = "pocketmesh-kotlin"
internal const val FEEDBACK_ORIGIN = "https://mesh.verdantbloom.bar"

/** The words of the file format, which may stay in an error message. */
private val FORMAT_WORDS = setOf(
    "format", "version", "displayUnit", "materials", "meshes", "objects", "id", "name", "alphaMode", "baseColor", "metallic",
    "roughness", "emissive", "alphaCutoff", "doubleSided", "positions", "faceSizes", "corners", "edgeAttrs", "edges", "crease",
    "sharp", "seam", "cornerAttrs", "uv0", "color0", "faceMaterial", "faceSmooth", "looseEdges", "parent", "mesh", "translate",
    "rotate", "scale", "visible", "materialSlots", "modifiers", "type", "enabled", "params", "operand",
)

/** The one message that shows a word of a broken file without quotes. */
private val STRAY_WORD = Regex("the word .* where")

/** What goes along with the user's words: counts and the error on screen, nothing out of the document. */
internal fun feedbackState(ui: UiState): JsonObject = buildJsonObject {
    val state = ui.editor
    put("objects", state.document.objects.size)
    state.mesh?.let {
        put("vertices", it.vertexCount)
        put("edges", it.topology.edgeCount)
        put("faces", it.faceCount)
    }
    put("editing", state.editing)
    if (state.editing) put("selected", state.selection.items.size)
    put("tool", ui.tool.name.lowercase())
    if (ui.error != null) {
        put("error", withoutNames((ui.errorToReport ?: ui.error).replace(STRAY_WORD, "a word where"), FORMAT_WORDS))
    }
}
