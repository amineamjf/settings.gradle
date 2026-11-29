package com.amineamjf.noorstudio.engine

import java.io.IOException
import java.net.SocketTimeoutException
import java.net.UnknownHostException

/** An input picture, already rotated, resized and JPEG encoded. */
class InputImage(val jpeg: ByteArray, val width: Int, val height: Int)

class ImageRequest(
    val prompt: String,
    /** Empty for text-to-image; one or more pictures for editing (first one is the picture to edit). */
    val images: List<InputImage> = emptyList(),
    val aspect: AspectRatio = AspectRatio.SQUARE,
    val seed: Int = 0,
) {
    val isEdit: Boolean get() = images.isNotEmpty()

    /** Width / height of the requested output. */
    fun ratio(): Float {
        aspect.ratio?.let { return it }
        val first = images.firstOrNull() ?: return 1f
        return first.width.toFloat() / first.height.coerceAtLeast(1)
    }
}

enum class AspectRatio(val label: String, val ratio: Float?) {
    ORIGINAL("", null),
    SQUARE("1:1", 1f),
    PORTRAIT("3:4", 3f / 4f),
    LANDSCAPE("4:3", 4f / 3f),
    STORY("9:16", 9f / 16f),
    WIDE("16:9", 16f / 9f),
}

data class Size(val width: Int, val height: Int)

/** Fits [ratio] into a box whose long side is [longSide], snapped to [multiple] and kept within bounds. */
fun sizeFor(ratio: Float, longSide: Int, multiple: Int, minSide: Int): Size {
    val safe = ratio.coerceIn(0.25f, 4f)
    val w = if (safe >= 1f) longSide.toFloat() else longSide * safe
    val h = if (safe >= 1f) longSide / safe else longSide.toFloat()
    fun snap(v: Float) = (Math.round(v / multiple) * multiple).coerceIn(minSide, longSide)
    return Size(snap(w), snap(h))
}

sealed class Progress {
    data object Preparing : Progress()
    data object Uploading : Progress()
    data class Queued(val position: Int?, val etaSeconds: Int?) : Progress()
    data object Generating : Progress()
    data object Downloading : Progress()
}

enum class ErrorKind { NO_NETWORK, TIMEOUT, QUOTA, AUTH, UNAVAILABLE, REJECTED, CENSORED, UNSUPPORTED, UNKNOWN }

class EngineException(
    val kind: ErrorKind,
    val detail: String = "",
    cause: Throwable? = null,
) : IOException("$kind: $detail", cause)

fun Throwable.toEngineException(): EngineException = when (this) {
    is EngineException -> this
    is UnknownHostException -> EngineException(ErrorKind.NO_NETWORK, message.orEmpty(), this)
    is SocketTimeoutException -> EngineException(ErrorKind.TIMEOUT, message.orEmpty(), this)
    is java.net.ConnectException, is java.net.NoRouteToHostException ->
        EngineException(ErrorKind.NO_NETWORK, message.orEmpty(), this)
    is IOException -> EngineException(ErrorKind.UNAVAILABLE, message.orEmpty(), this)
    else -> EngineException(ErrorKind.UNKNOWN, message ?: javaClass.simpleName, this)
}

interface ImageEngine {
    val id: EngineId
    /** Returns the encoded bytes (PNG, JPEG or WebP) of the generated picture. */
    suspend fun run(request: ImageRequest, onProgress: (Progress) -> Unit): ByteArray
}

/**
 * [canGenerate]: text to image. [canEdit]: real instruction based editing.
 * [canRestyle]: classic image-to-image, which redraws the picture and does not follow instructions.
 */
enum class EngineId(
    val displayName: String,
    val canGenerate: Boolean,
    val canEdit: Boolean,
    val canRestyle: Boolean,
    val maxImages: Int,
) {
    HF_FLUX("FLUX.2 Klein 4B · Hugging Face", true, true, false, 3),
    HF_QWEN("Qwen Image Edit 2511 · Hugging Face", false, true, false, 3),
    CLOUDFLARE("FLUX.2 Klein 4B · Cloudflare", true, true, false, 4),
    HORDE("AI Horde", true, false, true, 1);

    fun supports(isEdit: Boolean): Boolean = if (isEdit) canEdit || canRestyle else canGenerate
}
