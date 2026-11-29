package com.amineamjf.noorstudio.data

import android.content.Context

/** Private app preferences. Keys typed by the user stay on the phone; backups are disabled in the manifest. */
class Settings(context: Context) {
    private val prefs = context.getSharedPreferences("settings", Context.MODE_PRIVATE)

    var language: String
        get() = prefs.getString("language", "") ?: ""
        set(v) { prefs.edit().putString("language", v).apply() }

    var hfToken: String
        get() = prefs.getString("hf_token", "") ?: ""
        set(v) { prefs.edit().putString("hf_token", v.trim()).apply() }

    var cloudflareAccount: String
        get() = prefs.getString("cf_account", "") ?: ""
        set(v) { prefs.edit().putString("cf_account", v.trim()).apply() }

    var cloudflareToken: String
        get() = prefs.getString("cf_token", "") ?: ""
        set(v) { prefs.edit().putString("cf_token", v.trim()).apply() }

    var cloudflareFreeConfirmed: Boolean
        get() = prefs.getBoolean("cf_free", false)
        set(v) { prefs.edit().putBoolean("cf_free", v).apply() }

    var hordeKey: String
        get() = prefs.getString("horde_key", "") ?: ""
        set(v) { prefs.edit().putString("horde_key", v.trim()).apply() }

    var uploadNoticeAccepted: Boolean
        get() = prefs.getBoolean("upload_notice", false)
        set(v) { prefs.edit().putBoolean("upload_notice", v).apply() }

    val cloudflareReady: Boolean
        get() = cloudflareFreeConfirmed && cloudflareAccount.isNotBlank() && cloudflareToken.isNotBlank()
}
