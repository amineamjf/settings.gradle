package com.amineamjf.noorstudio.ui

import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.amineamjf.noorstudio.MainViewModel
import com.amineamjf.noorstudio.R
import com.amineamjf.noorstudio.Running
import com.amineamjf.noorstudio.Screen
import com.amineamjf.noorstudio.engine.AspectRatio
import com.amineamjf.noorstudio.engine.EngineException
import com.amineamjf.noorstudio.engine.EngineId
import com.amineamjf.noorstudio.engine.ErrorKind
import com.amineamjf.noorstudio.engine.Progress
import kotlinx.coroutines.delay

/** Ready-made English instructions: the models understand English much better than Arabic. */
private val EDIT_IDEAS = listOf(
    R.string.idea_background to "Replace the background with a sunny beach",
    R.string.idea_clothes to "Change the clothes to an elegant black suit",
    R.string.idea_color to "Change the color of the main object to deep blue",
    R.string.idea_remove to "Remove the unwanted object on the side and fill the area naturally",
    R.string.idea_add to "Add a small cute cat next to the main subject",
    R.string.idea_enhance to "Enhance the photo quality, sharpen details and improve the lighting",
)
private val CREATE_IDEAS = listOf(
    R.string.idea_portrait to "Professional studio portrait of an old fisherman, soft light, highly detailed",
    R.string.idea_landscape to "Sunset over the Atlas mountains with a small village, photorealistic",
    R.string.idea_logo to "Minimal flat logo of a lantern, two colors, white background",
)

@Composable
fun StudioScreen(model: MainViewModel) {
    val running = model.running
    val view = LocalView.current
    val focus = LocalFocusManager.current
    var askConsent by remember { mutableStateOf(false) }
    // Keeps the phone awake while waiting in a queue.
    DisposableEffect(running != null) {
        view.keepScreenOn = running != null
        onDispose { view.keepScreenOn = false }
    }
    val picker = rememberLauncherForActivityResult(
        ActivityResultContracts.PickMultipleVisualMedia(MainViewModel.MAX_INPUTS),
    ) { model.addInputs(it) }

    fun start() {
        focus.clearFocus()
        if (model.settings.uploadNoticeAccepted) model.generate() else askConsent = true
    }

    if (askConsent) {
        AlertDialog(
            onDismissRequest = { askConsent = false },
            title = { Text(stringResource(R.string.privacy_title)) },
            text = { Text(stringResource(R.string.privacy_body)) },
            confirmButton = {
                TextButton(onClick = {
                    model.settings.uploadNoticeAccepted = true
                    askConsent = false
                    model.generate()
                }) { Text(stringResource(R.string.accept)) }
            },
            dismissButton = { TextButton(onClick = { askConsent = false }) { Text(stringResource(R.string.cancel)) } },
        )
    }

    Column(
        Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        if (model.isEdit) {
            Text(stringResource(R.string.pictures_hint), style = MaterialTheme.typography.bodyMedium)
            Row(
                Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                model.inputs.forEachIndexed { index, uri ->
                    Box {
                        Picture(uri, 480, Modifier.size(140.dp).clip(RoundedCornerShape(16.dp)))
                        FilledTonalIconButton(
                            onClick = { model.inputs.remove(uri) },
                            enabled = running == null,
                            modifier = Modifier.align(Alignment.TopEnd).size(32.dp),
                        ) { Icon(Icons.Filled.Close, stringResource(R.string.remove)) }
                        Text(
                            if (index == 0) stringResource(R.string.main_picture)
                            else stringResource(R.string.reference_picture),
                            Modifier.align(Alignment.BottomStart).padding(6.dp)
                                .clip(RoundedCornerShape(6.dp))
                                .background(MaterialTheme.colorScheme.surface.copy(alpha = 0.85f))
                                .padding(horizontal = 6.dp, vertical = 2.dp),
                            color = MaterialTheme.colorScheme.onSurface,
                            style = MaterialTheme.typography.labelSmall,
                        )
                    }
                }
                if (model.inputs.size < MainViewModel.MAX_INPUTS) {
                    OutlinedButton(
                        onClick = {
                            picker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
                        },
                        enabled = running == null,
                    ) { Text(stringResource(R.string.add_picture)) }
                }
            }
        }

        OutlinedTextField(
            value = model.prompt,
            onValueChange = { model.prompt = it.take(1500) },
            modifier = Modifier.fillMaxWidth().testTag("prompt"),
            label = { Text(stringResource(if (model.isEdit) R.string.edit_prompt else R.string.create_prompt)) },
            supportingText = { Text(stringResource(R.string.english_hint)) },
            minLines = 3,
            enabled = running == null,
            shape = RoundedCornerShape(16.dp),
        )
        Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            (if (model.isEdit) EDIT_IDEAS else CREATE_IDEAS).forEach { (label, text) ->
                AssistChip(
                    onClick = { model.prompt = text },
                    enabled = running == null,
                    label = { Text(stringResource(label)) },
                )
            }
        }

        Text(stringResource(R.string.aspect), style = MaterialTheme.typography.titleSmall)
        Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            AspectRatio.entries.filter { model.isEdit || it != AspectRatio.ORIGINAL }.forEach { ratio ->
                FilterChip(
                    selected = model.aspect == ratio,
                    onClick = { model.aspect = ratio },
                    enabled = running == null,
                    label = {
                        Text(if (ratio == AspectRatio.ORIGINAL) stringResource(R.string.original) else ratio.label)
                    },
                )
            }
        }

        EnginePicker(model, enabled = running == null)

        val restyleOnly = model.isEdit && model.engine?.let { !it.canEdit } == true
        if (restyleOnly) {
            Text(stringResource(R.string.horde_restyle_warning), color = MaterialTheme.colorScheme.error)
        } else if (model.isEdit) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(stringResource(R.string.keep_identity), Modifier.weight(1f))
                Switch(model.keepIdentity, { model.keepIdentity = it }, enabled = running == null)
            }
        }

        if (running == null) {
            Button(
                onClick = ::start,
                enabled = model.prompt.isNotBlank() && (!model.isEdit || model.inputs.isNotEmpty()),
                modifier = Modifier.fillMaxWidth().height(54.dp).testTag("generate"),
            ) { Text(stringResource(if (model.isEdit) R.string.apply_edit else R.string.generate)) }
        } else {
            WaitingCard(running, model::cancel)
        }

        model.error?.let { ErrorCard(it, onRetry = ::start, onSettings = { model.open(Screen.Settings) }) }

        model.result?.let { item ->
            Text(stringResource(R.string.result), style = MaterialTheme.typography.titleMedium)
            Picture(
                Uri.fromFile(item.file), 1600,
                Modifier.fillMaxWidth().clip(RoundedCornerShape(20.dp)),
                scale = ContentScale.FillWidth, description = item.prompt,
            )
            Text(item.engine, style = MaterialTheme.typography.labelMedium)
            SaveShareRow(item)
            OutlinedButton(onClick = { model.editAgain(item) }, modifier = Modifier.fillMaxWidth()) {
                Text(stringResource(R.string.edit_this))
            }
        }
    }
}

@Composable
private fun EnginePicker(model: MainViewModel, enabled: Boolean) {
    var expanded by remember { mutableStateOf(false) }
    val auto = stringResource(R.string.engine_auto)
    val options = EngineId.entries.filter {
        it.supports(model.isEdit) && (it != EngineId.CLOUDFLARE || model.settings.cloudflareReady)
    }
    Box {
        OutlinedButton(
            onClick = { expanded = true },
            enabled = enabled,
            modifier = Modifier.fillMaxWidth().testTag("engine"),
        ) { Text(stringResource(R.string.engine_label, model.engine?.displayName ?: auto)) }
        DropdownMenu(expanded, onDismissRequest = { expanded = false }) {
            DropdownMenuItem(text = { Text(auto) }, onClick = { model.engine = null; expanded = false })
            options.forEach { id ->
                val suffix = if (model.isEdit && !id.canEdit) " — " + stringResource(R.string.restyle_only) else ""
                DropdownMenuItem(
                    text = { Text(id.displayName + suffix) },
                    onClick = { model.engine = id; expanded = false },
                )
            }
        }
    }
}

@Composable
private fun WaitingCard(running: Running, onCancel: () -> Unit) {
    var now by remember { mutableLongStateOf(System.currentTimeMillis()) }
    LaunchedEffect(running.startedAt) {
        while (true) {
            now = System.currentTimeMillis()
            delay(1000)
        }
    }
    val status = when (val p = running.progress) {
        Progress.Preparing -> stringResource(R.string.status_preparing)
        Progress.Uploading -> stringResource(R.string.status_uploading)
        Progress.Generating -> stringResource(R.string.status_generating)
        Progress.Downloading -> stringResource(R.string.status_downloading)
        is Progress.Queued ->
            if (p.position != null && p.etaSeconds != null) {
                stringResource(R.string.status_queue_detail, p.position, p.etaSeconds)
            } else {
                stringResource(R.string.status_queue)
            }
    }
    Card(Modifier.fillMaxWidth().testTag("waiting")) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Text(status, style = MaterialTheme.typography.titleMedium)
            LinearProgressIndicator(Modifier.fillMaxWidth())
            Text(running.engine.displayName, style = MaterialTheme.typography.bodySmall)
            Text(
                stringResource(R.string.elapsed, ((now - running.startedAt) / 1000).coerceAtLeast(0).toInt()),
                style = MaterialTheme.typography.bodySmall,
            )
            Text(stringResource(R.string.wait_hint), style = MaterialTheme.typography.bodySmall)
            TextButton(onClick = onCancel) { Text(stringResource(R.string.cancel)) }
        }
    }
}

@Composable
private fun ErrorCard(error: EngineException, onRetry: () -> Unit, onSettings: () -> Unit) {
    val message = stringResource(
        when (error.kind) {
            ErrorKind.NO_NETWORK -> R.string.error_network
            ErrorKind.TIMEOUT -> R.string.error_timeout
            ErrorKind.QUOTA -> R.string.error_quota
            ErrorKind.AUTH -> R.string.error_auth
            ErrorKind.UNAVAILABLE -> R.string.error_unavailable
            ErrorKind.REJECTED -> R.string.error_rejected
            ErrorKind.CENSORED -> R.string.error_censored
            ErrorKind.UNSUPPORTED -> R.string.error_unsupported
            ErrorKind.UNKNOWN -> R.string.error_unknown
        },
    )
    Card(
        Modifier.fillMaxWidth().testTag("error"),
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.errorContainer,
            contentColor = MaterialTheme.colorScheme.onErrorContainer,
        ),
    ) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(message)
            if (error.detail.isNotBlank()) Text(error.detail, style = MaterialTheme.typography.bodySmall)
            Row {
                TextButton(onClick = onRetry) { Text(stringResource(R.string.retry)) }
                if (error.kind == ErrorKind.QUOTA || error.kind == ErrorKind.AUTH) {
                    TextButton(onClick = onSettings) { Text(stringResource(R.string.settings)) }
                }
            }
        }
    }
}
