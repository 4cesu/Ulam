package io.github.x4cesu.ulam

import io.github.x4cesu.ulam.ai.AiClient
import io.github.x4cesu.ulam.kit.SecretBox
import java.util.Base64
import okhttp3.OkHttpClient
import okhttp3.Protocol
import okhttp3.Response
import okhttp3.ResponseBody.Companion.toResponseBody

/** Robolectric picks this class by its name. Its Android has no Keystore. */
class TestUlamApplication : UlamApplication() {
    /** What the pretend AI answers, first to last. */
    val aiAnswers = ArrayDeque<Pair<Int, String>>()
    val aiAsked = mutableListOf<String>()
    override fun aiClient() = AiClient(
        OkHttpClient.Builder().addInterceptor { chain ->
            aiAsked += chain.request().url.toString()
            val (code, body) = aiAnswers.removeFirst()
            Response.Builder().request(chain.request()).protocol(Protocol.HTTP_1_1).code(code).message("").body(body.toResponseBody()).build()
        }.build(),
    )

    override fun secrets(): SecretBox = FakeSecrets()
}

/** Not secret at all, but it can lose its key like a real one. */
class FakeSecrets(var lost: Boolean = false) : SecretBox {
    override fun lock(text: String): String = Base64.getEncoder().encodeToString(text.encodeToByteArray())
    override fun open(locked: String): String? = if (lost) null else Base64.getDecoder().decode(locked).decodeToString()
}
