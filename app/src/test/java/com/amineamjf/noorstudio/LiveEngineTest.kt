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
        val horde = HordeEngine("", { Base64.getEncoder().encodeToString(it) })
        val flux = GradioEngine(EngineId.HF_FLUX, Spaces.FLUX_URL)
        val qwen = GradioEngine(EngineId.HF_QWEN, Spaces.QWEN_URL)
        // One scenario per CI machine, because the anonymous quota only allows a few runs per IP address.
        val scenario = System.getenv("LIVE_SCENARIO") ?: "flux"
        if (scenario == "flux") attempt("flux-generate", flux, ImageRequest(prompt, seed = 7))
        // The base picture comes from AI Horde so that it does not use any Hugging Face quota.
        val base = attempt("horde-generate", horde, ImageRequest(prompt, seed = 7)) ?: run {
            log("- editing not tested: no base picture")
            return
        }
        File(out, "base.img").writeBytes(base)
        val input = InputImage(base, 512, 512)
        val edit = ImageRequest(
            "Change the mug color to bright blue and keep everything else exactly the same",
            listOf(input), AspectRatio.ORIGINAL, 11,
        )
        when (scenario) {
            "flux" -> {
                attempt("flux-edit", flux, edit)
                attempt("horde-restyle", horde, edit)
            }
            "qwen" -> attempt("qwen-edit", qwen, edit)
            "reference" -> {
                val second = attempt(
                    "horde-reference-picture", horde,
                    ImageRequest("A yellow rubber duck toy, product photo, plain white background", seed = 3),
                ) ?: return
                File(out, "reference.img").writeBytes(second)
                attempt(
                    "flux-edit-reference", flux,
                    ImageRequest(
                        "Place the yellow duck from the second picture on the table next to the mug of the first picture",
                        listOf(input, InputImage(second, 512, 512)), AspectRatio.SQUARE, 12,
                    ),
                )
            }
        }
    }
}
