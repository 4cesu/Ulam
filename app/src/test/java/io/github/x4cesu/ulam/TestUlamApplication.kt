package io.github.x4cesu.ulam

import io.github.x4cesu.ulam.kit.SecretBox
import java.util.Base64

/** Robolectric picks this class by its name. Its Android has no Keystore. */
class TestUlamApplication : UlamApplication() {
    override fun secrets(): SecretBox = FakeSecrets()
}

/** Not secret at all, but it can lose its key like a real one. */
class FakeSecrets(var lost: Boolean = false) : SecretBox {
    override fun lock(text: String): String = Base64.getEncoder().encodeToString(text.encodeToByteArray())
    override fun open(locked: String): String? = if (lost) null else Base64.getDecoder().decode(locked).decodeToString()
}
