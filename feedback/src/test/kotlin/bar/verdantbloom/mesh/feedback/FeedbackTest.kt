package bar.verdantbloom.mesh.feedback

import com.sun.net.httpserver.HttpServer
import java.io.File
import java.net.InetAddress
import java.net.InetSocketAddress
import java.util.Base64
import java.util.concurrent.CopyOnWriteArrayList
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotEquals
import kotlin.test.assertTrue
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.junit.Rule
import org.junit.rules.TemporaryFolder

/** Talks to a server on this machine, never to the real service. */
class FeedbackTest {
    private class Request(val method: String, val path: String, val headers: Map<String, String?>, val body: ByteArray) {
        val json get() = Json.parseToJsonElement(body.decodeToString()).jsonObject
        val id get() = json.getValue("id").jsonPrimitive.content
    }

    @get:Rule val folder = TemporaryFolder()
    private val requests = CopyOnWriteArrayList<Request>()
    @Volatile private var code = 200
    private lateinit var server: HttpServer
    private lateinit var dir: File

    @BeforeTest fun start() {
        dir = File(folder.root, "feedback")
        server = HttpServer.create(InetSocketAddress(InetAddress.getLoopbackAddress(), 0), 0)
        server.createContext("/") { x ->
            val headers = listOf("Content-Type", "Origin", "User-Agent", "Content-Length").associateWith { x.requestHeaders.getFirst(it) }
            requests += Request(x.requestMethod, x.requestURI.path, headers, x.requestBody.readBytes())
            if (code in 300..399) x.responseHeaders.add("Location", "/elsewhere")
            x.sendResponseHeaders(code, -1)
            x.close()
        }
        server.start()
    }

    @AfterTest fun stop() = server.stop(0)

    private fun sender() = Sender("http://127.0.0.1:${server.address.port}/api/feedback", ORIGIN, "test-agent")
    private fun outbox(maxReports: Int = 10, maxBytes: Long = 4L shl 20) = Outbox(dir, sender(), maxReports, maxBytes)

    private fun report(text: String = "Hello", image: ByteArray? = null) = Report(
        app = "test-app", text = text, chip = "bug", title = "test", version = "1", viewport = "411x914 @2.6",
        userAgent = "Android 16; Phone", time = "2026-01-01T00:00:00Z", state = JsonObject(mapOf("triangles" to JsonPrimitive(12))), image = image,
    )

    @Test fun payloadHasExactlyTheAgreedFields() {
        val picture = byteArrayOf(-1, -40, -1, 0, 1, 2)
        val json = Json.parseToJsonElement(report("  Grüße \"x\"\n\uD83D\uDE00 ", picture).toJson()).jsonObject
        assertEquals(
            setOf("app", "id", "text", "chip", "title", "version", "viewport", "userAgent", "time", "state", "image"), json.keys,
        )
        assertEquals("Grüße \"x\"\n\uD83D\uDE00", json.getValue("text").jsonPrimitive.content)
        assertTrue(Regex("[0-9a-f]{16}").matches(json.getValue("id").jsonPrimitive.content))
        val image = json.getValue("image").jsonPrimitive.content
        assertTrue(image.startsWith("data:image/jpeg;base64,"))
        assertContentEquals(picture, Base64.getDecoder().decode(image.substringAfter(',')))
    }

    @Test fun noPictureMeansNoImageField() = assertFalse("image" in report().toJson())

    @Test fun textIsCutAndTheLargestReportFitsTheService() {
        val json = report("\u20AC".repeat(5000), ByteArray(Report.MAX_IMAGE_BYTES)).toJson()
        assertEquals(4000, Json.parseToJsonElement(json).jsonObject.getValue("text").jsonPrimitive.content.length)
        assertTrue(json.toByteArray().size < 2 * 1024 * 1024)
    }

    @Test fun idsDiffer() = assertNotEquals(Report.newId(), Report.newId())

    @Test fun namesAreTakenOutOfErrors() {
        val known = setOf("y", "input")
        fun check(expected: String, message: String) = assertEquals(expected, withoutNames(message, known))
        check("Feature \"…\" needs \"y\" to be greater than 0, but it is 0", "Feature \"lid\" needs \"y\" to be greater than 0, but it is 0")
        check("Feature \"…\", which is not an earlier feature", "Feature \"a\" uses the input \"b\", which is not an earlier feature")
        check("This file is not valid JSON", "This file is not valid JSON")
        // Names with quotes in them, and values that were cut off.
        check("\"…\" is too large", "\"My \"secret\" part\" is too large")
        check("\"…\" is too large", "\"My \"y\" part\" is too large")
        check("Version \"…\"", "Version \"a\\\"secret")
        check("Version \"…\"", "Version \"a \" secret\" is odd")
        check("needs \"y\" to be a number, not …", "needs \"y\" to be a number, not [1,2,3]")
    }

    @Test fun answers() {
        assertEquals(Answer.SENT, Sender.answerFor(200))
        for (c in listOf(400, 413)) assertEquals(Answer.REFUSED, Sender.answerFor(c))
        for (c in listOf(301, 403, 404, 429, 500, 502, 503)) assertEquals(Answer.LATER, Sender.answerFor(c))
    }

    @Test fun sendsOnceWithTheRightHeadersAndKeepsNothing() {
        val report = report()
        val outbox = outbox()
        assertEquals(Outcome.SENT, outbox.send(report))
        val r = requests.single()
        assertEquals("POST /api/feedback", "${r.method} ${r.path}")
        assertEquals(listOf("application/json", ORIGIN, "test-agent", "${r.body.size}"), r.headers.values.toList())
        assertEquals(report.toJson(), r.body.decodeToString())
        assertEquals(emptyList(), outbox.waiting())
    }

    @Test fun aRefusedReportIsNotKept() {
        for (c in listOf(400, 413)) {
            code = c
            val outbox = outbox()
            assertEquals(Outcome.REFUSED, outbox.send(report()))
            assertEquals(emptyList(), outbox.waiting())
        }
    }

    @Test fun aBusyServiceMeansLaterWithTheSameId() {
        for (c in listOf(429, 503)) {
            requests.clear()
            code = c
            assertEquals(Outcome.WAITING, outbox().send(report()))
            assertEquals(1, outbox().waiting().size)
            code = 200
            outbox().flush() // a new Outbox, as after a restart
            assertEquals(2, requests.size)
            assertContentEquals(requests[0].body, requests[1].body)
            assertEquals(emptyList(), outbox().waiting())
        }
    }

    @Test fun redirectsAreNotFollowed() {
        code = 307
        assertEquals(Outcome.WAITING, outbox().send(report()))
        assertEquals(1, requests.size)
    }

    @Test fun noConnectionKeepsReportsInOrder() {
        val port = server.address.port
        server.stop(0)
        val offline = Outbox(dir, Sender("http://127.0.0.1:$port/", ORIGIN, "test-agent"))
        val reports = List(3) { report("$it").also { r -> assertEquals(Outcome.WAITING, offline.send(r)); Thread.sleep(3) } }
        start()
        outbox().flush()
        assertEquals(reports.map { it.id }, requests.map { it.id })
        assertEquals(emptyList(), outbox().waiting())
    }

    @Test fun flushStopsAtTheFirstThatDoesNotGo() {
        code = 503
        repeat(3) { outbox().send(report()) }
        requests.clear()
        outbox().flush()
        assertEquals(1, requests.size)
        assertEquals(3, outbox().waiting().size)
    }

    @Test fun flushDropsWhatIsRefusedAndGoesOn() {
        code = 503
        repeat(2) { outbox().send(report()) }
        requests.clear()
        code = 400
        outbox().flush()
        assertEquals(2, requests.size)
        assertEquals(emptyList(), outbox().waiting())
    }

    @Test fun theQueueIsBounded() {
        code = 503
        val outbox = outbox(maxReports = 3)
        val reports = List(5) { report("$it").also(outbox::send).also { Thread.sleep(3) } }
        assertEquals(reports.takeLast(3).map { it.id }, outbox.waiting().map { it.name.substringAfter('-').removeSuffix(".json") })
    }

    @Test fun oldPicturesGoBeforeWords() {
        code = 503
        val outbox = outbox(maxBytes = 32_000)
        repeat(3) {
            outbox.send(report("$it", ByteArray(9000)))
            Thread.sleep(3)
        }
        val kept = outbox.waiting().map { Json.parseToJsonElement(it.readText()).jsonObject }
        assertEquals(listOf("0", "1", "2"), kept.map { it.getValue("text").jsonPrimitive.content })
        assertEquals(listOf(false, true, true), kept.map { "image" in it })
        assertTrue(outbox.waiting().sumOf { it.length() } <= 32_000)
    }

    @Test fun withoutRoomToSaveItStillTriesToSend() {
        dir.writeText("a file where the folder should be")
        assertEquals(Outcome.SENT, outbox().send(report()))
        code = 503
        assertEquals(Outcome.LOST, outbox().send(report()))
    }

    private companion object {
        const val ORIGIN = "https://app.example"
    }
}
