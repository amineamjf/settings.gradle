package com.amineamjf.noorstudio

import android.content.ContentValues
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Color
import android.os.Environment
import android.os.ParcelFileDescriptor
import android.provider.MediaStore
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextInput
import androidx.lifecycle.ViewModelProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.amineamjf.noorstudio.data.HistoryStore
import com.amineamjf.noorstudio.data.Images
import com.amineamjf.noorstudio.data.Settings
import com.amineamjf.noorstudio.engine.EngineId
import com.amineamjf.noorstudio.engine.ErrorKind
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import java.io.ByteArrayOutputStream

/** Runs on an emulator in CI. Screenshots go to Pictures/NoorTests. */
@RunWith(AndroidJUnit4::class)
class AppTest {
    @get:Rule val rule = createAndroidComposeRule<MainActivity>()

    private val instrumentation get() = InstrumentationRegistry.getInstrumentation()
    private val context get() = instrumentation.targetContext
    private val model get() = ViewModelProvider(rule.activity)[MainViewModel::class.java]

    private fun png(width: Int, height: Int, color: Int): ByteArray {
        val bitmap = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888).apply { eraseColor(color) }
        return ByteArrayOutputStream().also { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }.toByteArray()
    }

    private fun shot(name: String) {
        rule.waitForIdle()
        Thread.sleep(1200)
        val bitmap = instrumentation.uiAutomation.takeScreenshot() ?: return
        val values = ContentValues().apply {
            put(MediaStore.Images.Media.DISPLAY_NAME, "$name.png")
            put(MediaStore.Images.Media.MIME_TYPE, "image/png")
            put(MediaStore.Images.Media.RELATIVE_PATH, "${Environment.DIRECTORY_PICTURES}/NoorTests")
        }
        val resolver = context.contentResolver
        val uri = resolver.insert(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, values) ?: return
        resolver.openOutputStream(uri)?.use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
    }

    private fun shell(command: String) {
        ParcelFileDescriptor.AutoCloseInputStream(instrumentation.uiAutomation.executeShellCommand(command))
            .use { it.readBytes() }
    }

    @Test fun pickedPictureIsResizedAndSavedToTheGallery() {
        val store = HistoryStore(context)
        val item = store.add(png(2000, 1000, Color.RED), "test", "test", false)
        val saved = Images.saveToGallery(context, item.file)
        val bytes = Images.readUri(context, saved)
        assertArrayEquals(item.file.readBytes(), bytes)
        val prepared = Images.prepare(bytes, 511)
        assertEquals(511, prepared.width)
        assertTrue(prepared.height in 255..256)
        val decoded = BitmapFactory.decodeByteArray(prepared.jpeg, 0, prepared.jpeg.size)
        assertTrue(Color.red(decoded.getPixel(10, 10)) > 200)
        val share = Images.shareIntent(context, item.file, "share")
        assertEquals("android.intent.action.CHOOSER", share.action)
        context.contentResolver.delete(saved, null, null)
        store.delete(item.id)
    }

    @Test fun screensInBothLanguages() {
        for (language in listOf("ar", "fr")) {
            Settings(context).language = language
            rule.activityRule.scenario.recreate()
            rule.waitForIdle()
            shot("${language}_1_home")
            rule.onNodeWithTag("create").performClick()
            rule.onNodeWithTag("prompt").performTextInput("A lantern in the desert")
            shot("${language}_2_create")
            rule.onNodeWithTag("back").performClick()
            rule.onNodeWithTag("settings").performClick()
            shot("${language}_3_settings")
            rule.onNodeWithTag("back").performClick()
        }
        val store = HistoryStore(context)
        val item = store.add(png(600, 600, Color.BLUE), "blue square", "test", false)
        val uri = Images.saveToGallery(context, item.file)
        rule.runOnUiThread { model.startEdit(listOf(uri)) }
        rule.waitForIdle()
        shot("fr_4_edit")
        context.contentResolver.delete(uri, null, null)
        store.delete(item.id)
        Settings(context).language = ""
    }

    @Test fun offlineShowsANetworkError() {
        Settings(context).uploadNoticeAccepted = true
        shell("svc wifi disable")
        shell("svc data disable")
        try {
            Thread.sleep(4000)
            rule.onNodeWithTag("create").performClick()
            rule.onNodeWithTag("prompt").performTextInput("test")
            rule.onNodeWithTag("generate").performScrollTo().performClick()
            rule.waitUntil(60_000) { rule.onAllNodesWithTag("error").fetchSemanticsNodes().isNotEmpty() }
            assertEquals(ErrorKind.NO_NETWORK, model.error?.kind)
            rule.onNodeWithTag("error").performScrollTo()
            shot("offline_error")
        } finally {
            shell("svc wifi enable")
            shell("svc data enable")
            Thread.sleep(8000)
        }
    }

    /** Real generation from the app on the emulator, anonymous AI Horde. Reported, not asserted: queues vary. */
    @Test fun realGenerationEndToEnd() {
        Settings(context).uploadNoticeAccepted = true
        rule.onNodeWithTag("create").performClick()
        rule.onNodeWithTag("prompt").performTextInput("a red apple on a white table, photo")
        rule.runOnUiThread { model.engine = EngineId.HORDE }
        rule.onNodeWithTag("generate").performScrollTo().performClick()
        Thread.sleep(2000)
        shot("e2e_1_waiting")
        runCatching { rule.waitUntil(8 * 60_000L) { model.running == null } }
        val result = model.result
        android.util.Log.i("NoorE2E", "result=${result?.file?.length()} error=${model.error?.message}")
        if (result != null) {
            rule.onNodeWithTag("save").performScrollTo()
            shot("e2e_2_result")
            rule.onNodeWithTag("save").performClick()
            shot("e2e_3_saved")
        } else {
            shot("e2e_2_no_result")
        }
    }
}
