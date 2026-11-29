package com.amineamjf.noorstudio.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Card
import androidx.compose.material3.Checkbox
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import com.amineamjf.noorstudio.MainViewModel
import com.amineamjf.noorstudio.R

@Composable
fun SettingsScreen(model: MainViewModel, onLanguageChanged: () -> Unit) {
    val settings = model.settings
    Column(
        Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        Text(stringResource(R.string.language), style = MaterialTheme.typography.titleMedium)
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            listOf("" to stringResource(R.string.language_system), "ar" to "العربية", "fr" to "Français")
                .forEach { (code, label) ->
                    FilterChip(
                        selected = settings.language == code,
                        onClick = {
                            if (settings.language != code) {
                                settings.language = code
                                onLanguageChanged()
                            }
                        },
                        label = { Text(label) },
                        modifier = Modifier.testTag("lang_$code"),
                    )
                }
        }

        Section(R.string.hf_title, R.string.hf_body, R.string.hf_link, "https://huggingface.co/settings/tokens") {
            SecretField(R.string.hf_token, settings.hfToken) { settings.hfToken = it }
        }
        Section(R.string.cf_title, R.string.cf_body, R.string.cf_link, "https://dash.cloudflare.com/profile/api-tokens") {
            var confirmed by remember { mutableStateOf(settings.cloudflareFreeConfirmed) }
            SecretField(R.string.cf_account, settings.cloudflareAccount, hidden = false) {
                settings.cloudflareAccount = it
            }
            SecretField(R.string.cf_token, settings.cloudflareToken) { settings.cloudflareToken = it }
            Row(verticalAlignment = Alignment.CenterVertically) {
                Checkbox(confirmed, {
                    confirmed = it
                    settings.cloudflareFreeConfirmed = it
                })
                Text(stringResource(R.string.cf_confirm), Modifier.weight(1f))
            }
        }
        Section(R.string.horde_title, R.string.horde_body, R.string.horde_link, "https://aihorde.net/register") {
            SecretField(R.string.horde_key, settings.hordeKey) { settings.hordeKey = it }
        }
        Text(stringResource(R.string.limits_date), style = MaterialTheme.typography.bodySmall)
        Text(stringResource(R.string.privacy_body), style = MaterialTheme.typography.bodySmall)
    }
}

@Composable
private fun Section(title: Int, body: Int, link: Int, url: String, content: @Composable () -> Unit) {
    val uriHandler = LocalUriHandler.current
    Card(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(stringResource(title), style = MaterialTheme.typography.titleMedium)
            Text(stringResource(body), style = MaterialTheme.typography.bodyMedium)
            content()
            TextButton(onClick = { runCatching { uriHandler.openUri(url) } }) { Text(stringResource(link)) }
        }
    }
}

@Composable
private fun SecretField(label: Int, initial: String, hidden: Boolean = true, onChange: (String) -> Unit) {
    var value by remember { mutableStateOf(initial) }
    OutlinedTextField(
        value = value,
        onValueChange = {
            value = it
            onChange(it)
        },
        modifier = Modifier.fillMaxWidth(),
        label = { Text(stringResource(label)) },
        singleLine = true,
        visualTransformation = if (hidden) PasswordVisualTransformation() else androidx.compose.ui.text.input.VisualTransformation.None,
    )
}
