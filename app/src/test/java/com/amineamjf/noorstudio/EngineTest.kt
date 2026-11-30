package com.amineamjf.noorstudio

import com.amineamjf.noorstudio.data.HistoryStore
import com.amineamjf.noorstudio.engine.AspectRatio
import com.amineamjf.noorstudio.engine.CloudflareEngine
import com.amineamjf.noorstudio.engine.EngineException
import com.amineamjf.noorstudio.engine.EngineId
import com.amineamjf.noorstudio.engine.ErrorKind
import com.amineamjf.noorstudio.engine.GradioEngine
import com.amineamjf.noorstudio.engine.HordeEngine
import com.amineamjf.noorstudio.engine.ImageEngine
import com.amineamjf.noorstudio.engine.ImageRequest
import com.amineamjf.noorstudio.engine.InputImage
import com.amineamjf.noorstudio.engine.Progress
import com.amineamjf.noorstudio.engine.Router
import com.amineamjf.noorstudio.engine.Size
import com.amineamjf.noorstudio.engine.sizeFor
import com.amineamjf.noorstudio.engine.toEngineException
import kotlinx.coroutines.runBlocking
import okhttp3.mockwebserver.Dispatcher
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import okhttp3.mockwebserver.RecordedRequest
import okio.Buffer
import org.json.JSONArray
import org.json.JSONObject
import org.junit.After
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.net.UnknownHostException
import java.util.Base64

private val PNG = byteArrayOf(0x89.toByte(), 'P'.code.toByte(), 'N'.code.toByte(), 'G'.code.toByte()) + ByteArray(20)

private const val INFO = """{"named_endpoints":{
 "/update":{"parameters":[{"parameter_name":"mode","component":"Radio"}]},
 "/infer":{"parameters":[
  {"parameter_name":"prompt","component":"Textbox","parameter_has_default":false},
  {"parameter_name":"input_images","component":"Gallery","parameter_has_default":true,"parameter_default":null},
  {"parameter_name":"mode_choice","component":"Radio","parameter_has_default":true,"parameter_default":"Distilled (4 steps)"},
  {"parameter_name":"seed","component":"Slider","parameter_has_default":true,"parameter_default":0},
  {"parameter_name":"randomize_seed","component":"Checkbox","parameter_has_default":true,"parameter_default":true},
  {"parameter_name":"width","component":"Slider","parameter_has_default":true,"parameter_default":1024},
  {"parameter_name":"height","component":"Slider","parameter_has_default":true,"parameter_default":1024},
  {"parameter_name":"prompt_upsampling","component":"Checkbox","parameter_has_default":true,"parameter_default":true}
 ]}}}"""

class EngineTest {
    @get:Rule val folder = TemporaryFolder()
    private val server = MockWebServer()
    private lateinit var base: String

    @Before fun start() {
        server.start()
        base = server.url("/").toString().removeSuffix("/")
    }

    @After fun stop() = server.shutdown()

    private fun image() = MockResponse().setBody(Buffer().write(PNG))

    private fun gradio(stream: String, onRequest: (RecordedRequest) -> Unit = {}) {
        server.dispatcher = object : Dispatcher() {
            override fun dispatch(request: RecordedRequest): MockResponse {
                onRequest(request)
                val path = request.path.orEmpty()
                return when {
                    path.endsWith("/gradio_api/info") -> MockResponse().setBody(INFO)
                    path.endsWith("/upload") -> MockResponse().setBody("""["/tmp/a.jpg"]""")
                    path.endsWith("/config") ->
                        MockResponse().setBody("""{"dependencies":[{"id":0,"api_name":"update"},{"id":6,"api_name":"infer"}]}""")
                    path.endsWith("/queue/join") -> MockResponse().setBody("""{"event_id":"e1"}""")
                    path.contains("/queue/data?session_hash=") -> MockResponse().setBody(stream)
                    path.endsWith("/out.png") -> image()
                    else -> MockResponse().setResponseCode(404)
                }
            }
        }
    }

    private fun failure(block: suspend () -> Unit): EngineException {
        try {
            runBlocking { block() }
        } catch (e: Exception) {
            return e.toEngineException()
        }
        throw AssertionError("Expected a failure")
    }

    @Test fun sizes() {
        assertEquals(Size(1024, 1024), sizeFor(1f, 1024, 8, 256))
        assertEquals(Size(576, 1024), sizeFor(9f / 16f, 1024, 8, 256))
        assertEquals(Size(640, 320), sizeFor(10f, 640, 64, 320))
    }

    @Test fun gradioEditUploadsThePictureAndReturnsTheResult() {
        var sent: JSONArray? = null
        var auth: String? = null
        val stream = "data: {\"msg\":\"estimation\",\"rank\":0,\"rank_eta\":6.9}\n\n" +
            "data: {\"msg\":\"process_starts\"}\n\n" +
            "data: {\"msg\":\"process_completed\",\"success\":true," +
            "\"output\":{\"data\":[{\"url\":\"$base/out.png\"},5]}}\n\n"
        gradio(stream) {
            if (it.path!!.endsWith("/queue/join")) {
                val body = JSONObject(it.body.clone().readUtf8())
                assertEquals(6, body.getInt("fn_index"))
                sent = body.getJSONArray("data")
                auth = it.getHeader("Authorization")
            }
        }
        val request = ImageRequest("make it blue", listOf(InputImage(PNG, 800, 600)), AspectRatio.ORIGINAL, 42)
        val result = runBlocking { GradioEngine(EngineId.HF_FLUX, base, "hf_test").run(request) {} }
        assertArrayEquals(PNG, result)
        val data = sent!!
        assertEquals("make it blue", data.getString(0))
        assertEquals("/tmp/a.jpg", data.getJSONArray(1).getJSONObject(0).getJSONObject("image").getString("path"))
        assertEquals("Distilled (4 steps)", data.getString(2))
        assertEquals(42, data.getInt(3))
        assertEquals(false, data.getBoolean(4))
        assertEquals(1024, data.getInt(5))
        assertEquals(768, data.getInt(6))
        assertEquals(false, data.getBoolean(7))
        assertEquals("Bearer hf_test", auth)
    }

    @Test fun gradioQuotaIsRecognised() {
        // Message recorded from the real service on 2026-11-30.
        gradio(
            """data: {"msg":"process_completed","output":{"error":"You have exceeded your ZeroGPU runs limit. Authenticate with a Hugging Face token for more quota","visible":true,"title":"ZeroGPU quota exceeded"},"success":false,"title":"ZeroGPU quota exceeded"}""" + "\n\n",
        )
        val e = failure { GradioEngine(EngineId.HF_FLUX, base).run(ImageRequest("x")) {} }
        assertEquals(ErrorKind.QUOTA, e.kind)
        assertTrue(e.detail.contains("runs limit"))
    }

    @Test fun gradioContentFilterIsRecognised() {
        gradio(
            """data: {"msg":"process_completed","output":{"error":"This request was blocked by our content filter.","title":"Error"},"success":false}""" + "\n\n",
        )
        assertEquals(ErrorKind.CENSORED, failure { GradioEngine(EngineId.HF_FLUX, base).run(ImageRequest("x")) {} }.kind)
    }

    @Test fun gradioHiddenErrorAndBrokenStream() {
        gradio("data: {\"msg\":\"process_completed\",\"output\":{\"error\":null},\"success\":false}\n\n")
        assertEquals(ErrorKind.UNAVAILABLE, failure { GradioEngine(EngineId.HF_FLUX, base).run(ImageRequest("x")) {} }.kind)
        gradio("data: {\"msg\":\"heartbeat\"}\n\n")
        assertEquals(ErrorKind.UNAVAILABLE, failure { GradioEngine(EngineId.HF_FLUX, base).run(ImageRequest("x")) {} }.kind)
    }

    @Test fun sleepingSpaceIsUnavailable() {
        server.enqueue(MockResponse().setResponseCode(503))
        val e = failure { GradioEngine(EngineId.HF_FLUX, base).run(ImageRequest("x")) {} }
        assertEquals(ErrorKind.UNAVAILABLE, e.kind)
    }

    private fun horde(pollMillis: Long = 5) =
        HordeEngine("", { Base64.getEncoder().encodeToString(it) }, baseUrl = base, pollMillis = pollMillis)

    @Test fun hordeWaitsInQueueThenDownloadsWithoutLeakingTheKey() {
        server.enqueue(MockResponse().setResponseCode(202).setBody("""{"id":"j"}"""))
        server.enqueue(MockResponse().setBody("""{"done":false,"queue_position":3,"wait_time":9}"""))
        server.enqueue(MockResponse().setResponseCode(429))
        server.enqueue(MockResponse().setBody("""{"done":true}"""))
        server.enqueue(MockResponse().setBody("""{"generations":[{"img":"$base/i.png"}]}"""))
        server.enqueue(image())
        val states = mutableListOf<Progress>()
        val result = runBlocking { horde().run(ImageRequest("x")) { states.add(it) } }
        assertArrayEquals(PNG, result)
        assertTrue(Progress.Queued(3, 9) in states)
        val first = server.takeRequest()
        assertEquals("0000000000", first.getHeader("apikey"))
        repeat(4) { server.takeRequest() }
        assertEquals(null, server.takeRequest().getHeader("apikey"))
    }

    @Test fun hordeImpossibleJobIsCancelledOnTheServer() {
        server.enqueue(MockResponse().setResponseCode(202).setBody("""{"id":"j"}"""))
        server.enqueue(MockResponse().setBody("""{"done":false,"is_possible":false}"""))
        server.enqueue(MockResponse().setBody("{}"))
        assertEquals(ErrorKind.UNAVAILABLE, failure { horde().run(ImageRequest("x")) {} }.kind)
        repeat(2) { server.takeRequest() }
        assertEquals("DELETE", server.takeRequest().method)
    }

    @Test fun hordeSendsImageToImageFields() {
        val body = horde().body(ImageRequest("x", listOf(InputImage(PNG, 1000, 1000)), AspectRatio.ORIGINAL))
        assertEquals("img2img", body.getString("source_processing"))
        assertTrue(body.getJSONObject("params").has("denoising_strength"))
        assertEquals(512, body.getJSONObject("params").getInt("width"))
    }

    private fun cloudflare() = CloudflareEngine(
        "0123456789abcdef0123456789abcdef", "t", { Base64.getDecoder().decode(it) }, baseUrl = base,
    )

    @Test fun cloudflareDecodesTheImage() {
        val encoded = Base64.getEncoder().encodeToString(PNG)
        server.enqueue(MockResponse().setBody("""{"success":true,"result":{"image":"$encoded"}}"""))
        assertArrayEquals(PNG, runBlocking { cloudflare().run(ImageRequest("x")) {} })
    }

    @Test fun cloudflareDailyLimit() {
        server.enqueue(
            MockResponse().setResponseCode(429)
                .setBody("""{"errors":[{"message":"you have used up your daily free allocation of 10,000 neurons"}]}"""),
        )
        assertEquals(ErrorKind.QUOTA, failure { cloudflare().run(ImageRequest("x")) {} }.kind)
    }

    private class Fake(override val id: EngineId, val error: Exception?) : ImageEngine {
        override suspend fun run(request: ImageRequest, onProgress: (Progress) -> Unit): ByteArray =
            if (error != null) throw error else PNG
    }

    private fun route(isEdit: Boolean, errors: Map<EngineId, Exception>, tried: MutableList<EngineId>) = runBlocking {
        Router.run(
            Router.autoOrder(isEdit, cloudflareReady = true),
            { tried.add(it); Fake(it, errors[it]) },
            { ImageRequest("x") },
            { _, _ -> },
        )
    }

    @Test fun editingNeverFallsBackToHorde() {
        assertTrue(EngineId.HORDE !in Router.autoOrder(isEdit = true, cloudflareReady = true))
    }

    @Test fun quotaFallsBackToCloudflare() {
        val tried = mutableListOf<EngineId>()
        val out = route(true, mapOf(EngineId.HF_FLUX to EngineException(ErrorKind.QUOTA)), tried)
        assertEquals(EngineId.CLOUDFLARE, out.engine)
        assertEquals(listOf(EngineId.HF_FLUX, EngineId.CLOUDFLARE), tried)
    }

    @Test fun noNetworkStopsImmediately() {
        val tried = mutableListOf<EngineId>()
        val e = failure { route(false, mapOf(EngineId.HF_FLUX to UnknownHostException("h")), tried) }
        assertEquals(ErrorKind.NO_NETWORK, e.kind)
        assertEquals(1, tried.size)
    }

    @Test fun historyKeepsAndDeletesPictures() {
        val store = HistoryStore(folder.newFolder("h"))
        val a = store.add(PNG, "a", "engine", false)
        store.add(PNG, "b", "engine", true)
        assertEquals(listOf("b", "a"), store.list().map { it.prompt })
        store.delete(a.id)
        assertEquals(listOf("b"), store.list().map { it.prompt })
        assertTrue(!a.file.exists())
    }
}
