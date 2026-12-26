package io.github.x4cesu.ulam.ai

import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import io.github.x4cesu.ulam.FakeSecrets
import io.github.x4cesu.ulam.kit.AppException
import java.io.File
import java.time.Instant
import kotlinx.coroutines.runBlocking
import mockwebserver3.MockResponse
import mockwebserver3.MockWebServer
import okhttp3.Headers.Companion.headersOf
import okhttp3.OkHttpClient
import org.json.JSONObject
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class AiKeysTest {
    @get:Rule
    val folder = TemporaryFolder()

    private val server = MockWebServer()
    private var time = Instant.parse("2026-03-01T12:00:00Z").toEpochMilli()
    private val secrets = FakeSecrets()
    private val file by lazy { File(folder.root, "ai.preferences_pb") }

    /** Every address leads to the pretend service. */
    private val http = OkHttpClient.Builder().followRedirects(false).addInterceptor { chain ->
        chain.proceed(chain.request().newBuilder().url(server.url(chain.request().url.encodedPath)).build())
    }.build()
    private val keys by lazy { AiKeys(PreferenceDataStoreFactory.create { file }, secrets, AiClient(http) { time }, { time }, 0) }

    @Before
    fun start() = server.start()

    @After
    fun stop() = server.close()

    private fun addKeys(vararg services: AiService) = runBlocking {
        services.forEachIndexed { index, service -> keys.save(AiKey(0, service, "Key $index", "https://service$index.test/$index/", "model-$index", ""), "secret-$index") }
    }

    private fun reply(code: Int, body: String, vararg headers: String) = server.enqueue(MockResponse(code, headersOf(*headers), body))
    private fun answer(text: String) = reply(200, JSONObject("""{"choices":[{"message":{}}]}""").apply { getJSONArray("choices").getJSONObject(0).getJSONObject("message").put("content", text) }.toString())
    private fun error(message: String, code: String = "") = JSONObject().put("error", JSONObject().put("message", message).put("code", code)).toString()
    private fun ask() = runBlocking { keys.ask("system", "user") }
    private fun problem() = assertThrows(AppException::class.java) { ask() }.message.orEmpty()
    private fun key(index: Int) = runBlocking { keys.read()[index] }

    @Test
    fun `the key goes only to its service, in the format of that service`() {
        addKeys(AiService.Gemini)
        answer("hi")
        assertEquals("hi", ask())
        val request = server.takeRequest()
        assertEquals("/0/chat/completions", request.url.encodedPath)
        assertEquals("Bearer secret-0", request.headers["Authorization"])
        assertEquals("model-0", JSONObject(request.body!!.utf8()).getString("model"))
        runBlocking { keys.clear() }
        addKeys(AiService.Claude)
        reply(200, """{"content":[{"type":"thinking","thinking":"hm"},{"type":"text","text":"hi"}]}""")
        assertEquals("hi", ask())
        val second = server.takeRequest()
        assertEquals("secret-0", second.headers["x-api-key"])
        assertNull(second.headers["Authorization"])
    }

    @Test
    fun `an expired key, one without credit and one at its limit are passed over, and remembered`() {
        addKeys(AiService.OpenAi, AiService.OpenRouter, AiService.Gemini, AiService.Nvidia, AiService.Custom)
        reply(401, error("Key expired"))
        reply(402, error("Insufficient credits"))
        reply(429, error("slow down"), "Retry-After", "90")
        reply(404, error("No such model"))
        answer("last one works")
        val asked = mutableListOf<String>()
        assertEquals("last one works", runBlocking { keys.ask("system", "user") { asked += it.label } })
        assertEquals(List(5) { "Key $it" }, asked)
        assertEquals(listOf(KeyStatus.Invalid, KeyStatus.OutOfCredit, KeyStatus.Resting, KeyStatus.PickModel, KeyStatus.Ready), List(5) { key(it).status })
        assertEquals(time + 90_000, key(2).restingUntil)
        answer("straight to the last")
        ask()
        assertEquals(6, server.requestCount)
        time += 91_000
        answer("rested")
        assertEquals("rested", ask())
        assertEquals(KeyStatus.Ready, key(2).status)
    }

    @Test
    fun `without a time from the service the rest doubles up to an hour`() {
        addKeys(AiService.Nvidia)
        val rests = List(8) {
            reply(429, error("slow down"))
            assertTrue(problem().contains("ready at"))
            val rest = key(0).restingUntil!! - time
            time += rest
            rest / 60_000
        }
        assertEquals(listOf(1L, 2, 4, 8, 16, 32, 60, 60), rests)
    }

    @Test
    fun `a service that is down is asked twice, but no internet says nothing about a key`() {
        addKeys(AiService.OpenAi, AiService.Gemini)
        reply(503, "<html>oops</html>")
        reply(200, "not json")
        answer("ok")
        assertEquals("ok", ask())
        assertEquals(KeyStatus.Resting, key(0).status)
        server.close()
        assertTrue(problem().contains("internet") || problem().contains("ready at"))
        assertEquals(KeyStatus.Ready, key(1).status)
    }

    @Test
    fun `a request that two services refuse is not sent to all keys`() {
        addKeys(AiService.Claude, AiService.Nvidia, AiService.Custom)
        repeat(3) { reply(400, error("bad request")) }
        assertTrue(problem().contains("bad request"))
        assertEquals(2, server.requestCount)
    }

    @Test
    fun `keys that are off or cannot be opened are never sent, and redirects are not followed`() {
        assertTrue(problem().contains("Add an AI key"))
        addKeys(AiService.OpenAi, AiService.Claude)
        runBlocking { keys.enable(1, false) }
        reply(302, "", "Location", "/elsewhere")
        problem()
        assertEquals(1, server.requestCount)
        secrets.lost = true
        problem()
        assertEquals(1, server.requestCount)
        assertEquals(KeyStatus.Invalid, key(1).status)
    }

    @Test
    fun `the stored file and the texts of these classes do not show a key`() {
        addKeys(AiService.OpenAi)
        assertFalse(file.readBytes().decodeToString().contains("secret-0"))
        assertFalse("${AiTarget(AiService.OpenAi, "x", "secret-0")} ${KeyForm(secret = "secret-0")} ${key(0)}".contains("secret-0"))
    }

    @Test
    fun `adding a key finds a light model, and offers others when that one fails`() = runBlocking {
        val editor = KeyEditor(keys, null)
        assertFalse(editor.connect())
        assertTrue(editor.form.problem!!.contains("Paste"))
        editor.edit { it.copy(secret = "abc") }
        val list = """{"data":[{"id":"models/gemini-3.5-flash-lite"},{"id":"models/gemini-9-pro"},{"id":"text-embedding-3"}]}"""
        reply(200, list)
        reply(404, error("no longer available"))
        reply(200, list)
        assertFalse(editor.connect())
        assertEquals(listOf("gemini-9-pro"), editor.form.matches(8))
        assertTrue(editor.form.problem!!.contains("no longer available"))
        editor.edit { it.copy(model = "gemini-9-pro", models = null) }
        answer("OK")
        assertTrue(editor.connect())
        assertEquals("gemini-9-pro" to "Google Gemini", key(0).model to key(0).label)
        assertEquals("abc", keys.unlock(key(0)))

        val off = KeyEditor(keys, key(0))
        keys.enable(1, false)
        answer("OK")
        assertTrue(off.connect())
        assertFalse("switched off while the form was open", key(0).enabled)
        keys.enable(1, true)

        val again = KeyEditor(keys, key(0))
        again.edit { it.copy(label = "Mine", secret = "new") }
        reply(401, error("bad"))
        assertFalse(again.connect())
        assertTrue(again.form.canSaveAnyway)
        assertEquals("the old key is kept until a save", "abc", keys.unlock(key(0)))
    }

    @Test
    fun `a saved key is not sent to another address`() = runBlocking {
        keys.save(AiKey(0, AiService.Custom, "Own", "https://good.example/v1/", "m", ""), "abc")
        val editor = KeyEditor(keys, key(0))
        editor.edit { it.copy(address = "https://bad.example/v1") }
        assertFalse(editor.connect())
        assertTrue(editor.form.problem!!.contains("again"))
        assertEquals(0, server.requestCount)
        assertNull(KeyEditor.cleanAddress("http://good.example/v1"))
        assertEquals("https://good.example/v1/", KeyEditor.cleanAddress(" https://good.example/v1/chat/completions "))
    }

    @Test
    fun `the newest light model is recommended`() {
        fun best(service: AiService, vararg models: String) = service.recommended(models.toList())
        assertEquals("gemini-3.5-flash-lite", best(AiService.Gemini, "gemini-3.8-flash", "gemini-2.5-flash-lite", "gemini-3.5-flash-lite", "gemini-4-flash-lite-preview"))
        assertEquals("gpt-5.10-mini", best(AiService.OpenAi, "gpt-5.10-mini", "gpt-5.9-mini", "gpt-5-mini"))
        assertEquals("claude-haiku-5-5", best(AiService.Claude, "claude-opus-5-6", "claude-haiku-4-5-20251001", "claude-haiku-5-5"))
        assertNull(best(AiService.Custom, "gemini-4-carbon"))
    }
}
