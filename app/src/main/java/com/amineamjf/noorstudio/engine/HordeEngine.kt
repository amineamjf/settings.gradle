package com.amineamjf.noorstudio.engine

import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONArray
import org.json.JSONObject

/**
 * AI Horde: volunteer run GPUs, free, anonymous key allowed (lowest priority).
 * Image input uses classic image-to-image: it redraws the picture and is not instruction editing.
 */
class HordeEngine(
    private val apiKey: String = "",
    private val encode: (ByteArray) -> String,
    private val client: OkHttpClient = defaultHttpClient(),
    private val baseUrl: String = "https://aihorde.net/api/v2",
    private val pollMillis: Long = 4_000,
    private val timeoutMillis: Long = 10 * 60_000,
) : ImageEngine {

    override val id = EngineId.HORDE

    private fun builder(path: String) = Request.Builder()
        .url("$baseUrl/$path")
        .header("apikey", apiKey.trim().ifEmpty { ANONYMOUS_KEY })
        .header("Client-Agent", "NoorStudio:1.0:github.com/amineamjf")

    override suspend fun run(request: ImageRequest, onProgress: (Progress) -> Unit): ByteArray {
        onProgress(Progress.Preparing)
        val submit = client.fetch(
            builder("generate/async").post(body(request).toString().toRequestBody(JSON)).build(),
        )
        if (!submit.ok) throw error(submit)
        val jobId = runCatching { JSONObject(submit.text()).getString("id") }
            .getOrElse { throw EngineException(ErrorKind.UNAVAILABLE, "No job id") }

        var finished = false
        try {
            val done = withTimeoutOrNull(timeoutMillis) {
                var failures = 0
                while (true) {
                    delay(pollMillis)
                    val reply = try {
                        client.fetch(builder("generate/check/$jobId").build())
                    } catch (e: java.io.IOException) {
                        // A short network drop must not lose a job that is still queued on the server.
                        if (++failures > 5) throw e
                        continue
                    }
                    if (reply.code == 429) continue
                    if (!reply.ok) throw error(reply)
                    failures = 0
                    val check = JSONObject(reply.text())
                    if (check.optBoolean("faulted")) throw EngineException(ErrorKind.UNAVAILABLE, "Generation failed")
                    if (!check.optBoolean("is_possible", true)) {
                        throw EngineException(ErrorKind.UNAVAILABLE, "No volunteer can run this job now")
                    }
                    if (check.optBoolean("done")) break
                    if (check.optInt("processing") > 0) {
                        onProgress(Progress.Generating)
                    } else {
                        onProgress(Progress.Queued(check.optInt("queue_position"), check.optInt("wait_time")))
                    }
                }
                true
            }
            if (done != true) throw EngineException(ErrorKind.TIMEOUT, "Queue too long")

            onProgress(Progress.Downloading)
            val status = client.fetch(builder("generate/status/$jobId").build())
            if (!status.ok) throw error(status)
            finished = true
            val generation = JSONObject(status.text()).optJSONArray("generations")?.optJSONObject(0)
                ?: throw EngineException(ErrorKind.UNAVAILABLE, "No result")
            if (generation.optBoolean("censored")) throw EngineException(ErrorKind.CENSORED)
            // The picture URL is on third party storage: no API key is attached to this request.
            val image = client.fetch(Request.Builder().url(generation.getString("img")).build())
            if (!image.ok) throw httpError(image, "")
            if (!isImageBytes(image.body)) throw EngineException(ErrorKind.UNAVAILABLE, "Answer is not an image")
            return image.body
        } finally {
            if (!finished) {
                withContext(NonCancellable) {
                    withTimeoutOrNull(5_000) {
                        runCatching { client.fetch(builder("generate/status/$jobId").delete().build()) }
                    }
                }
            }
        }
    }

    fun body(request: ImageRequest): JSONObject {
        // Anonymous users are limited to small pictures.
        val size = sizeFor(request.ratio(), if (request.ratio() in 0.9f..1.1f) 512 else 640, 64, 320)
        val params = JSONObject()
            .put("width", size.width)
            .put("height", size.height)
            .put("steps", 25)
            .put("cfg_scale", 7)
            .put("sampler_name", "k_euler_a")
            .put("karras", true)
            .put("n", 1)
            .put("seed", request.seed.toString())
        val json = JSONObject()
            .put("prompt", request.prompt)
            .put("params", params)
            .put("nsfw", false)
            .put("censor_nsfw", true)
            .put("r2", true)
            .put("models", JSONArray().put("Deliberate").put("Dreamshaper").put("stable_diffusion"))
        request.images.firstOrNull()?.let {
            params.put("denoising_strength", 0.55)
            json.put("source_image", encode(it.jpeg)).put("source_processing", "img2img")
        }
        return json
    }

    private fun error(reply: HttpReply): EngineException {
        val message = runCatching { JSONObject(reply.text()).optString("message") }.getOrDefault("")
        return if ("kudos" in message.lowercase()) EngineException(ErrorKind.QUOTA, message)
        else httpError(reply, message)
    }

    private companion object {
        const val ANONYMOUS_KEY = "0000000000"
        val JSON = "application/json; charset=utf-8".toMediaType()
    }
}
