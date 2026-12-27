package bar.verdantbloom.mesh

import android.app.KeyguardManager
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Color
import android.net.Uri
import android.os.Build
import android.provider.Settings
import android.security.NetworkSecurityPolicy
import android.util.Base64
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsOff
import androidx.compose.ui.test.assertIsOn
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.junit4.v2.createEmptyComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextInput
import androidx.lifecycle.ViewModelProvider
import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import bar.verdantbloom.mesh.feedback.Outbox
import bar.verdantbloom.mesh.feedback.Report
import java.io.File
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.int
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeFalse
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/** Uses the form on the real screen. Reports go to [StandInServer], never to the real service. */
@RunWith(AndroidJUnit4::class)
class FeedbackScreenTest {
    @get:Rule val compose = createEmptyComposeRule()
    private val instrumentation = InstrumentationRegistry.getInstrumentation()
    private val context = instrumentation.targetContext
    private val queue = File(context.cacheDir, "feedback-test")
    private lateinit var server: StandInServer
    private var scenario: ActivityScenario<MainActivity>? = null
    private lateinit var model: EditorViewModel

    @Before fun start() {
        assumeFalse("the device is locked", context.getSystemService(KeyguardManager::class.java).isKeyguardLocked)
        queue.deleteRecursively()
        serve()
        launch()
    }

    @After fun stop() {
        scenario?.close()
        if (::server.isInitialized) server.close()
        FeedbackViewModel.outboxForTests = null
        queue.deleteRecursively()
    }

    private fun serve() {
        server = StandInServer()
        FeedbackViewModel.outboxForTests = Outbox(queue, server.sender)
    }

    private fun launch() {
        scenario = ActivityScenario.launch(MainActivity::class.java).onActivity {
            model = ViewModelProvider(it)[EditorViewModel::class.java]
        }
        compose.waitUntil(10_000) { !model.ui.value.busy }
        compose.runOnUiThread { model.newDocument() }
        compose.waitUntil(10_000) { model.ui.value.run { display?.state == editor && model.fitted === fit } }
        compose.waitForIdle()
        Thread.sleep(500) // the 3D view draws on a thread of its own
    }

    private fun waiting() = queue.listFiles().orEmpty().size
    private fun press(text: String) = compose.onNodeWithText(text).performClick()
    private fun shows(text: String) = compose.waitUntil(15_000) { compose.onAllNodesWithText(text).fetchSemanticsNodes().isNotEmpty() }

    private fun openForm() {
        press("Menu")
        press("Feedback")
        shows("Tell us what you think")
    }

    private fun type(text: String) = compose.onNode(hasSetTextAction()).performTextInput(text)

    private fun screenshot(name: String) {
        compose.waitForIdle()
        Thread.sleep(300)
        File(context.cacheDir, "$name.png").outputStream().use {
            instrumentation.uiAutomation.takeScreenshot().compress(Bitmap.CompressFormat.PNG, 100, it)
        }
    }

    private fun JsonObject.text(key: String) = getValue(key).jsonPrimitive.content

    /** The colour of selected faces, with much more red than blue. */
    private fun isBody(p: Int) = Color.red(p) - Color.blue(p) > 40 && Color.green(p) > 40

    private fun picture(): Bitmap {
        val image = server.requests.last().json.text("image")
        assertTrue(image.startsWith("data:image/jpeg;base64,"))
        val jpeg = Base64.decode(image.substringAfter(','), Base64.DEFAULT)
        assertTrue("${jpeg.size} bytes", jpeg.size <= Report.MAX_IMAGE_BYTES)
        File(context.cacheDir, "feedback-picture.jpg").writeBytes(jpeg)
        return BitmapFactory.decodeByteArray(jpeg, 0, jpeg.size)
    }

    @Test fun sendsWordsChipAndAPictureWithTheSolid() {
        press("Edit")
        press("All")
        compose.waitUntil(10_000) { model.ui.value.run { display?.state == editor && editor.selection.items.size == 6 } }
        Thread.sleep(500)
        openForm()
        type("The hole is off centre")
        press("Bug")
        compose.onNodeWithText("Include a picture of the screen").assertIsOn()
        compose.onNodeWithContentDescription("The picture that will be sent").performScrollTo().assertIsDisplayed()
        compose.onNodeWithText("Your message and picture will be public on GitHub. Leave out anything private.").assertIsDisplayed()
        screenshot("feedback-form")
        assertEquals("nothing goes before Send", 0, server.requests.size)
        assertEquals(0, waiting())
        press("Send")
        shows("Thank you! Sent.")
        screenshot("feedback-sent")
        press("Close")

        val request = server.requests.single()
        assertEquals("POST /api/feedback HTTP/1.1", request.line)
        assertEquals("application/json", request.headers["content-type"])
        assertEquals(FEEDBACK_ORIGIN, request.headers["origin"])
        assertEquals("test-agent", request.headers["user-agent"])
        val json = request.json
        assertEquals(
            setOf("app", "id", "text", "chip", "title", "version", "viewport", "userAgent", "time", "state", "image"), json.keys,
        )
        assertEquals(listOf(FEEDBACK_APP, "The hole is off centre", "bug", "pocketmesh"), listOf("app", "text", "chip", "title").map { json.text(it) })
        assertEquals("Android ${Build.VERSION.RELEASE}; ${Build.MANUFACTURER} ${Build.MODEL}", json.text("userAgent"))
        val state = json.getValue("state").jsonObject
        assertEquals(setOf("objects", "vertices", "edges", "faces", "editing", "selected", "tool"), state.keys)
        assertEquals(listOf(1, 8, 12, 6, 6), listOf("objects", "vertices", "edges", "faces", "selected").map { state.getValue(it).jsonPrimitive.int })

        val words = JsonObject(json - "image").toString()
        assertFalse("no object name", model.ui.value.editor.activeObject!!.label in words)
        assertFalse("no device identifier", Settings.Secure.getString(context.contentResolver, Settings.Secure.ANDROID_ID) in words)

        val picture = picture()
        val w = picture.width
        val h = picture.height
        val middle = IntArray(w * (h / 2)).also { picture.getPixels(it, 0, w, 0, h / 4, w, h / 2) }
        assertTrue("the solid is in the picture", middle.count(::isBody) > middle.size / 20)
        assertTrue("with its shades", middle.filter(::isBody).map { Color.red(it) / 8 }.groupBy { it }.count { it.value.size > middle.size / 200 } >= 3)
        assertTrue("the toolbar is in the picture", (h * 3 / 4 until h).any { y -> (0 until w).map { picture.getPixel(it, y) }.distinct().size > 20 })
    }

    @Test fun theObjectNameIsPaintedOver() {
        openForm()
        press("Bug")
        press("Send")
        shows("Thank you! Sent.")
        val picture = picture()
        val w = picture.width
        val h = picture.height
        val top = IntArray(w * (h / 4)).also { picture.getPixels(it, 0, w, 0, 0, w, h / 4) }
        val grey = top.count { p -> listOf(Color.red(p), Color.green(p), Color.blue(p)).all { it in 130..142 } }
        assertTrue("$grey grey pixels", grey > w * h / 2000)
    }

    @Test fun withoutTheTickNoPictureGoes() {
        openForm()
        press("Slow")
        compose.onNodeWithText("Include a picture of the screen").performScrollTo().performClick()
        compose.onNodeWithText("Include a picture of the screen").assertIsOff()
        compose.onNodeWithContentDescription("The picture that will be sent").assertDoesNotExist()
        screenshot("feedback-no-picture")
        press("Send")
        shows("Thank you! Sent.")
        val body = server.requests.single()
        assertFalse("image" in body.json)
        assertFalse("data:" in body.body.decodeToString())
        assertEquals("slow", body.json.text("chip"))
    }

    @Test fun cancelSendsNothing() {
        openForm()
        type("Never mind")
        press("Cancel")
        compose.onNodeWithText("Tell us what you think").assertDoesNotExist()
        openForm()
        compose.onNodeWithText("Never mind").assertDoesNotExist()
        press("Send")
        shows("Please type a few words, or tap one of the buttons above.")
        scenario!!.close()
        launch()
        Thread.sleep(1_000)
        assertEquals(0, server.requests.size)
        assertEquals(0, waiting())
    }

    @Test fun turningThePhoneKeepsTheForm() {
        openForm()
        type("Half a thought")
        scenario!!.recreate()
        shows("Half a thought")
        assertEquals(0, server.requests.size)
    }

    @Test fun withoutAConnectionItIsSavedAndSentWhenTheAppIsNextOpened() {
        server.close()
        openForm()
        type("Written in a tunnel")
        press("Send")
        shows("Thank you! Saved.")
        compose.onNodeWithText("It could not be sent right now. It is saved on this phone and will be sent when you next open the app.").assertIsDisplayed()
        screenshot("feedback-saved")
        assertEquals(0, server.requests.size)
        val saved = queue.listFiles()!!.single().readBytes()
        scenario!!.close()

        serve()
        launch()
        compose.waitUntil(15_000) { server.requests.size == 1 && waiting() == 0 }
        assertTrue("the same report, with the same id", saved.contentEquals(server.requests.single().body))
    }

    @Test fun aRefusedReportStaysInTheForm() {
        server.code = 400
        openForm()
        type("Hello")
        press("Send")
        shows("The feedback service did not accept this, so it was not sent.")
        compose.onNodeWithText("Hello").assertIsDisplayed()
        assertEquals(0, waiting())
    }

    @Test fun theErrorOnScreenGoesWithoutNames() {
        val broken = File(context.cacheDir, "broken.pmesh")
        broken.writeText(model.ui.value.editor.document.write().replace("\"parent\":null", "\"parent\":\"secret-lid\""))
        compose.runOnUiThread { model.openFile(Uri.fromFile(broken)) }
        compose.waitUntil(10_000) { "secret-lid" in model.ui.value.error.orEmpty() }
        openForm()
        press("Confusing")
        press("Send")
        shows("Thank you! Sent.")
        assertEquals("Object \"…\", which is not an earlier object", server.requests.single().json.getValue("state").jsonObject.text("error"))
        press("Close")

        compose.runOnUiThread { model.openFile(Uri.fromFile(File(context.cacheDir, "secret-part.pmesh"))) }
        compose.waitUntil(10_000) { model.ui.value.run { !busy && "secret-part" in error.orEmpty() } }
        openForm()
        press("Confusing")
        press("Send")
        shows("Thank you! Sent.")
        val body = server.requests.last().json
        assertEquals("The file could not be read: FileNotFoundException", body.getValue("state").jsonObject.text("error"))
        assertFalse("secret" in JsonObject(body - "image").toString())
    }

    @Test fun onlyEncryptedInternetAccess() {
        val info = context.packageManager.getPackageInfo(context.packageName, PackageManager.GET_PERMISSIONS)
        val own = context.packageName + ".DYNAMIC_RECEIVER_NOT_EXPORTED_PERMISSION" // AndroidX guards its own messages with it
        assertEquals(listOf("android.permission.INTERNET"), info.requestedPermissions.orEmpty().toList() - own)
        assertFalse(NetworkSecurityPolicy.getInstance().isCleartextTrafficPermitted)
        assertFalse(NetworkSecurityPolicy.getInstance().isCleartextTrafficPermitted(FEEDBACK_ORIGIN.substringAfter("//")))
    }
}
