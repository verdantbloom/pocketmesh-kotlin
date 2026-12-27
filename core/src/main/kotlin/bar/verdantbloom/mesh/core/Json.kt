package bar.verdantbloom.mesh.core

import kotlin.math.abs
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive

internal fun string(e: JsonElement?): String? = (e as? JsonPrimitive)?.takeIf { it.isString }?.content

/** Null unless [e] is a JSON number. Overflow gives an infinity, which callers reject. */
internal fun number(e: JsonElement?): Double? =
    if (e !is JsonPrimitive || e is JsonNull || e.isString) null else e.content.takeIf(::isJsonNumber)?.toDouble()

internal fun boolean(e: JsonElement?): Boolean? = when {
    e !is JsonPrimitive || e.isString -> null
    e.content == "true" -> true
    e.content == "false" -> false
    else -> null
}

/** Whole numbers are written without ".0", like the other apps do. */
internal fun json(v: Double) = if (v == Math.rint(v) && abs(v) < 1e15) JsonPrimitive(v.toLong()) else JsonPrimitive(v)
internal fun json(v: DoubleArray) = JsonArray(v.map(::json))
internal fun json(v: IntArray) = JsonArray(v.map { JsonPrimitive(it) })
internal fun json(v: Vec3) = JsonArray(listOf(json(v.x), json(v.y), json(v.z)))
internal fun json(vararg entries: Pair<String, JsonElement?>) =
    JsonObject(entries.mapNotNull { (k, v) -> v?.let { k to it } }.toMap())

/** Replaces or adds entries, leaving the others and their order alone. Null values are left out. */
internal fun JsonObject.with(vararg entries: Pair<String, JsonElement?>) = JsonObject(this + json(*entries))

/** The parser lets words without quotes through and accepts any depth; this finds both. Null when all is well. */
internal fun syntaxProblem(e: JsonElement, depth: Int = 0): String? = when (e) {
    is JsonObject -> if (depth >= MAX_DEPTH) TOO_DEEP else e.values.firstNotNullOfOrNull { syntaxProblem(it, depth + 1) }
    is JsonArray -> if (depth >= MAX_DEPTH) TOO_DEEP else e.firstNotNullOfOrNull { syntaxProblem(it, depth + 1) }
    is JsonPrimitive ->
        if (e.isString || e is JsonNull || boolean(e) != null || isJsonNumber(e.content)) null
        else "it has the word ${show(e)} where a value should be"
}

private const val MAX_DEPTH = 200
private const val TOO_DEEP = "its lists are nested too deeply"

/** Short text for a bad value, safe to put in a message. */
internal fun show(e: JsonElement?): String = when (e) {
    null -> "missing"
    is JsonObject -> "an object"
    is JsonArray -> "a list"
    is JsonPrimitive -> e.toString().let { if (it.length > 40) it.take(37) + "..." else it }
}

private fun isJsonNumber(s: String): Boolean {
    var i = 0
    fun digits(): Int {
        val from = i
        while (i < s.length && s[i] in '0'..'9') i++
        return i - from
    }
    if (i < s.length && s[i] == '-') i++
    val first = i
    val whole = digits()
    if (whole == 0 || (whole > 1 && s[first] == '0')) return false
    if (i < s.length && s[i] == '.') {
        i++
        if (digits() == 0) return false
    }
    if (i < s.length && (s[i] == 'e' || s[i] == 'E')) {
        i++
        if (i < s.length && (s[i] == '+' || s[i] == '-')) i++
        if (digits() == 0) return false
    }
    return i == s.length
}
