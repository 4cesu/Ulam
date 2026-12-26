package io.github.x4cesu.ulam.kit

import java.io.File
import java.io.IOException
import java.nio.file.Files
import java.nio.file.StandardCopyOption
import java.security.GeneralSecurityException
import java.util.Base64
import java.util.UUID
import javax.crypto.Cipher
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.SecretKeySpec

/** Keeps the pictures of the app. Every file gets a random name. */
interface FileVault {
    fun add(bytes: ByteArray): String

    /** Null when the file is gone or cannot be opened. */
    fun read(name: String): ByteArray?
    fun delete(name: String)
    fun names(): Set<String>

    /** Deletes files that nothing uses. Young ones may belong to a form that is still open. */
    fun deleteUnused(used: Set<String>, olderThanMillis: Long = DAY_MILLIS)

    companion object {
        const val DAY_MILLIS = 24 * 60 * 60 * 1000L
    }
}

open class PlainVault(private val folder: File) : FileVault {
    override fun add(bytes: ByteArray): String {
        folder.mkdirs()
        val name = UUID.randomUUID().toString()
        writeWhole(File(folder, name), seal(name, bytes))
        return name
    }

    override fun read(name: String): ByteArray? {
        val file = file(name) ?: return null
        return try {
            unseal(name, file.readBytes())
        } catch (_: IOException) {
            null
        }
    }

    override fun delete(name: String) {
        file(name)?.delete()
    }

    override fun names(): Set<String> = folder.list().orEmpty().toSet()

    override fun deleteUnused(used: Set<String>, olderThanMillis: Long) {
        val limit = System.currentTimeMillis() - olderThanMillis
        folder.listFiles().orEmpty().filter { it.name !in used && it.lastModified() <= limit }.forEach(File::delete)
    }

    /** Names come from the database or a backup, so a path is never accepted. */
    private fun file(name: String) = if (NAME.matches(name)) File(folder, name) else null

    protected open fun seal(name: String, bytes: ByteArray): ByteArray = bytes
    protected open fun unseal(name: String, bytes: ByteArray): ByteArray? = bytes

    private companion object {
        val NAME = Regex("[0-9a-f-]{36}")
    }
}

/** Every file is encrypted, and tied to its own name so that files cannot be swapped. */
class EncryptedVault(folder: File, private val key: DataKey) : PlainVault(folder) {
    override fun seal(name: String, bytes: ByteArray) = key.lock(bytes, name)
    override fun unseal(name: String, bytes: ByteArray) = key.open(bytes, name)
}

/** The key was made on another device, or Android lost it. The data can only come back from a backup. */
class KeyLostException : AppException("This device can no longer open your data.")

/** One random key for all data. It is stored locked by [secrets], because Android's own key store is slow for large files. */
class DataKey(private val file: File, private val secrets: SecretBox) {
    private var loaded: SecretKey? = null
    private val key: SecretKey @Synchronized get() = loaded ?: loadOrCreate().also { loaded = it }

    /** Throws [KeyLostException] when the saved key cannot be opened. */
    fun check() {
        key
    }

    /** Only after all data was deleted. The next use makes a new key. */
    @Synchronized
    fun reset() {
        file.delete()
        loaded = null
    }

    fun lock(bytes: ByteArray, label: String = ""): ByteArray {
        val nonce = randomBytes(NONCE_BYTES)
        val cipher = Cipher.getInstance(AES_GCM)
        cipher.init(Cipher.ENCRYPT_MODE, key, GCMParameterSpec(TAG_BITS, nonce))
        cipher.updateAAD(label.encodeToByteArray())
        return nonce + cipher.doFinal(bytes)
    }

    fun open(bytes: ByteArray, label: String = ""): ByteArray? = try {
        if (bytes.size <= NONCE_BYTES) {
            null
        } else {
            val cipher = Cipher.getInstance(AES_GCM)
            cipher.init(Cipher.DECRYPT_MODE, key, GCMParameterSpec(TAG_BITS, bytes, 0, NONCE_BYTES))
            cipher.updateAAD(label.encodeToByteArray())
            cipher.doFinal(bytes, NONCE_BYTES, bytes.size - NONCE_BYTES)
        }
    } catch (_: GeneralSecurityException) {
        null
    }

    fun lockText(text: String): String = Base64.getEncoder().encodeToString(lock(text.encodeToByteArray(), TEXT))

    fun openText(locked: String): String? = try {
        open(Base64.getDecoder().decode(locked), TEXT)?.decodeToString()
    } catch (_: IllegalArgumentException) {
        null
    }

    /** An unreadable key is never replaced, because that would make existing files useless for good. */
    private fun loadOrCreate(): SecretKey {
        if (file.exists()) {
            val saved = secrets.open(file.readText()) ?: throw KeyLostException()
            return SecretKeySpec(Base64.getDecoder().decode(saved), "AES")
        }
        val bytes = randomBytes(32)
        file.absoluteFile.parentFile?.mkdirs()
        writeWhole(file, secrets.lock(Base64.getEncoder().encodeToString(bytes)).encodeToByteArray())
        return SecretKeySpec(bytes, "AES")
    }

    private companion object {
        const val TEXT = "text"
    }
}

/** Never leaves half a file behind. */
internal fun writeWhole(target: File, bytes: ByteArray) {
    val part = File(target.path + ".part")
    try {
        part.outputStream().use {
            it.write(bytes)
            it.fd.sync()
        }
        Files.move(part.toPath(), target.toPath(), StandardCopyOption.ATOMIC_MOVE)
    } catch (e: IOException) {
        part.delete()
        throw AppException("There is not enough free space to save this.", e)
    }
}
