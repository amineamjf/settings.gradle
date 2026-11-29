package com.amineamjf.noorstudio.ui

import android.net.Uri
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.amineamjf.noorstudio.MainViewModel
import com.amineamjf.noorstudio.R
import com.amineamjf.noorstudio.Screen
import java.text.DateFormat
import java.util.Date

@Composable
fun HistoryScreen(model: MainViewModel) {
    if (model.history.isEmpty()) {
        Box(Modifier.fillMaxSize().padding(24.dp), contentAlignment = Alignment.Center) {
            Text(stringResource(R.string.history_empty))
        }
        return
    }
    LazyVerticalGrid(
        columns = GridCells.Adaptive(150.dp),
        contentPadding = PaddingValues(12.dp),
        horizontalArrangement = Arrangement.spacedBy(10.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        items(model.history, key = { it.id }) { item ->
            Picture(
                Uri.fromFile(item.file), 480,
                Modifier.aspectRatio(1f).clip(RoundedCornerShape(16.dp))
                    .clickable { model.open(Screen.Detail(item.id)) },
                description = item.prompt,
            )
        }
    }
}

@Composable
fun DetailScreen(model: MainViewModel, id: String) {
    val item = model.history.firstOrNull { it.id == id } ?: return
    var confirm by remember { mutableStateOf(false) }
    if (confirm) {
        AlertDialog(
            onDismissRequest = { confirm = false },
            title = { Text(stringResource(R.string.delete_confirm)) },
            confirmButton = {
                TextButton(onClick = {
                    confirm = false
                    model.back()
                    model.delete(item)
                }) { Text(stringResource(R.string.delete)) }
            },
            dismissButton = { TextButton(onClick = { confirm = false }) { Text(stringResource(R.string.cancel)) } },
        )
    }
    Column(
        Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Picture(
            Uri.fromFile(item.file), 1600,
            Modifier.fillMaxWidth().clip(RoundedCornerShape(20.dp)),
            scale = ContentScale.FillWidth, description = item.prompt,
        )
        SelectionContainer { Text(item.prompt) }
        Text(
            item.engine + " · " + DateFormat.getDateTimeInstance().format(Date(item.createdAt)),
            style = MaterialTheme.typography.labelMedium,
        )
        SaveShareRow(item)
        OutlinedButton(onClick = { model.editAgain(item) }, modifier = Modifier.fillMaxWidth()) {
            Text(stringResource(R.string.edit_this))
        }
        TextButton(onClick = { confirm = true }) {
            Text(stringResource(R.string.delete), color = MaterialTheme.colorScheme.error)
        }
    }
}
