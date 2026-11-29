package com.amineamjf.noorstudio

import android.app.Application
import android.net.Uri
import android.util.Base64
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.amineamjf.noorstudio.data.HistoryItem
import com.amineamjf.noorstudio.data.HistoryStore
import com.amineamjf.noorstudio.data.Images
import com.amineamjf.noorstudio.data.Settings
import com.amineamjf.noorstudio.engine.AspectRatio
import com.amineamjf.noorstudio.engine.CloudflareEngine
import com.amineamjf.noorstudio.engine.EngineException
import com.amineamjf.noorstudio.engine.EngineId
import com.amineamjf.noorstudio.engine.GradioEngine
import com.amineamjf.noorstudio.engine.HordeEngine
import com.amineamjf.noorstudio.engine.ImageEngine
import com.amineamjf.noorstudio.engine.ImageRequest
import com.amineamjf.noorstudio.engine.Progress
import com.amineamjf.noorstudio.engine.Router
import com.amineamjf.noorstudio.engine.Spaces
import com.amineamjf.noorstudio.engine.defaultHttpClient
import com.amineamjf.noorstudio.engine.toEngineException
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlin.random.Random

sealed class Screen {
    data object Home : Screen()
    data object Studio : Screen()
    data object History : Screen()
    data object Settings : Screen()
    data class Detail(val id: String) : Screen()
}

data class Running(val engine: EngineId, val progress: Progress, val startedAt: Long)

class MainViewModel(app: Application) : AndroidViewModel(app) {
    val settings = Settings(app)
    private val store = HistoryStore(app)
    private val http = defaultHttpClient()

    private val backStack = mutableStateListOf<Screen>(Screen.Home)
    val screen: Screen get() = backStack.last()
    val canGoBack: Boolean get() = backStack.size > 1

    var isEdit by mutableStateOf(false)
        private set
    var prompt by mutableStateOf("")
    var aspect by mutableStateOf(AspectRatio.SQUARE)
    var keepIdentity by mutableStateOf(true)
    /** null means automatic. */
    var engine by mutableStateOf<EngineId?>(null)
    val inputs = mutableStateListOf<Uri>()

    var running by mutableStateOf<Running?>(null)
        private set
    var error by mutableStateOf<EngineException?>(null)
        private set
    var result by mutableStateOf<HistoryItem?>(null)
        private set
    var history by mutableStateOf<List<HistoryItem>>(emptyList())
        private set

    private var job: Job? = null

    init { refreshHistory() }

    fun open(screen: Screen) { if (this.screen != screen) backStack.add(screen) }

    fun back() { if (canGoBack) backStack.removeAt(backStack.lastIndex) }

    fun startCreate() = startStudio(edit = false)

    fun startEdit(uris: List<Uri>) {
        if (uris.isEmpty()) return
        if (running != null) {
            open(Screen.Studio)
            return
        }
        startStudio(edit = true)
        inputs.addAll(uris.take(MAX_INPUTS))
    }

    private fun startStudio(edit: Boolean) {
        // A running generation keeps its own screen state.
        if (running == null) {
            if (isEdit != edit) prompt = ""
            isEdit = edit
            inputs.clear()
            result = null
            error = null
            aspect = if (edit) AspectRatio.ORIGINAL else AspectRatio.SQUARE
            engine?.let { if (!it.supports(edit)) engine = null }
        }
        open(Screen.Studio)
    }

    fun addInputs(uris: List<Uri>) {
        uris.forEach { if (inputs.size < MAX_INPUTS && it !in inputs) inputs.add(it) }
    }

    fun editAgain(item: HistoryItem) {
        if (running != null) return
        while (canGoBack) back()
        startEdit(listOf(Uri.fromFile(item.file)))
    }

    private fun create(id: EngineId): ImageEngine = when (id) {
        EngineId.HF_FLUX -> GradioEngine(id, Spaces.FLUX_URL, settings.hfToken, http)
        EngineId.HF_QWEN -> GradioEngine(id, Spaces.QWEN_URL, settings.hfToken, http)
        EngineId.CLOUDFLARE -> {
            if (!settings.cloudflareReady) {
                throw EngineException(com.amineamjf.noorstudio.engine.ErrorKind.AUTH, "Cloudflare")
            }
            CloudflareEngine(
                settings.cloudflareAccount, settings.cloudflareToken,
                decode = { Base64.decode(it, Base64.DEFAULT) }, client = http,
            )
        }
        EngineId.HORDE -> HordeEngine(
            settings.hordeKey, encode = { Base64.encodeToString(it, Base64.NO_WRAP) }, client = http,
        )
    }

    fun generate() {
        val text = prompt.trim()
        if (running != null || text.isEmpty() || (isEdit && inputs.isEmpty())) return
        val edit = isEdit
        val uris = inputs.toList()
        val ratio = aspect
        val keep = keepIdentity
        val order = engine?.let { listOf(it) } ?: Router.autoOrder(edit, settings.cloudflareReady)
        val seed = Random.nextInt(0, Int.MAX_VALUE)
        val startedAt = System.currentTimeMillis()
        error = null
        result = null
        running = Running(order.first(), Progress.Preparing, startedAt)
        job = viewModelScope.launch {
            try {
                val sources = withContext(Dispatchers.IO) {
                    uris.map { Images.readUri(getApplication(), it) }
                }
                val outcome = Router.run(
                    order = order,
                    create = ::create,
                    requestFor = { id ->
                        val maxSide = if (id == EngineId.CLOUDFLARE) 511 else 1024
                        val prepared = withContext(Dispatchers.Default) {
                            sources.take(id.maxImages).map { Images.prepare(it, maxSide) }
                        }
                        val full = if (edit && keep && id.canEdit) "$text. $KEEP_IDENTITY" else text
                        ImageRequest(full, prepared, ratio, seed)
                    },
                    onProgress = { id, progress ->
                        // Progress arrives from network threads.
                        viewModelScope.launch {
                            if (running?.startedAt == startedAt) running = Running(id, progress, startedAt)
                        }
                    },
                )
                result = withContext(Dispatchers.IO) {
                    store.add(outcome.image, text, outcome.engine.displayName, edit)
                }
                refreshHistory()
            } catch (e: CancellationException) {
                throw e
            } catch (e: Throwable) {
                error = e.toEngineException()
            } finally {
                if (running?.startedAt == startedAt) running = null
            }
        }
    }

    fun cancel() {
        job?.cancel()
        running = null
    }

    fun delete(item: HistoryItem) {
        if (result?.id == item.id) result = null
        viewModelScope.launch {
            withContext(Dispatchers.IO) { store.delete(item.id) }
            refreshHistory()
        }
    }

    private fun refreshHistory() {
        viewModelScope.launch { history = withContext(Dispatchers.IO) { store.list() } }
    }

    companion object {
        const val MAX_INPUTS = 3
        const val KEEP_IDENTITY =
            "Keep every person's face, identity, hairstyle and body shape, and all parts of the picture " +
                "that were not mentioned, exactly the same."
    }
}
