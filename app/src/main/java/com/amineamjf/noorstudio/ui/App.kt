package com.amineamjf.noorstudio.ui

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import com.amineamjf.noorstudio.MainViewModel
import com.amineamjf.noorstudio.R
import com.amineamjf.noorstudio.Screen

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun NoorApp(model: MainViewModel, onLanguageChanged: () -> Unit) {
    NoorTheme {
        BackHandler(enabled = model.canGoBack) { model.back() }
        val screen = model.screen
        Scaffold(
            topBar = {
                TopAppBar(
                    title = {
                        Text(
                            stringResource(
                                when (screen) {
                                    Screen.Home -> R.string.app_name
                                    Screen.Studio -> if (model.isEdit) R.string.edit_title else R.string.create_title
                                    Screen.History, is Screen.Detail -> R.string.history
                                    Screen.Settings -> R.string.settings
                                },
                            ),
                        )
                    },
                    navigationIcon = {
                        if (model.canGoBack) {
                            IconButton(onClick = model::back, modifier = Modifier.testTag("back")) {
                                Icon(Icons.AutoMirrored.Filled.ArrowBack, stringResource(R.string.back))
                            }
                        }
                    },
                    actions = {
                        if (screen == Screen.Home) {
                            IconButton(
                                onClick = { model.open(Screen.Settings) },
                                modifier = Modifier.testTag("settings"),
                            ) { Icon(Icons.Filled.Settings, stringResource(R.string.settings)) }
                        }
                    },
                )
            },
        ) { padding ->
            Box(Modifier.fillMaxSize().padding(padding).imePadding()) {
                when (screen) {
                    Screen.Home -> HomeScreen(model)
                    Screen.Studio -> StudioScreen(model)
                    Screen.History -> HistoryScreen(model)
                    Screen.Settings -> SettingsScreen(model, onLanguageChanged)
                    is Screen.Detail -> DetailScreen(model, screen.id)
                }
            }
        }
    }
}
