package com.amineamjf.noorstudio.engine

import okhttp3.MediaType.Companion.toMediaType
import okhttp3.MultipartBody
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONObject

/**
 * Cloudflare Workers AI with the user's own account. On the Workers Free plan requests fail once the daily
 * allocation is used up; the app must only be used with that plan.
 *
 * [decode] turns base64 into bytes; it is injected so this class stays testable on a desktop JVM.
 */
class CloudflareEngine(
    private val accountId: String,
    private val apiToken: String,
    private val decode: (String) -> ByteArray,
    private val client: OkHttpClient = defaultHttpClient(),
    private val baseUrl: String = "https://api.cloudflare.com/client/v4",
) : ImageEngine {

    override val id = EngineId.CLOUDFLARE

    override suspend fun run(request: ImageRequest, onProgress: (Progress) -> Unit): ByteArray {
        val account = accountId.trim()
        if (!account.matches(Regex("[A-Za-z0-9]{16,64}")) || apiToken.isBlank()) {
            throw EngineException(ErrorKind.AUTH, "Account ID / API token")
        }
        onProgress(Progress.Preparing)
        val size = sizeFor(request.ratio(), 1024, 16, 256)
        val body = MultipartBody.Builder().setType(MultipartBody.FORM)
            .addFormDataPart("prompt", request.prompt)
            .addFormDataPart("width", size.width.toString())
            .addFormDataPart("height", size.height.toString())
            .addFormDataPart("seed", request.seed.toString())
        request.images.take(id.maxImages).forEachIndexed { i, image ->
            require(image.width < 512 && image.height < 512) { "Cloudflare inputs must be smaller than 512x512" }
            body.addFormDataPart("input_image_$i", "input$i.jpg", image.jpeg.toRequestBody("image/jpeg".toMediaType()))
        }
        onProgress(Progress.Generating)
        val reply = client.fetch(
            Request.Builder()
                .url("$baseUrl/accounts/$account/ai/run/$MODEL")
                .header("Authorization", "Bearer ${apiToken.trim()}")
                .post(body.build())
                .build(),
        )
        val json = runCatching { JSONObject(reply.text()) }.getOrNull()
        val error = json?.optJSONArray("errors")?.optJSONObject(0)?.optString("message").orEmpty()
        if (!reply.ok) {
            val lower = error.lowercase()
            if ("allocation" in lower || "neurons" in lower || "daily" in lower) {
                throw EngineException(ErrorKind.QUOTA, error)
            }
            if ("flagged" in lower || "nsfw" in lower) throw EngineException(ErrorKind.CENSORED, error)
            throw httpError(reply, error)
        }
        val encoded = json?.optJSONObject("result")?.optString("image").orEmpty()
        if (encoded.isEmpty()) throw EngineException(ErrorKind.UNAVAILABLE, error.ifEmpty { "No image" })
        val bytes = decode(encoded)
        if (!isImageBytes(bytes)) throw EngineException(ErrorKind.UNAVAILABLE, "Answer is not an image")
        return bytes
    }

    private companion object {
        const val MODEL = "@cf/black-forest-labs/flux-2-klein-4b"
    }
}
