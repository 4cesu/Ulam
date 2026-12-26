package io.github.x4cesu.ulam.kit

import io.github.x4cesu.ulam.FakeSecrets
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.IOException
import kotlin.random.Random
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

private const val MB = 1024 * 1024

class SealTest {
    @get:Rule
    val folder = TemporaryFolder()

    private fun seal(bytes: ByteArray, password: String = "a good password") =
        ByteArrayOutputStream().also { out -> SealedOutput(out, password, rounds = 10).use { it.write(bytes) } }.toByteArray()

    private fun open(bytes: ByteArray, password: String = "a good password") = SealedInput(ByteArrayInputStream(bytes), password).use { it.readBytes() }

    @Test
    fun `every size comes back the same`() {
        listOf(0, 1, MB - 1, MB, MB + 1, 2 * MB, 2 * MB + 5).forEach { size ->
            val bytes = Random(size).nextBytes(size)
            val sealed = seal(bytes)
            assertTrue(isSealed(sealed))
            assertArrayEquals("size $size", bytes, open(sealed))
        }
    }

    @Test
    fun `a wrong password is refused`() {
        assertThrows(WrongPasswordException::class.java) { open(seal(ByteArray(10)), "another password") }
    }

    @Test
    fun `a file that was changed, cut off or reordered is refused`() {
        val sealed = seal(Random(1).nextBytes(3 * MB))
        val piece = MB + 16
        val start = SEALED_HEADER_BYTES
        assertThrows(IOException::class.java) { open(sealed.copyOf().also { it[start + piece + 9] = (it[start + piece + 9] + 1).toByte() }) }
        assertThrows(IOException::class.java) { open(sealed.copyOf(start + 2 * piece)) }
        assertThrows(IOException::class.java) { open(sealed.copyOf(sealed.size - 1)) }
        val swapped = sealed.copyOf(start + piece) + sealed.copyOfRange(start + 2 * piece, sealed.size) + sealed.copyOfRange(start + piece, start + 2 * piece)
        assertThrows(IOException::class.java) { open(swapped) }
        assertThrows(IOException::class.java) { open(sealed.copyOf(20)) }
    }

    @Test
    fun `a vault file is unreadable on disk and tied to its name`() {
        val pages = File(folder.root, "pages")
        val vault = EncryptedVault(pages, DataKey(File(folder.root, "key"), FakeSecrets()))
        val secret = "PASSPORT P1234567".encodeToByteArray()
        val name = vault.add(secret)
        val other = vault.add("something else".encodeToByteArray())
        assertFalse(File(pages, name).readBytes().decodeToString().contains("PASSPORT"))
        assertArrayEquals(secret, vault.read(name))
        File(pages, name).copyTo(File(pages, other), overwrite = true)
        assertNull(vault.read(other))
        assertNull(vault.read("../key"))
        assertNull(vault.read(name.replaceFirstChar { if (it == 'a') 'b' else 'a' }))
    }

    @Test
    fun `only old files that nothing uses are deleted`() {
        val vault = PlainVault(folder.root)
        val used = vault.add(ByteArray(1))
        val young = vault.add(ByteArray(1))
        vault.deleteUnused(setOf(used))
        assertEquals(setOf(used, young), vault.names())
        vault.deleteUnused(setOf(used), olderThanMillis = 0)
        assertEquals(setOf(used), vault.names())
    }

    @Test
    fun `a lost key is reported and never replaced`() {
        val file = File(folder.root, "key")
        val secrets = FakeSecrets()
        val locked = DataKey(file, secrets).lockText("hello")
        assertEquals("hello", DataKey(file, secrets).openText(locked))
        val before = file.readText()
        secrets.lost = true
        assertThrows(KeyLostException::class.java) { DataKey(file, secrets).check() }
        assertEquals(before, file.readText())
        assertNull(DataKey(File(folder.root, "key2"), FakeSecrets()).openText(locked))
    }
}
