package bar.verdantbloom.mesh

import android.app.Application
import android.os.Build
import android.view.Window
import androidx.annotation.VisibleForTesting
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.compose.LifecycleStartEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import bar.verdantbloom.mesh.feedback.Outbox
import bar.verdantbloom.mesh.feedback.Outcome
import bar.verdantbloom.mesh.feedback.Report
import bar.verdantbloom.mesh.feedback.Sender
import java.io.File
import java.time.Instant
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.JsonObject

data class FeedbackForm(
    /** Null if no picture could be taken. */
    val picture: ScreenPicture?,
    val state: JsonObject,
    val text: String = "",
    val chip: String = "",
    val includePicture: Boolean = picture != null,
    val sending: Boolean = false,
    /** A string to show above the buttons. */
    val problem: Int? = null,
    /** Set once the report is sent or saved, which ends the form. */
    val done: Outcome? = null,
)

/** Nothing leaves the phone before [send], except reports that were sent earlier and are still waiting. */
class FeedbackViewModel(app: Application) : AndroidViewModel(app) {
    private val _form = MutableStateFlow<FeedbackForm?>(null)
    val form: StateFlow<FeedbackForm?> = _form

    private val version = app.packageManager.getPackageInfo(app.packageName, 0).run { "$versionName ($longVersionCode)" }
    private val userAgent = "Android ${Build.VERSION.RELEASE}; ${Build.MANUFACTURER} ${Build.MODEL}"
    private val outbox = outboxForTests ?: Outbox(
        // This folder is left out of every backup.
        File(app.noBackupFilesDir, "feedback"),
        Sender("$FEEDBACK_ORIGIN/api/feedback", FEEDBACK_ORIGIN, "$FEEDBACK_APP/$version ($userAgent)"),
    )
    private var opening = false
    private var flushing = false

    /** Sends what an earlier attempt could not. */
    fun flush() {
        if (flushing) return
        flushing = true
        viewModelScope.launch {
            withContext(Dispatchers.IO) { outbox.flush() }
            flushing = false
        }
    }

    /** Takes the picture first and shows the form after it. */
    fun open(window: Window, state: JsonObject) {
        if (opening || _form.value != null) return
        opening = true
        viewModelScope.launch {
            _form.value = FeedbackForm(takePicture(window), state)
            opening = false
        }
    }

    fun setText(text: String) = _form.update { it?.copy(text = text.take(Report.MAX_TEXT), problem = null) }
    fun setChip(chip: String) = _form.update { it?.copy(chip = if (it.chip == chip) "" else chip, problem = null) }
    fun setIncludePicture(on: Boolean) = _form.update { it?.copy(includePicture = on) }

    fun close() {
        if (_form.value?.sending != true) _form.value = null
    }

    fun send() {
        val form = _form.value ?: return
        if (form.sending || form.done != null) return
        if (form.text.isBlank() && form.chip.isEmpty()) {
            _form.value = form.copy(problem = R.string.feedback_empty)
            return
        }
        _form.value = form.copy(sending = true, problem = null)
        val app = getApplication<Application>()
        val screen = app.resources.configuration
        val report = Report(
            app = FEEDBACK_APP,
            text = form.text,
            chip = form.chip,
            title = app.getString(R.string.app_name),
            version = version,
            viewport = "${screen.screenWidthDp}x${screen.screenHeightDp} @${app.resources.displayMetrics.density}",
            userAgent = userAgent,
            time = Instant.now().toString(),
            state = form.state,
            image = if (form.includePicture) form.picture?.jpeg else null,
        )
        viewModelScope.launch {
            val outcome = withContext(Dispatchers.IO) { outbox.send(report) }
            _form.value = when (outcome) {
                Outcome.SENT, Outcome.WAITING -> form.copy(problem = null, done = outcome)
                Outcome.REFUSED -> form.copy(problem = R.string.feedback_refused)
                Outcome.LOST -> form.copy(problem = R.string.feedback_failed)
            }
        }
    }

    companion object {
        /** Device tests put an outbox here that talks to a server of their own. */
        @VisibleForTesting internal var outboxForTests: Outbox? = null
    }
}

private val CHIPS = listOf(
    "bug" to R.string.chip_bug,
    "idea" to R.string.chip_idea,
    "love" to R.string.chip_love,
    "confusing" to R.string.chip_confusing,
    "slow" to R.string.chip_slow,
)

/** Shows the form while there is one, and sends waiting reports whenever the app is opened. */
@Composable
fun Feedback(model: FeedbackViewModel) {
    LifecycleStartEffect(model) {
        model.flush()
        onStopOrDispose { }
    }
    val form by model.form.collectAsStateWithLifecycle()
    form?.let { FeedbackDialog(model, it) }
}

@Composable
private fun FeedbackDialog(model: FeedbackViewModel, form: FeedbackForm) = Dialog(
    onDismissRequest = model::close,
    // A tap beside the form must not throw the words away. The form keeps clear of the keyboard itself.
    properties = DialogProperties(dismissOnClickOutside = false, usePlatformDefaultWidth = false, decorFitsSystemWindows = false),
) {
    Box(Modifier.fillMaxSize().safeDrawingPadding().padding(16.dp), contentAlignment = Alignment.Center) {
        Surface(Modifier.widthIn(max = 560.dp).fillMaxWidth(), shape = MaterialTheme.shapes.extraLarge, tonalElevation = 6.dp) {
            Column(Modifier.padding(20.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                if (form.done == null) Form(model, form) else Thanks(form.done, model::close)
            }
        }
    }
}

@Composable
private fun ColumnScope.Form(model: FeedbackViewModel, form: FeedbackForm) {
    val small = MaterialTheme.typography.bodySmall
    Column(Modifier.weight(1f, fill = false).verticalScroll(rememberScrollState()), Arrangement.spacedBy(8.dp)) {
        Text(stringResource(R.string.feedback_title), style = MaterialTheme.typography.titleLarge)
        OutlinedTextField(
            value = form.text,
            onValueChange = model::setText,
            modifier = Modifier.fillMaxWidth(),
            enabled = !form.sending,
            placeholder = { Text(stringResource(R.string.feedback_hint)) },
            minLines = 3,
            maxLines = 8,
        )
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            for ((id, name) in CHIPS) {
                FilterChip(form.chip == id, { model.setChip(id) }, { Text(stringResource(name)) }, enabled = !form.sending)
            }
        }
        if (form.picture == null) {
            Text(stringResource(R.string.feedback_no_picture), style = small)
        } else {
            Row(
                Modifier.fillMaxWidth().toggleable(form.includePicture, !form.sending, Role.Checkbox, onValueChange = model::setIncludePicture)
                    .padding(vertical = 8.dp),
                Arrangement.spacedBy(12.dp),
                Alignment.CenterVertically,
            ) {
                Checkbox(form.includePicture, onCheckedChange = null, enabled = !form.sending)
                Text(stringResource(R.string.feedback_picture))
            }
            if (form.includePicture) {
                Image(
                    form.picture.bitmap.asImageBitmap(),
                    stringResource(R.string.feedback_preview),
                    Modifier.heightIn(max = 240.dp).align(Alignment.CenterHorizontally),
                )
            }
        }
        Text(stringResource(R.string.feedback_also_sent), style = small)
    }
    form.problem?.let {
        Text(
            stringResource(it),
            Modifier.semantics { liveRegion = LiveRegionMode.Polite },
            color = MaterialTheme.colorScheme.error,
            style = MaterialTheme.typography.bodyMedium,
        )
    }
    Text(stringResource(R.string.feedback_public), style = MaterialTheme.typography.bodyMedium)
    Row(Modifier.align(Alignment.End), Arrangement.spacedBy(8.dp)) {
        TextButton(model::close, enabled = !form.sending) { Text(stringResource(R.string.cancel)) }
        Button(model::send, enabled = !form.sending) {
            Text(stringResource(if (form.sending) R.string.feedback_sending else R.string.feedback_send))
        }
    }
}

@Composable
private fun ColumnScope.Thanks(outcome: Outcome, onClose: () -> Unit) {
    val sent = outcome == Outcome.SENT
    Text(stringResource(if (sent) R.string.feedback_sent_title else R.string.feedback_saved_title), style = MaterialTheme.typography.titleLarge)
    Text(
        stringResource(if (sent) R.string.feedback_sent else R.string.feedback_saved),
        Modifier.semantics { liveRegion = LiveRegionMode.Polite },
    )
    TextButton(onClose, Modifier.align(Alignment.End)) { Text(stringResource(R.string.close)) }
}
