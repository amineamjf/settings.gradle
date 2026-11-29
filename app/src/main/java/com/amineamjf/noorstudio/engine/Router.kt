package com.amineamjf.noorstudio.engine

import kotlinx.coroutines.CancellationException

class Outcome(val image: ByteArray, val engine: EngineId)

object Router {
    /**
     * Engines tried in automatic mode. Editing only uses engines that really follow instructions:
     * AI Horde is never used as a silent replacement for editing.
     */
    fun autoOrder(isEdit: Boolean, cloudflareReady: Boolean): List<EngineId> = buildList {
        add(EngineId.HF_FLUX)
        if (isEdit) add(EngineId.HF_QWEN)
        if (cloudflareReady) add(EngineId.CLOUDFLARE)
        if (!isEdit) add(EngineId.HORDE)
    }

    private fun isHuggingFace(id: EngineId) = id == EngineId.HF_FLUX || id == EngineId.HF_QWEN

    suspend fun run(
        order: List<EngineId>,
        create: (EngineId) -> ImageEngine,
        requestFor: suspend (EngineId) -> ImageRequest,
        onProgress: (EngineId, Progress) -> Unit,
    ): Outcome {
        var failure: EngineException? = null
        var hfQuotaUsed = false
        for (id in order) {
            // The Hugging Face GPU quota is shared by all Spaces.
            if (hfQuotaUsed && isHuggingFace(id)) continue
            try {
                onProgress(id, Progress.Preparing)
                val image = create(id).run(requestFor(id)) { onProgress(id, it) }
                return Outcome(image, id)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                val error = e.toEngineException()
                // Without a network, trying other engines is pointless.
                if (error.kind == ErrorKind.NO_NETWORK) throw error
                if (error.kind == ErrorKind.QUOTA && isHuggingFace(id)) hfQuotaUsed = true
                // A quota message is the most useful one to show if everything fails.
                if (failure?.kind != ErrorKind.QUOTA) failure = error
            }
        }
        throw failure ?: EngineException(ErrorKind.UNSUPPORTED)
    }
}
