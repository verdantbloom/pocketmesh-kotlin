package bar.verdantbloom.mesh

import android.app.ActivityManager
import android.app.Application
import android.net.Uri
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import bar.verdantbloom.mesh.core.Bounds
import bar.verdantbloom.mesh.core.Constraint
import bar.verdantbloom.mesh.core.Display
import bar.verdantbloom.mesh.core.Document
import bar.verdantbloom.mesh.core.DocumentReader
import bar.verdantbloom.mesh.core.EditException
import bar.verdantbloom.mesh.core.Editor
import bar.verdantbloom.mesh.core.EditorState
import bar.verdantbloom.mesh.core.MeshException
import bar.verdantbloom.mesh.core.OrbitCamera
import bar.verdantbloom.mesh.core.Picker
import bar.verdantbloom.mesh.core.SelectMode
import bar.verdantbloom.mesh.core.Vec3
import bar.verdantbloom.mesh.core.boundsOf
import bar.verdantbloom.mesh.core.toGlb
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.IOException
import java.io.InputStream
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

enum class Tool { ORBIT, MOVE, EXTRUDE }

data class UiState(
    val editor: EditorState,
    val canUndo: Boolean = false,
    val canRedo: Boolean = false,
    val tool: Tool = Tool.ORBIT,
    val constraint: Constraint = Constraint.NORMAL,
    /** Taps add to the selection instead of replacing it. */
    val add: Boolean = false,
    /** Follows [editor] with a short delay. */
    val display: Display? = null,
    /** How far the drag in progress has moved things. */
    val moved: Vec3? = null,
    /** What the view should show, wrapped so that asking twice counts twice. */
    val fit: Fit? = null,
    val busy: Boolean = true,
    val error: String? = null,
    /** For feedback: [error] without what the system said about a file, which can hold its name. */
    val errorToReport: String? = null,
    val notice: String? = null,
) {
    class Fit(val bounds: Bounds)

    /** Objects have no normal to follow. */
    val usedConstraint get() = if (!editor.editing && constraint == Constraint.NORMAL) Constraint.FREE else constraint
}

/**
 * The editor belongs to the main thread. Building what is drawn, picking and files run on [worker], one at a
 * time, on immutable states.
 */
class EditorViewModel(app: Application) : AndroidViewModel(app), TouchTarget {
    private val historyBytes = app.getSystemService(ActivityManager::class.java).memoryClass * (1L shl 20) / 4
    private var editor = Editor(maxHistoryBytes = historyBytes)
    private var drag: Editor.Drag? = null
    private val _ui = MutableStateFlow(UiState(editor.state))
    val ui: StateFlow<UiState> = _ui

    override var camera = OrbitCamera()

    /** The last request the view has answered, so that turning the phone does not reset the view. */
    var fitted: UiState.Fit? = null

    private val worker = Dispatchers.Default.limitedParallelism(1)
    private val shown = MutableStateFlow<EditorState?>(null)

    /** Only touched on [worker]. */
    private var display: Display? = null

    /** The document in progress. It is read again when the app starts. */
    private val autosave = File(app.filesDir, "current.pmesh")
    private var saved: Document? = null
    private var saving: Job? = null

    init {
        viewModelScope.launch {
            // While one state is being built, newer ones replace each other and only the last is built next.
            shown.collect { state -> if (state != null) guarded { withContext(worker) { displayOf(state) }.let(::show) } }
        }
        viewModelScope.launch {
            var problem: String? = null
            var toReport: String? = null
            val document = withContext(worker) {
                try {
                    if (autosave.exists()) DocumentReader.read(autosave.readText()) else null
                } catch (e: Exception) {
                    // Kept aside, so that the next autosave does not overwrite it.
                    autosave.renameTo(File(autosave.path + ".unreadable"))
                    problem = text(R.string.last_work_lost, e.message.orEmpty())
                    toReport = if (e is MeshException) problem else text(R.string.last_work_lost, e.javaClass.simpleName)
                    null
                }
            }
            if (document != null) editor = Editor(document, historyBytes)
            saved = document
            _ui.update { it.copy(busy = false, error = problem, errorToReport = toReport) }
            refresh()
            fitAll()
        }
    }

    private fun displayOf(state: EditorState): Display =
        display?.takeIf { it.state == state } ?: Display.of(state, display).also { display = it }

    private fun show(d: Display) = _ui.update {
        val new = d.issues.filter { issue -> issue !in it.display?.issues.orEmpty() }
        it.copy(display = d, notice = if (new.isEmpty()) it.notice else d.issues.joinToString("\n"))
    }

    /** Publishes the editor's state after any change. */
    private fun refresh() {
        val state = editor.state
        _ui.update {
            it.copy(
                editor = state, canUndo = editor.canUndo, canRedo = editor.canRedo, moved = drag?.delta,
                tool = if (it.tool == Tool.EXTRUDE && !state.editing) Tool.ORBIT else it.tool,
            )
        }
        shown.value = state
        if (drag == null && state.document !== saved) {
            saving?.cancel()
            saving = viewModelScope.launch {
                delay(300)
                saveNow()
            }
        }
    }

    /** Writes a new file first, so that a crash in between cannot damage the old one. */
    fun saveNow() {
        val document = editor.state.document
        if (_ui.value.busy || drag != null || document === saved) return
        saved = document
        viewModelScope.launch {
            guarded {
                withContext(worker) {
                    val next = File(autosave.path + ".new")
                    next.writeText(document.write())
                    if (!next.renameTo(autosave)) throw IOException("no access")
                }
            }
        }
    }

    private inline fun change(block: Editor.() -> Unit) {
        if (_ui.value.busy) return
        try {
            editor.block()
        } catch (e: EditException) {
            notice(e.message)
        }
        refresh()
    }

    fun setEditing(on: Boolean) = change { setEditing(on) }
    fun setSelectMode(mode: SelectMode) = change { setSelectMode(mode) }
    fun selectAll(on: Boolean) = change { selectAll(on) }
    fun undo() = change { undo() }
    fun redo() = change { redo() }
    fun setTool(tool: Tool) = _ui.update { it.copy(tool = tool) }
    fun setConstraint(constraint: Constraint) = _ui.update { it.copy(constraint = constraint) }
    fun setAdd(on: Boolean) = _ui.update { it.copy(add = on) }
    fun dismiss() = _ui.update { it.copy(error = null, notice = null) }

    fun fitAll() {
        val state = editor.state
        viewModelScope.launch {
            guarded { withContext(worker) { displayOf(state).bounds }?.let(::fit) }
        }
    }

    private fun fit(bounds: Bounds) = _ui.update { it.copy(fit = UiState.Fit(bounds)) }

    override fun tap(x: Float, y: Float, width: Int, height: Int) {
        if (_ui.value.busy || editor.busy) return
        val state = editor.state
        val camera = camera
        val radius = 24.0 * getApplication<Application>().resources.displayMetrics.density
        viewModelScope.launch {
            guarded {
                var element: Int? = null
                var objectId: String? = null
                withContext(worker) {
                    val picker = Picker(displayOf(state), camera, width, height)
                    if (state.editing) element = picker.element(x.toDouble(), y.toDouble(), state.selection.mode, radius)
                    else objectId = picker.face(x.toDouble(), y.toDouble())?.objectId
                }
                // Another tap may have changed the selection meanwhile, but the answer must still fit the mesh.
                val now = editor.state
                val same = now.document === state.document && now.objectId == state.objectId &&
                    now.editing == state.editing && now.selection.mode == state.selection.mode
                if (same && !editor.busy) change { if (state.editing) tapElement(element, _ui.value.add) else selectObject(objectId) }
            }
        }
    }

    override fun doubleTap() {
        val selected = editor.state.selectedPoints()
        if (!editor.state.editing || selected.isEmpty()) return fitAll()
        boundsOf(selected.flatMap { listOf(it.x, it.y, it.z) }.toDoubleArray())?.let(::fit)
    }

    override fun dragStart(): Boolean {
        val ui = _ui.value
        if (ui.tool == Tool.ORBIT || ui.busy || editor.busy) return false
        change { drag = if (ui.tool == Tool.MOVE) beginMove(ui.constraint) else beginExtrude(ui.constraint) }
        return drag != null
    }

    override fun drag(dx: Float, dy: Float, height: Int) {
        val d = drag ?: return
        change {
            try {
                d.update(d.axis?.let { camera.moveOnAxis(it, dx.toDouble(), dy.toDouble(), height) } ?: camera.moveInView(dx.toDouble(), dy.toDouble(), height))
            } catch (e: EditException) {
                drag = null
                d.cancel()
                throw e
            }
        }
    }

    override fun dragEnd(cancelled: Boolean) {
        val d = drag ?: return
        drag = null
        change { if (cancelled) d.cancel() else d.commit() }
    }

    override fun twoFingerTap() = undo()
    override fun threeFingerTap() = redo()

    fun newDocument() {
        change { open(Document.default()) }
        fitAll()
    }

    fun openFile(uri: Uri) = file(
        R.string.open_failed,
        work = {
            val stream = getApplication<Application>().contentResolver.openInputStream(uri) ?: throw IOException("no data")
            val bytes = stream.use { it.readUpTo(MAX_FILE + 1) }
            if (bytes.size > MAX_FILE) throw EditException(text(R.string.too_large))
            DocumentReader.read(bytes.decodeToString())
        },
        done = {
            change { open(it) }
            fitAll()
        },
    )

    fun saveFile(uri: Uri) {
        val document = editor.state.document
        file(R.string.write_failed, work = { write(uri, document.write().toByteArray()) }, done = { notice(text(R.string.saved)) })
    }

    fun exportGlb(uri: Uri) {
        val document = editor.state.document
        file(
            R.string.write_failed,
            work = { document.toGlb().also { write(uri, it.bytes) } },
            done = { notice((listOf(text(R.string.exported, it.triangles)) + it.issues).joinToString("\n")) },
        )
    }

    private fun write(uri: Uri, bytes: ByteArray) {
        val out = getApplication<Application>().contentResolver.openOutputStream(uri, "wt") ?: throw IOException("no access")
        out.use { it.write(bytes) }
    }

    /** Runs [work] away from the main thread, then [done] on it. [failure] is the text for a file that cannot be used. */
    private fun <T : Any> file(failure: Int, work: () -> T, done: (T) -> Unit) {
        if (_ui.value.busy || editor.busy) return
        _ui.update { it.copy(busy = true, error = null, notice = null) }
        viewModelScope.launch {
            var result: T? = null
            guarded(failure) { result = withContext(worker) { work() } }
            _ui.update { it.copy(busy = false) }
            result?.let(done)
        }
    }

    private inline fun guarded(failure: Int = R.string.write_failed, block: () -> Unit) {
        var toReport: String? = null
        val problem = try {
            block()
            return
        } catch (e: MeshException) {
            e.message
        } catch (e: EditException) {
            e.message
        } catch (e: IOException) {
            toReport = text(failure, e.javaClass.simpleName)
            text(failure, e.message.orEmpty())
        } catch (e: SecurityException) {
            toReport = text(failure, e.javaClass.simpleName)
            text(failure, e.message.orEmpty())
        } catch (e: OutOfMemoryError) {
            text(R.string.not_enough_memory)
        }
        _ui.update { it.copy(error = problem, errorToReport = toReport) }
    }

    private fun notice(message: String?) = _ui.update { it.copy(notice = message) }

    private fun text(id: Int, vararg args: Any) = getApplication<Application>().getString(id, *args)

    private companion object {
        const val MAX_FILE = 32 shl 20
    }
}

/** InputStream.readNBytes needs API 33. */
private fun InputStream.readUpTo(limit: Int): ByteArray {
    val out = ByteArrayOutputStream()
    val buffer = ByteArray(64 * 1024)
    while (out.size() < limit) {
        val n = read(buffer, 0, minOf(buffer.size, limit - out.size()))
        if (n < 0) break
        out.write(buffer, 0, n)
    }
    return out.toByteArray()
}
