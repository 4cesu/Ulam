package io.github.x4cesu.ulam.kit

import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import java.security.GeneralSecurityException
import java.security.KeyStore
import java.security.SecureRandom
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.util.Base64
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

/** The clock, so tests can set it. */
interface TimeSource {
    fun now(): Instant
    fun zone(): ZoneId
    fun today(): LocalDate = now().atZone(zone()).toLocalDate()
}

object DeviceTime : TimeSource {
    override fun now(): Instant = Instant.now()
    override fun zone(): ZoneId = ZoneId.systemDefault()
}

/** The user asked for something that is not possible. [message] is shown as it is. */
open class AppException(message: String, cause: Throwable? = null) : Exception(message, cause)

/** A finished change that can be taken back. */
class Undo(val message: String, val run: suspend () -> Unit)

internal const val AES_GCM = "AES/GCM/NoPadding"
internal const val TAG_BITS = 128
internal const val NONCE_BYTES = 12

fun randomBytes(size: Int) = ByteArray(size).also(SecureRandom()::nextBytes)

/** Locks short texts so that only this app on this device can open them. */
interface SecretBox {
    fun lock(text: String): String

    /** Null when the text cannot be opened on this device. */
    fun open(locked: String): String?
}

/** The key never leaves Android's Keystore, and does not depend on fingerprints. */
class KeystoreSecretBox : SecretBox {
    override fun lock(text: String): String {
        val cipher = Cipher.getInstance(AES_GCM)
        cipher.init(Cipher.ENCRYPT_MODE, existingKey() ?: createKey())
        return Base64.getEncoder().encodeToString(cipher.iv + cipher.doFinal(text.encodeToByteArray()))
    }

    override fun open(locked: String): String? = try {
        val bytes = Base64.getDecoder().decode(locked)
        existingKey()?.let { key ->
            val cipher = Cipher.getInstance(AES_GCM)
            cipher.init(Cipher.DECRYPT_MODE, key, GCMParameterSpec(TAG_BITS, bytes, 0, NONCE_BYTES))
            cipher.doFinal(bytes, NONCE_BYTES, bytes.size - NONCE_BYTES).decodeToString()
        }
    } catch (_: GeneralSecurityException) {
        null
    } catch (_: IllegalArgumentException) {
        null
    }

    private fun existingKey() = KeyStore.getInstance(STORE).apply { load(null) }.getKey(ALIAS, null) as? SecretKey

    private fun createKey(): SecretKey = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, STORE).run {
        init(
            KeyGenParameterSpec.Builder(ALIAS, KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT)
                .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                .setKeySize(256)
                .build(),
        )
        generateKey()
    }

    private companion object {
        const val STORE = "AndroidKeyStore"
        const val ALIAS = "app-secrets"
    }
}
