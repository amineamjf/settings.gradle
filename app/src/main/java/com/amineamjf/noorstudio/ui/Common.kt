package com.amineamjf.noorstudio.ui

import android.Manifest
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.net.Uri
import android.os.Build
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import com.amineamjf.noorstudio.R
import com.amineamjf.noorstudio.data.HistoryItem
import com.amineamjf.noorstudio.data.Images
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

@Composable
fun Picture(
    uri: Uri,
    maxSide: Int,
    modifier: Modifier = Modifier,
    scale: ContentScale = ContentScale.Crop,
    description: String? = null,
) {
    val context = LocalContext.current.applicationContext
    val bitmap by produceState<Bitmap?>(null, uri, maxSide) {
        value = withContext(Dispatchers.IO) {
            runCatching {
                val input = Images.prepare(Images.readUri(context, uri), maxSide)
                Images.decodeSampled(input.jpeg, maxSide)
            }.getOrNull()
        }
    }
    val current = bitmap
    if (current != null) {
        Image(current.asImageBitmap(), description, modifier, contentScale = scale)
    } else {
        Box(modifier.background(MaterialTheme.colorScheme.surfaceVariant), contentAlignment = Alignment.Center) {
            CircularProgressIndicator()
        }
    }
}

/** Save and share buttons for a generated picture. */
@Composable
fun SaveShareRow(item: HistoryItem) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val saved = stringResource(R.string.saved_ok)
    val failed = stringResource(R.string.save_failed)
    val denied = stringResource(R.string.storage_denied)
    val shareTitle = stringResource(R.string.share)

    fun toast(text: String) = Toast.makeText(context, text, Toast.LENGTH_LONG).show()
    fun save() {
        // Explicitly on the main thread: a Toast cannot be shown from a background thread.
        scope.launch(Dispatchers.Main) {
            val ok = withContext(Dispatchers.IO) {
                runCatching { Images.saveToGallery(context.applicationContext, item.file) }.isSuccess
            }
            toast(if (ok) saved else failed)
        }
    }
    val permission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        if (granted) save() else toast(denied)
    }

    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Button(
            onClick = {
                val needsPermission = Build.VERSION.SDK_INT < Build.VERSION_CODES.Q &&
                    ContextCompat.checkSelfPermission(context, Manifest.permission.WRITE_EXTERNAL_STORAGE) !=
                    PackageManager.PERMISSION_GRANTED
                if (needsPermission) permission.launch(Manifest.permission.WRITE_EXTERNAL_STORAGE) else save()
            },
            modifier = Modifier.weight(1f).testTag("save"),
        ) { Text(stringResource(R.string.save)) }
        OutlinedButton(
            onClick = { context.startActivity(Images.shareIntent(context, item.file, shareTitle)) },
            modifier = Modifier.weight(1f).testTag("share"),
        ) { Text(shareTitle) }
    }
}
