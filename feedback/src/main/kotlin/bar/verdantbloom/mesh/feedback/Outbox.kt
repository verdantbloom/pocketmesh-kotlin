package bar.verdantbloom.mesh.feedback

import java.io.File
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL
import java.util.concurrent.locks.ReentrantLock
import kotlin.concurrent.withLock
import kotlinx.serialization.SerializationException
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.jsonObject

enum class Answer {
    SENT,

    /** Repeating the same report would be pointless. */
    REFUSED,

    /** No connection, or the service is busy. */
    LATER,
}

/** Posts reports to [endpoint]. [open] is replaced in tests only. */
class Sender(
    private val endpoint: String,
    private val origin: String,
    private val userAgent: String,
    private val open: (URL) -> HttpURLConnection = { it.openConnection() as HttpURLConnection },
) {
    fun post(json: ByteArray): Answer {
        var connection: HttpURLConnection? = null
        return try {
            connection = open(URL(endpoint))
            connection.requestMethod = "POST"
            connection.connectTimeout = 10_000
            connection.readTimeout = 25_000
            connection.instanceFollowRedirects = false
            connection.useCaches = false
            connection.doOutput = true
            connection.setRequestProperty("Content-Type", "application/json")
            connection.setRequestProperty("Origin", origin)
            // The platform's own value names the exact system build.
            connection.setRequestProperty("User-Agent", userAgent)
            connection.setFixedLengthStreamingMode(json.size)
            connection.outputStream.use { it.write(json) }
            answerFor(connection.responseCode)
        } catch (_: IOException) {
            Answer.LATER
        } catch (_: SecurityException) {
            // Some phones let the user take network access away from an app.
            Answer.LATER
        } finally {
            connection?.disconnect()
        }
    }

    companion object {
        fun answerFor(code: Int): Answer = when (code) {
            200 -> Answer.SENT
            400, 413 -> Answer.REFUSED
            else -> Answer.LATER
        }
    }
}

enum class Outcome { SENT, REFUSED, WAITING, LOST }

/**
 * Reports on their way out, one file each in [dir]. A report is written there before it is sent, so closing the app
 * in between does not lose it. When there is too much, the oldest pictures go first and then the oldest reports.
 */
class Outbox(
    private val dir: File,
    private val sender: Sender,
    private val maxReports: Int = 10,
    private val maxBytes: Long = 4L shl 20,
) {
    /** Fair and held for one report at a time, so that a new report does not wait for all the old ones. */
    private val lock = ReentrantLock(true)

    /** Takes as long as the network does. */
    fun send(report: Report): Outcome = lock.withLock {
        val json = report.toJson().toByteArray()
        val file = try {
            store(File(dir, "%013d-%s.json".format(System.currentTimeMillis(), report.id)), json)
        } catch (_: IOException) {
            null
        }
        when (sender.post(json)) {
            Answer.SENT -> Outcome.SENT.also { file?.delete() }
            Answer.REFUSED -> Outcome.REFUSED.also { file?.delete() }
            Answer.LATER -> if (file == null) Outcome.LOST else Outcome.WAITING.also { trim() }
        }
    }

    /** Sends what is waiting, oldest first, until something does not go. */
    fun flush() {
        for (file in waiting()) {
            val answer = lock.withLock {
                val json = try {
                    file.readBytes()
                } catch (_: IOException) {
                    return@withLock null // sent or dropped meanwhile
                }
                sender.post(json).also { if (it != Answer.LATER) file.delete() }
            }
            if (answer == Answer.LATER) return
        }
    }

    /** File names start with the time, so this is oldest first. */
    fun waiting(): List<File> = dir.listFiles { f -> f.name.endsWith(".json") }.orEmpty().sortedBy { it.name }

    private fun store(file: File, json: ByteArray): File {
        dir.mkdirs()
        val part = File(dir, "part")
        part.writeBytes(json)
        if (!part.renameTo(file)) throw IOException("no access")
        return file
    }

    private fun trim() {
        waiting().dropLast(maxReports).forEach { it.delete() }
        for (file in waiting()) if (size() > maxBytes) dropPicture(file)
        for (file in waiting()) if (size() > maxBytes) file.delete()
    }

    private fun size() = waiting().sumOf { it.length() }

    private fun dropPicture(file: File) {
        try {
            val report = Json.parseToJsonElement(file.readText()).jsonObject
            if ("image" in report) store(file, JsonObject(report - "image").toString().toByteArray())
        } catch (_: IOException) {
            file.delete()
        } catch (_: SerializationException) {
            file.delete()
        } catch (_: IllegalArgumentException) {
            file.delete()
        }
    }
}
