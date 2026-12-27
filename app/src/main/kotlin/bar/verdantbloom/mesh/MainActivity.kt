package bar.verdantbloom.mesh

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.LocalActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts.CreateDocument
import androidx.activity.result.contract.ActivityResultContracts.OpenDocument
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.FilterChip
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.lifecycle.compose.LifecycleStartEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import bar.verdantbloom.mesh.core.Constraint
import bar.verdantbloom.mesh.core.SelectMode
import bar.verdantbloom.mesh.core.Vec3
import java.text.NumberFormat

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            val colors = if (isSystemInDarkTheme()) {
                darkColorScheme(primary = Color(0xFFF29A38), secondaryContainer = Color(0xFF6B4214), onSecondaryContainer = Color(0xFFFFDDB8))
            } else {
                lightColorScheme(primary = Color(0xFF8A5200), secondaryContainer = Color(0xFFFFDDB8), onSecondaryContainer = Color(0xFF2C1700))
            }
            MaterialTheme(colorScheme = colors) { EditorScreen() }
        }
    }
}

@Composable
private fun EditorScreen(model: EditorViewModel = viewModel(), feedback: FeedbackViewModel = viewModel()) {
    val window = LocalActivity.current?.window
    val ui by model.ui.collectAsStateWithLifecycle()
    LifecycleStartEffect(model) { onStopOrDispose { model.saveNow() } }
    Box(Modifier.fillMaxSize()) {
        Viewport(model, ui)
        Column(Modifier.fillMaxSize().safeDrawingPadding().padding(8.dp), Arrangement.SpaceBetween) {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                TopBar(model, ui, onFeedback = { window?.let { feedback.open(it, feedbackState(ui)) } })
                ui.error?.let { Banner(it, isError = true, onDismiss = model::dismiss) }
                ui.notice?.let { Banner(it, isError = false, onDismiss = model::dismiss) }
            }
            ToolStrip(model, ui)
        }
    }
    Feedback(feedback)
}

@Composable
private fun Viewport(model: EditorViewModel, ui: UiState) {
    val dark = isSystemInDarkTheme()
    val description = stringResource(R.string.view_description)
    var view by remember { mutableStateOf<MeshView?>(null) }
    AndroidView(
        modifier = Modifier.fillMaxSize().semantics { contentDescription = description },
        factory = { context -> MeshView(context, model).also { view = it } },
        update = {
            it.frame = it.frame.copy(drawing = ui.display?.drawing, bounds = ui.display?.bounds, dark = dark)
            val fit = ui.fit
            if (fit != null && fit !== model.fitted) {
                model.fitted = fit
                it.fit(fit.bounds)
            }
        },
    )
    LifecycleResumeEffect(view) {
        view?.onResume()
        onPauseOrDispose { view?.onPause() }
    }
}

/** A row of controls that scrolls sideways when the screen is too narrow. */
@Composable
private fun Strip(content: @Composable RowScope.() -> Unit) = Row(
    Modifier.horizontalScroll(rememberScrollState()).padding(horizontal = 8.dp),
    horizontalArrangement = Arrangement.spacedBy(8.dp),
    verticalAlignment = Alignment.CenterVertically,
    content = content,
)

@Composable
private fun Choice(text: Int, selected: Boolean, onClick: () -> Unit) =
    FilterChip(selected = selected, onClick = onClick, label = { Text(stringResource(text)) })

@Composable
private fun TopBar(model: EditorViewModel, ui: UiState, onFeedback: () -> Unit) {
    val editing = ui.editor.editing
    Surface(Modifier.fillMaxWidth(), shape = MaterialTheme.shapes.large, tonalElevation = 3.dp) {
        Column(Modifier.padding(vertical = 4.dp)) {
            Row(Modifier.fillMaxWidth().padding(start = 8.dp), Arrangement.SpaceBetween, Alignment.CenterVertically) {
                SingleChoiceSegmentedButtonRow {
                    for ((i, mode) in listOf(R.string.object_mode, R.string.edit_mode).withIndex()) {
                        SegmentedButton(
                            selected = editing == (i == 1),
                            onClick = { model.setEditing(i == 1) },
                            shape = SegmentedButtonDefaults.itemShape(i, 2),
                            icon = {},
                        ) { Text(stringResource(mode), maxLines = 1) }
                    }
                }
                Row {
                    TextButton(model::undo, enabled = ui.canUndo) { Text(stringResource(R.string.undo)) }
                    TextButton(model::redo, enabled = ui.canRedo) { Text(stringResource(R.string.redo)) }
                    FileMenu(model, ui, onFeedback)
                }
            }
            if (editing) {
                Strip {
                    val mode = ui.editor.selection.mode
                    Choice(R.string.vertex, mode == SelectMode.VERTEX) { model.setSelectMode(SelectMode.VERTEX) }
                    Choice(R.string.edge, mode == SelectMode.EDGE) { model.setSelectMode(SelectMode.EDGE) }
                    Choice(R.string.face, mode == SelectMode.FACE) { model.setSelectMode(SelectMode.FACE) }
                    TextButton({ model.selectAll(true) }) { Text(stringResource(R.string.all)) }
                    TextButton({ model.selectAll(false) }) { Text(stringResource(R.string.none)) }
                }
            }
            Status(ui)
            if (ui.busy) {
                val working = stringResource(R.string.working)
                LinearProgressIndicator(Modifier.padding(16.dp, 4.dp).fillMaxWidth().semantics { contentDescription = working })
            }
        }
    }
}

@Composable
private fun Status(ui: UiState) {
    val number = remember { NumberFormat.getNumberInstance().apply { maximumFractionDigits = 2 } }
    @Composable fun place(text: Int, p: Vec3) = stringResource(text, number.format(p.x + 0.0), number.format(p.y + 0.0), number.format(p.z + 0.0))
    val state = ui.editor
    val mesh = state.mesh
    val small = MaterialTheme.typography.bodySmall
    val lines = buildList {
        if (mesh != null) {
            add(
                stringResource(
                    R.string.counts, number.format(mesh.vertexCount), number.format(mesh.topology.edgeCount), number.format(mesh.faceCount),
                ),
            )
        }
        val points = remember(state) { state.selectedPoints() }
        if (points.isNotEmpty()) {
            val centre = place(R.string.centre, points.reduce(Vec3::plus) * (1.0 / points.size))
            add(
                ui.moved?.let { place(R.string.moved, it) }
                    ?: if (state.editing) "${stringResource(R.string.selected, number.format(state.selection.items.size))} · $centre" else centre,
            )
        }
    }
    if (lines.isNotEmpty()) {
        Column(Modifier.padding(horizontal = 16.dp, vertical = 4.dp)) {
            if (mesh != null && !state.editing) {
                Text(state.activeObject!!.label, Modifier.hiddenInPicture(), maxLines = 1, overflow = TextOverflow.Ellipsis, style = small)
            }
            Text(lines.joinToString("\n"), style = small)
        }
    }
}

@Composable
private fun ToolStrip(model: EditorViewModel, ui: UiState) {
    val editing = ui.editor.editing
    Surface(Modifier.fillMaxWidth(), shape = MaterialTheme.shapes.large, tonalElevation = 3.dp) {
        Column(Modifier.padding(vertical = 4.dp)) {
            if (ui.tool != Tool.ORBIT) {
                Strip {
                    if (editing) Choice(R.string.normal, ui.usedConstraint == Constraint.NORMAL) { model.setConstraint(Constraint.NORMAL) }
                    Choice(R.string.free, ui.usedConstraint == Constraint.FREE) { model.setConstraint(Constraint.FREE) }
                    for (axis in listOf(Constraint.X, Constraint.Y, Constraint.Z)) {
                        FilterChip(ui.usedConstraint == axis, { model.setConstraint(axis) }, { Text(axis.name) })
                    }
                }
            }
            Strip {
                Choice(R.string.orbit, ui.tool == Tool.ORBIT) { model.setTool(Tool.ORBIT) }
                Choice(R.string.move, ui.tool == Tool.MOVE) { model.setTool(Tool.MOVE) }
                if (editing) {
                    Choice(R.string.extrude, ui.tool == Tool.EXTRUDE) { model.setTool(Tool.EXTRUDE) }
                    Choice(R.string.add, ui.add) { model.setAdd(!ui.add) }
                }
                TextButton(model::fitAll) { Text(stringResource(R.string.fit)) }
            }
        }
    }
}

@Composable
private fun FileMenu(model: EditorViewModel, ui: UiState, onFeedback: () -> Unit) {
    val open = rememberLauncherForActivityResult(OpenDocument()) { it?.let(model::openFile) }
    val save = rememberLauncherForActivityResult(CreateDocument("application/octet-stream")) { it?.let(model::saveFile) }
    val export = rememberLauncherForActivityResult(CreateDocument("model/gltf-binary")) { it?.let(model::exportGlb) }
    var expanded by remember { mutableStateOf(false) }
    var licences by rememberSaveable { mutableStateOf(false) }
    val name = fileName(ui.editor.document.name)
    Box {
        TextButton(onClick = { expanded = true }, enabled = !ui.busy) { Text(stringResource(R.string.menu)) }
        DropdownMenu(expanded, onDismissRequest = { expanded = false }) {
            @Composable fun item(text: Int, action: () -> Unit) = DropdownMenuItem(
                text = { Text(stringResource(text)) },
                onClick = {
                    expanded = false
                    action()
                },
            )
            item(R.string.new_document, model::newDocument)
            // File managers rarely know the .pmesh type, so every file is offered.
            item(R.string.open) { open.launch(arrayOf("*/*")) }
            item(R.string.save) { save.launch("$name.pmesh") }
            item(R.string.export_glb) { export.launch("$name.glb") }
            item(R.string.feedback, onFeedback)
            item(R.string.licences) { licences = true }
        }
    }
    if (licences) Licences { licences = false }
}

private fun fileName(name: String) =
    name.map { if (it.isLetterOrDigit() || it in "-_ ") it else '_' }.joinToString("").trim().take(60).ifEmpty { "Untitled" }

@Composable
private fun Banner(message: String, isError: Boolean, onDismiss: () -> Unit) {
    val scheme = MaterialTheme.colorScheme
    Card(colors = CardDefaults.cardColors(containerColor = if (isError) scheme.errorContainer else scheme.secondaryContainer)) {
        Row(Modifier.padding(start = 16.dp), verticalAlignment = Alignment.CenterVertically) {
            Text(message, Modifier.weight(1f).padding(vertical = 12.dp).hiddenInPicture(), style = MaterialTheme.typography.bodyMedium)
            TextButton(onClick = onDismiss) { Text(stringResource(R.string.dismiss)) }
        }
    }
}

@Composable
private fun Licences(onClose: () -> Unit) {
    val assets = LocalContext.current.assets
    val text = remember {
        listOf("LICENSE", "THIRD-PARTY.md").joinToString("\n\n") { file ->
            assets.open("licences/$file").use { it.readBytes().decodeToString() }
        }
    }
    AlertDialog(
        onDismissRequest = onClose,
        confirmButton = { TextButton(onClick = onClose) { Text(stringResource(R.string.close)) } },
        title = { Text(stringResource(R.string.licences)) },
        text = { Text(text, Modifier.verticalScroll(rememberScrollState()), style = MaterialTheme.typography.bodySmall) },
    )
}
