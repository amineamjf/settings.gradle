package com.amineamjf.noorstudio.engine

import kotlinx.coroutines.suspendCancellableCoroutine
import okhttp3.Call
import okhttp3.Callback
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.Response
import java.io.IOException
import java.util.concurrent.TimeUnit
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException

fun defaultHttpClient(): OkHttpClient = OkHttpClient.Builder()
    .connectTimeout(30, TimeUnit.SECONDS)
    .readTimeout(180, TimeUnit.SECONDS)
    .writeTimeout(120, TimeUnit.SECONDS)
    .build()

private const val MAX_RESPONSE_BYTES = 40L * 1024 * 1024

class HttpReply(val code: Int, val body: ByteArray) {
    val ok: Boolean get() = code in 200..299
    fun text(): String = String(body, Charsets.UTF_8)
}

/** Runs the request and reads the whole body off the caller's thread. Cancelling the coroutine cancels the call. */
suspend fun OkHttpClient.fetch(request: Request): HttpReply = suspendCancellableCoroutine { cont ->
    val call = newCall(request)
    cont.invokeOnCancellation { call.cancel() }
    call.enqueue(object : Callback {
        override fun onFailure(call: Call, e: IOException) {
            if (!cont.isCancelled) cont.resumeWithException(e)
        }

        override fun onResponse(call: Call, response: Response) {
            try {
                val reply = response.use {
                    val source = it.body?.source()
                    if (source != null && source.request(MAX_RESPONSE_BYTES + 1)) {
                        throw IOException("Response too large")
                    }
                    HttpReply(it.code, source?.buffer?.readByteArray() ?: ByteArray(0))
                }
                cont.resume(reply)
            } catch (e: Exception) {
                if (!cont.isCancelled) cont.resumeWithException(e)
            }
        }
    })
}

fun httpError(reply: HttpReply, detail: String = reply.text().take(300)): EngineException {
    val kind = when (reply.code) {
        401, 403 -> ErrorKind.AUTH
        429 -> ErrorKind.QUOTA
        400, 413, 422 -> ErrorKind.REJECTED
        404, in 500..599 -> ErrorKind.UNAVAILABLE
        else -> ErrorKind.UNKNOWN
    }
    return EngineException(kind, "HTTP ${reply.code} $detail".trim())
}

fun isImageBytes(b: ByteArray): Boolean {
    if (b.size < 12) return false
    val png = b[0] == 0x89.toByte() && b[1] == 'P'.code.toByte()
    val jpg = b[0] == 0xFF.toByte() && b[1] == 0xD8.toByte()
    val webp = String(b, 0, 4, Charsets.US_ASCII) == "RIFF" && String(b, 8, 4, Charsets.US_ASCII) == "WEBP"
    return png || jpg || webp
}
