package bar.verdantbloom.mesh.feedback

import java.security.SecureRandom
import java.util.Base64
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put

/** One message from the user. It becomes a public GitHub issue, so it holds nothing the form does not mention. */
class Report(
    val app: String,
    val text: String,
    /** One of the form's chips, or empty. */
    val chip: String,
    val title: String,
    val version: String,
    val viewport: String,
    val userAgent: String,
    /** ISO 8601, UTC. */
    val time: String,
    val state: JsonObject,
    /** A JPEG, or null when the user wants no picture. */
    val image: ByteArray?,
    /** Stays the same when sending is repeated, so that the service can drop repeats. */
    val id: String = newId(),
) {
    fun toJson(): String = buildJsonObject {
        put("app", app)
        put("id", id)
        put("text", text.trim().take(MAX_TEXT))
        put("chip", chip)
        put("title", title)
        put("version", version)
        put("viewport", viewport)
        put("userAgent", userAgent)
        put("time", time)
        put("state", state)
        if (image != null) put("image", "data:image/jpeg;base64," + Base64.getEncoder().encodeToString(image))
    }.toString()

    companion object {
        const val MAX_TEXT = 4000

        /** The service takes 2 MB in all, and base64 adds a third. */
        const val MAX_IMAGE_BYTES = 780 * 1024

        fun newId(): String =
            ByteArray(8).also(SecureRandom()::nextBytes).joinToString("") { "%02x".format(it.toInt() and 0xFF) }
    }
}

private val QUOTED = Regex("\"(?:\\\\.|[^\"\\\\])*(?:\"|$)")
private val BRACKETS = Regex("[\\[{].*", RegexOption.DOT_MATCHES_ALL)

/**
 * Takes the names out of an error message. Messages put names from the document in quotes; only quoted words in
 * [known], the words of the file format itself, are kept. A name can hold quotes of its own, so everything from the
 * first name to the last is replaced.
 */
fun withoutNames(message: String, known: Set<String>): String {
    val names = QUOTED.findAll(message).filter { it.value.length < 2 || it.value.drop(1).dropLast(1) !in known }.toList()
    val text = if (names.isEmpty()) message else message.replaceRange(names.first().range.first, names.last().range.last + 1, "\"…\"")
    return text.replace(BRACKETS, "…").take(300)
}
