package io.github.x4cesu.ulam.kit

import java.io.IOException
import java.io.InputStream
import java.io.OutputStream
import java.nio.ByteBuffer
import java.security.GeneralSecurityException
import javax.crypto.Cipher
import javax.crypto.SecretKey
import javax.crypto.SecretKeyFactory
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.PBEKeySpec
import javax.crypto.spec.SecretKeySpec

/*
 * A password-protected file: magic, PBKDF2 rounds, salt and nonce start, then pieces of 1 MB, each sealed with AES-256-GCM.
 * The nonce of a piece holds its number and whether it is the last, so pieces cannot be removed, moved or cut off.
 */
private val MAGIC = "SEALED01".encodeToByteArray()
private const val ROUNDS = 600_000
private const val MAX_ROUNDS = 5_000_000
private const val SALT_BYTES = 16
private const val PREFIX_BYTES = 7
private const val PIECE = 1024 * 1024
private const val TAG_BYTES = TAG_BITS / 8
internal val SEALED_HEADER_BYTES = MAGIC.size + Int.SIZE_BYTES + SALT_BYTES + PREFIX_BYTES

class WrongPasswordException : AppException("That password does not open this backup. Check it and try again.")

/** The file was changed, cut off or damaged. */
class SealBrokenException(cause: Throwable? = null) : IOException("The sealed file is damaged", cause)

fun isSealed(start: ByteArray) = start.size >= MAGIC.size && start.copyOf(MAGIC.size).contentEquals(MAGIC)

class SealedOutput(private val out: OutputStream, password: String, rounds: Int = ROUNDS) : OutputStream() {
    private val salt = randomBytes(SALT_BYTES)
    private val prefix = randomBytes(PREFIX_BYTES)
    private val header = ByteBuffer.allocate(SEALED_HEADER_BYTES).put(MAGIC).putInt(rounds).put(salt).put(prefix).array()
    private val key = deriveKey(password, salt, rounds)
    private val piece = ByteArray(PIECE)
    private var filled = 0
    private var number = 0
    private var closed = false

    init {
        out.write(header)
    }

    override fun write(byte: Int) = write(byteArrayOf(byte.toByte()), 0, 1)

    override fun write(bytes: ByteArray, offset: Int, length: Int) {
        var from = offset
        var left = length
        while (left > 0) {
            // A full piece waits, because only the next byte shows that it is not the last one.
            if (filled == PIECE) flushPiece(last = false)
            val count = minOf(left, PIECE - filled)
            bytes.copyInto(piece, filled, from, from + count)
            filled += count
            from += count
            left -= count
        }
    }

    override fun close() {
        if (closed) return
        closed = true
        out.use { flushPiece(last = true) }
    }

    private fun flushPiece(last: Boolean) {
        val cipher = pieceCipher(Cipher.ENCRYPT_MODE, key, header, prefix, number++, last)
        out.write(cipher.doFinal(piece, 0, filled))
        filled = 0
    }
}

/** Throws [WrongPasswordException] at once when the first piece does not open. */
class SealedInput(private val input: InputStream, password: String) : InputStream() {
    private val header = input.readUpTo(SEALED_HEADER_BYTES)
    private val prefix: ByteArray
    private val key: SecretKey
    private var next: ByteArray
    private var piece = ByteArray(0)
    private var position = 0
    private var number = 0
    private var finished = false

    init {
        if (header.size < SEALED_HEADER_BYTES || !isSealed(header)) throw SealBrokenException()
        val reader = ByteBuffer.wrap(header, MAGIC.size, header.size - MAGIC.size)
        val rounds = reader.getInt()
        if (rounds !in 1..MAX_ROUNDS) throw SealBrokenException()
        val salt = ByteArray(SALT_BYTES).also(reader::get)
        prefix = ByteArray(PREFIX_BYTES).also(reader::get)
        key = deriveKey(password, salt, rounds)
        next = input.readUpTo(PIECE + TAG_BYTES)
        try {
            openPiece()
        } catch (_: SealBrokenException) {
            throw WrongPasswordException()
        }
    }

    override fun read(): Int {
        val one = ByteArray(1)
        return if (read(one, 0, 1) < 0) -1 else one[0].toInt() and 0xFF
    }

    override fun read(bytes: ByteArray, offset: Int, length: Int): Int {
        if (length == 0) return 0
        while (position == piece.size) {
            if (finished) return -1
            openPiece()
        }
        val count = minOf(length, piece.size - position)
        piece.copyInto(bytes, offset, position, position + count)
        position += count
        return count
    }

    override fun close() = input.close()

    private fun openPiece() {
        val current = next
        next = if (current.size == PIECE + TAG_BYTES) input.readUpTo(PIECE + TAG_BYTES) else ByteArray(0)
        val last = next.isEmpty()
        piece = try {
            pieceCipher(Cipher.DECRYPT_MODE, key, header, prefix, number++, last).doFinal(current)
        } catch (e: GeneralSecurityException) {
            throw SealBrokenException(e)
        }
        position = 0
        finished = last
    }
}

private fun pieceCipher(mode: Int, key: SecretKey, header: ByteArray, prefix: ByteArray, number: Int, last: Boolean): Cipher {
    val nonce = ByteBuffer.allocate(NONCE_BYTES).put(prefix).putInt(number).put(if (last) 1 else 0).array()
    return Cipher.getInstance(AES_GCM).apply {
        init(mode, key, GCMParameterSpec(TAG_BITS, nonce))
        updateAAD(header)
    }
}

private fun deriveKey(password: String, salt: ByteArray, rounds: Int): SecretKey {
    val spec = PBEKeySpec(password.toCharArray(), salt, rounds, 256)
    try {
        return SecretKeySpec(SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256").generateSecret(spec).encoded, "AES")
    } finally {
        spec.clearPassword()
    }
}

/** Fewer bytes than [size] only at the end of the stream. */
internal fun InputStream.readUpTo(size: Int): ByteArray {
    val bytes = ByteArray(size)
    var filled = 0
    while (filled < size) {
        val count = read(bytes, filled, size - filled)
        if (count < 0) return bytes.copyOf(filled)
        filled += count
    }
    return bytes
}
