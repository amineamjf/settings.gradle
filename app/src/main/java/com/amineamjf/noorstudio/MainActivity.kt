package com.amineamjf.noorstudio

import android.content.Context
import android.content.res.Configuration
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import com.amineamjf.noorstudio.data.Settings
import com.amineamjf.noorstudio.ui.NoorApp
import java.util.Locale

class MainActivity : ComponentActivity() {
    private val model: MainViewModel by viewModels()

    override fun attachBaseContext(newBase: Context) {
        val language = Settings(newBase).language
        if (language.isEmpty()) {
            super.attachBaseContext(newBase)
        } else {
            val config = Configuration(newBase.resources.configuration)
            val locale = Locale.forLanguageTag(language)
            config.setLocale(locale)
            config.setLayoutDirection(locale)
            super.attachBaseContext(newBase.createConfigurationContext(config))
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent { NoorApp(model, onLanguageChanged = { recreate() }) }
    }
}
