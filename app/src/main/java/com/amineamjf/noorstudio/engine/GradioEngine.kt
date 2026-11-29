package com.amineamjf.noorstudio.engine

import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.MultipartBody
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONArray
import org.json.JSONObject
import org.json.JSONTokener
import java.io.IOException

/**
 * Talks to a public Hugging Face Space through the Gradio HTTP API.
 * The parameter list is read from the Space at run time, so reordered or new optional parameters do not break the app.
 * Works anonymously (small daily GPU quota per IP) or with the user's own free access token.
 */
class GradioEngine(
    override val id: EngineId,
    private val baseUrl: String,
    private val token: String = "",
    private val client: OkHttpClient = defaultHttpClient(),
) : ImageEngine {

    class Parameter(val name: String, val component: String, val hasDefault: Boolean, val default: Any?)
    class Endpoint(val name: String, val parameters: List<Parameter>)

    private fun builder(url: String): Request.Builder {
        val b = Request.Builder().url(url)
        // The token is only ever sent to the Space itself, never to another host.
        if (token.isNotBlank() && url.toHttpUrlOrNull()?.host == baseUrl.toHttpUrlOrNull()?.host) {
            b.header("Authorization", "Bearer ${token.trim()}")
        }
        return b
    }

    override suspend fun run(request: ImageRequest, onProgress: (Progress) -> Unit): ByteArray {
        if (!id.supports(request.isEdit)) throw EngineException(ErrorKind.UNSUPPORTED)
        onProgress(Progress.Preparing)
        val endpoint = discover()
        if (request.isEdit) onProgress(Progress.Uploading)
        val files = request.images.take(id.maxImages).mapIndexed { i, image -> upload(image, i) }
        val data = buildData(endpoint, request, files)

        val callUrl = "$baseUrl/gradio_api/call/${endpoint.name}"
        val submit = client.fetch(
            builder(callUrl)
                .post(JSONObject().put("data", data).toString().toRequestBody(JSON))
                .build(),
        )
        if (!submit.ok) throw httpError(submit)
        val eventId = runCatching { JSONObject(submit.text()).getString("event_id") }
            .getOrElse { throw EngineException(ErrorKind.UNAVAILABLE, "No event id") }

        onProgress(Progress.Queued(null, null))
        val output = listen("$callUrl/$eventId", onProgress)
        val url = findImageUrl(output, baseUrl)
            ?: throw EngineException(ErrorKind.UNAVAILABLE, "No image in the answer")

        onProgress(Progress.Downloading)
        val reply = client.fetch(builder(url).build())
        if (!reply.ok) throw httpError(reply, "")
        if (!isImageBytes(reply.body)) throw EngineException(ErrorKind.UNAVAILABLE, "Answer is not an image")
        return reply.body
    }

    private suspend fun discover(): Endpoint {
        val reply = client.fetch(builder("$baseUrl/gradio_api/info").build())
        if (!reply.ok) throw httpError(reply, "")
        return runCatching { pickEndpoint(JSONObject(reply.text())) }.getOrNull()
            ?: throw EngineException(ErrorKind.UNAVAILABLE, "The Space changed or is not ready")
    }

    private suspend fun upload(image: InputImage, index: Int): JSONObject {
        val body = MultipartBody.Builder().setType(MultipartBody.FORM)
            .addFormDataPart("files", "input$index.jpg", image.jpeg.toRequestBody("image/jpeg".toMediaType()))
            .build()
        val reply = client.fetch(builder("$baseUrl/gradio_api/upload").post(body).build())
        if (!reply.ok) throw httpError(reply)
        val path = runCatching { JSONArray(reply.text()).getString(0) }
            .getOrElse { throw EngineException(ErrorKind.UNAVAILABLE, "Upload failed") }
        return JSONObject()
            .put("path", path)
            .put("orig_name", "input$index.jpg")
            .put("mime_type", "image/jpeg")
            .put("meta", JSONObject().put("_type", "gradio.FileData"))
    }

    /** Reads the server-sent events stream until the job completes or fails. */
    private suspend fun listen(url: String, onProgress: (Progress) -> Unit): JSONArray =
        withTimeoutOrNull(10 * 60_000L) { readStream(url, onProgress) }
            ?: throw EngineException(ErrorKind.TIMEOUT, "Queue too long")

    private suspend fun readStream(url: String, onProgress: (Progress) -> Unit): JSONArray =
        withContext(Dispatchers.IO) {
            val call = client.newCall(builder(url).header("Accept", "text/event-stream").build())
            // Cancelling the coroutine must also interrupt the blocking read.
            val watcher = launch(start = CoroutineStart.UNDISPATCHED) {
                try {
                    awaitCancellation()
                } finally {
                    call.cancel()
                }
            }
            try {
                call.execute().use { response ->
                    if (!response.isSuccessful) throw httpError(HttpReply(response.code, ByteArray(0)))
                    val source = response.body?.source()
                        ?: throw EngineException(ErrorKind.UNAVAILABLE, "Empty stream")
                    var event = ""
                    var result: JSONArray? = null
                    while (result == null) {
                        val line = source.readUtf8Line()
                            ?: throw EngineException(ErrorKind.UNAVAILABLE, "Connection closed before the result")
                        if (line.startsWith("event:")) {
                            event = line.removePrefix("event:").trim()
                        } else if (line.startsWith("data:")) {
                            val payload = line.removePrefix("data:").trim()
                            when (event) {
                                "complete" -> result = JSONArray(payload)
                                "error" -> throw spaceError(payload)
                                "generating", "heartbeat" -> onProgress(Progress.Generating)
                            }
                        }
                    }
                    result
                }
            } catch (e: IOException) {
                ensureActive()
                throw e
            } finally {
                watcher.cancel()
            }
        }

    companion object {
        private val JSON = "application/json; charset=utf-8".toMediaType()
        private val IMAGE_NAMES = setOf("input_images", "images", "image", "input_image")

        fun pickEndpoint(info: JSONObject): Endpoint? {
            val named = info.getJSONObject("named_endpoints")
            val candidates = named.keys().asSequence().mapNotNull { key ->
                val array = named.getJSONObject(key).optJSONArray("parameters") ?: return@mapNotNull null
                val parameters = (0 until array.length()).map { i ->
                    val p = array.getJSONObject(i)
                    Parameter(
                        name = p.optString("parameter_name", p.optString("label")),
                        component = p.optString("component"),
                        hasDefault = p.optBoolean("parameter_has_default", false),
                        default = p.opt("parameter_default"),
                    )
                }
                Endpoint(key.removePrefix("/"), parameters)
            }.filter { e -> e.parameters.any { it.name == "prompt" } }.toList()
            // The generation function is the one with the most settings; helpers such as examples have fewer.
            return candidates.maxByOrNull { e ->
                e.parameters.size + (if (e.name == "infer" || e.name == "generate") 100 else 0)
            }
        }

        fun buildData(endpoint: Endpoint, request: ImageRequest, files: List<JSONObject>): JSONArray {
            if (files.isNotEmpty() && endpoint.parameters.none { it.name in IMAGE_NAMES }) {
                throw EngineException(ErrorKind.UNSUPPORTED, "The Space does not accept pictures")
            }
            val size = sizeFor(request.ratio(), 1024, 8, 256)
            val data = JSONArray()
            for (p in endpoint.parameters) {
                val value: Any? = when (p.name) {
                    "prompt" -> request.prompt
                    in IMAGE_NAMES -> when {
                        files.isEmpty() -> null
                        p.component.equals("Gallery", ignoreCase = true) -> JSONArray().also { gallery ->
                            files.forEach { gallery.put(JSONObject().put("image", it).put("caption", JSONObject.NULL)) }
                        }
                        else -> files.first()
                    }
                    "seed" -> request.seed
                    "randomize_seed" -> false
                    "width" -> size.width
                    "height" -> size.height
                    // These call a second AI service inside the Space; keeping them off saves time and quota.
                    "rewrite_prompt", "prompt_upsampling" -> false
                    "num_images_per_prompt" -> 1
                    else -> if (p.hasDefault) p.default else null
                }
                data.put(value ?: JSONObject.NULL)
            }
            return data
        }

        fun findImageUrl(node: Any?, baseUrl: String): String? {
            when (node) {
                is JSONArray -> for (i in 0 until node.length()) findImageUrl(node.opt(i), baseUrl)?.let { return it }
                is JSONObject -> {
                    val url = node.opt("url") as? String
                    if (url != null && (url.startsWith("https://") || url.startsWith(baseUrl))) return url
                    val path = node.opt("path") as? String
                    if (path != null) return "$baseUrl/gradio_api/file=$path"
                    for (key in node.keys()) findImageUrl(node.opt(key), baseUrl)?.let { return it }
                }
            }
            return null
        }

        fun spaceError(payload: String): EngineException {
            val parsed = runCatching { JSONTokener(payload).nextValue() }.getOrNull()
            val message = when (parsed) {
                is JSONObject -> listOf("error", "message", "title")
                    .mapNotNull { parsed.opt(it) as? String }.joinToString(" · ")
                is String -> parsed
                else -> ""
            }.replace(Regex("<[^>]*>"), "").trim()
            val lower = message.lowercase()
            val kind = when {
                "quota" in lower -> ErrorKind.QUOTA
                "token" in lower && ("invalid" in lower || "expired" in lower) -> ErrorKind.AUTH
                "nsfw" in lower || "safety" in lower -> ErrorKind.CENSORED
                else -> ErrorKind.UNAVAILABLE
            }
            return EngineException(kind, message.take(300))
        }
    }
}
