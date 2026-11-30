package com.amineamjf.noorstudio

import com.amineamjf.noorstudio.engine.AspectRatio
import com.amineamjf.noorstudio.engine.EngineId
import com.amineamjf.noorstudio.engine.GradioEngine
import com.amineamjf.noorstudio.engine.HordeEngine
import com.amineamjf.noorstudio.engine.ImageEngine
import com.amineamjf.noorstudio.engine.ImageRequest
import com.amineamjf.noorstudio.engine.InputImage
import com.amineamjf.noorstudio.engine.Spaces
import com.amineamjf.noorstudio.engine.defaultHttpClient
import com.amineamjf.noorstudio.engine.fetch
import kotlinx.coroutines.runBlocking
import okhttp3.Request
import org.junit.Assume.assumeTrue
import org.junit.Test
import java.io.File
import java.util.Base64

/**
 * Calls the real free services with the same code the app uses. Only runs with LIVE_TESTS=1.
 * It records what happened instead of failing: the services have quotas and queues.
 */
class LiveEngineTest {
    private val out = File("build/live").apply { mkdirs() }
    private val report = File(out, "report.md")

    private fun log(line: String) {
        println(line)
        report.appendText(line + "\n")
    }

    private fun attempt(name: String, engine: ImageEngine, request: ImageRequest): ByteArray? {
        val start = System.currentTimeMillis()
        var last = ""
        return try {
            val bytes = runBlocking {
                engine.run(request) { val s = it.toString(); if (s != last) { last = s; println("$name $s") } }
            }
            File(out, "$name.img").writeBytes(bytes)
            log("- $name: OK, ${bytes.size} bytes, ${(System.currentTimeMillis() - start) / 1000}s")
            bytes
        } catch (e: Exception) {
            log("- $name: FAILED after ${(System.currentTimeMillis() - start) / 1000}s: ${e.javaClass.simpleName} ${e.message}")
            null
        }
    }

    @Test fun realServices() {
        assumeTrue(System.getenv("LIVE_TESTS") == "1")
        report.writeText("# Live engine test (anonymous, no keys) ${java.time.Instant.now()}\n")
        val client = defaultHttpClient()
        listOf("flux" to Spaces.FLUX_URL, "qwen" to Spaces.QWEN_URL).forEach { (name, url) ->
            runCatching {
                val reply = runBlocking { client.fetch(Request.Builder().url("$url/gradio_api/info").build()) }
                File(out, "$name-info.json").writeBytes(reply.body)
                log("- $name info: HTTP ${reply.code}")
            }.onFailure { log("- $name info: ${it.message}") }
        }
        val prompt = "A photo of a red ceramic mug on a wooden table, daylight, sharp"
        val flux = attempt("flux-generate", GradioEngine(EngineId.HF_FLUX, Spaces.FLUX_URL), ImageRequest(prompt, seed = 7))
        val horde = HordeEngine("", { Base64.getEncoder().encodeToString(it) })
        val base = flux ?: attempt("horde-generate", horde, ImageRequest(prompt, seed = 7))
        if (flux != null) attempt("horde-generate", horde, ImageRequest(prompt, seed = 7))
        if (base == null) {
            log("- editing not tested: no base picture")
            return
        }
        File(out, "base.img").writeBytes(base)
        val edit = ImageRequest(
            "Change the mug color to bright blue and keep everything else exactly the same",
            listOf(InputImage(base, 512, 512)), AspectRatio.ORIGINAL, 11,
        )
        attempt("flux-edit", GradioEngine(EngineId.HF_FLUX, Spaces.FLUX_URL), edit)
        attempt("flux-edit-reference", GradioEngine(EngineId.HF_FLUX, Spaces.FLUX_URL), ImageRequest(
            "Put the object from the second picture next to the object of the first picture",
            listOf(InputImage(base, 512, 512), InputImage(base, 512, 512)), AspectRatio.SQUARE, 12,
        ))
        attempt("qwen-edit", GradioEngine(EngineId.HF_QWEN, Spaces.QWEN_URL), edit)
        attempt("horde-restyle", horde, edit)
    }
}
