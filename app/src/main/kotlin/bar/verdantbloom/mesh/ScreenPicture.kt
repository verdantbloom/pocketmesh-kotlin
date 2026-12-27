package bar.verdantbloom.mesh

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.RectF
import android.os.Handler
import android.os.Looper
import android.view.PixelCopy
import android.view.SurfaceView
import android.view.View
import android.view.ViewGroup
import android.view.Window
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.layout.boundsInWindow
import androidx.compose.ui.layout.onGloballyPositioned
import bar.verdantbloom.mesh.feedback.Report
import java.io.ByteArrayOutputStream
import kotlin.coroutines.resume
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull

/** What to paint over in the picture. Main thread only. */
private val hiddenAreas = HashMap<Any, Rect>()

/** Paints over this element in the feedback picture, for names and messages that may be private. */
@Composable
fun Modifier.hiddenInPicture(): Modifier {
    val key = remember { Any() }
    DisposableEffect(key) { onDispose { hiddenAreas.remove(key) } }
    return onGloballyPositioned { hiddenAreas[key] = it.boundsInWindow() }
}

class ScreenPicture(val bitmap: Bitmap, val jpeg: ByteArray)

/** A picture of this window only: no other app, no system bars, no menus. Null if it cannot be taken. */
suspend fun takePicture(window: Window): ScreenPicture? {
    val root = window.decorView
    if (root.width == 0 || root.height == 0) return null
    val scale = minOf(1f, MAX_WIDTH / minOf(root.width, root.height))
    val areas = hiddenAreas.values.toList()
    fun scaled(size: Int) = (size * scale).toInt().coerceAtLeast(1)

    val picture = Bitmap.createBitmap(scaled(root.width), scaled(root.height), Bitmap.Config.ARGB_8888)
    val canvas = Canvas(picture)
    canvas.drawColor(Color.BLACK)
    // The 3D view has a surface of its own behind the window, which has a hole in its place.
    for (view in surfaceViews(root)) {
        val part = Bitmap.createBitmap(scaled(view.width), scaled(view.height), Bitmap.Config.ARGB_8888)
        if (!copied { listener, handler -> PixelCopy.request(view, part, listener, handler) }) return null
        val at = IntArray(2).also(view::getLocationInWindow)
        canvas.drawBitmap(part, at[0] * scale, at[1] * scale, null)
    }
    val rest = Bitmap.createBitmap(picture.width, picture.height, Bitmap.Config.ARGB_8888)
    if (!copied { listener, handler -> PixelCopy.request(window, rest, listener, handler) }) return null
    canvas.drawBitmap(rest, 0f, 0f, null)
    val paint = Paint().apply { color = Color.GRAY }
    for (r in areas) canvas.drawRect(RectF(r.left * scale, r.top * scale, r.right * scale, r.bottom * scale), paint)

    val jpeg = withContext(Dispatchers.Default) {
        listOf(85, 65, 45, 25).firstNotNullOfOrNull { quality ->
            val out = ByteArrayOutputStream()
            picture.compress(Bitmap.CompressFormat.JPEG, quality, out)
            out.toByteArray().takeIf { it.size <= Report.MAX_IMAGE_BYTES }
        }
    }
    return jpeg?.let { ScreenPicture(picture, it) }
}

private const val MAX_WIDTH = 1080f

private fun surfaceViews(view: View): List<SurfaceView> = when {
    !view.isShown || view.width == 0 || view.height == 0 -> emptyList()
    view is SurfaceView -> listOf(view)
    view is ViewGroup -> (0 until view.childCount).flatMap { surfaceViews(view.getChildAt(it)) }
    else -> emptyList()
}

private suspend fun copied(request: (PixelCopy.OnPixelCopyFinishedListener, Handler) -> Unit): Boolean =
    withTimeoutOrNull(3_000) {
        suspendCancellableCoroutine { done ->
            try {
                request({ result -> if (done.isActive) done.resume(result == PixelCopy.SUCCESS) }, Handler(Looper.getMainLooper()))
            } catch (_: IllegalArgumentException) {
                done.resume(false) // the surface is gone, or not there yet
            }
        }
    } ?: false
