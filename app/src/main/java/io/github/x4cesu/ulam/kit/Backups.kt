package io.github.x4cesu.ulam.kit

import android.content.Context
import android.net.Uri
import io.github.x4cesu.ulam.Brand
import java.io.BufferedInputStream
import java.io.BufferedOutputStream
import java.io.File
import java.io.FileOutputStream
import java.io.IOException
import java.io.InputStream
import java.io.OutputStream
import java.nio.charset.CharacterCodingException
import java.nio.file.Files
import java.nio.file.StandardCopyOption
import java.time.DateTimeException
import java.util.Base64
import java.util.zip.ZipEntry
import java.util.zip.ZipInputStream
import java.util.zip.ZipOutputStream
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.int
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive

private const val FORMAT = 1
private const val DATA = "data.json"
private const val FILES = "files/"
private const val MAX_DATA_BYTES = 10 * 1024 * 1024
private const val MAX_FILE_BYTES = 30 * 1024 * 1024
private const val MAX_FILES = 20_000
private const val DAMAGED = "This file is damaged or is not a ${Brand.NAME} backup. Your current data was not changed."

/** A file of the current data is broken, so no complete copy of it can be made. */
class UnreadableFileException : AppException("One of your pictures cannot be opened, so the backup was not made.")

/** What the app puts into a backup. */
class Snapshot(val data: JsonElement, val files: Set<String>)

/** Data from a backup that passed every check. [summary] is shown before the user confirms. */
interface CheckedData {
    val files: Set<String>
    val summary: List<Pair<String, String>>
}

interface BackupStore {
    /** Goes up when older versions of the app could not read the data anymore. */
    val dataVersion: Int
    val vault: FileVault
    suspend fun snapshot(): Snapshot

    /** Trusts nothing. Throws [IllegalArgumentException] or [DateTimeException] when something is not possible. */
    fun check(data: JsonElement, version: Int): CheckedData

    /** Replaces everything at once or nothing. [newNames] maps file names in the backup to names in the vault. */
    suspend fun replaceAll(data: CheckedData, newNames: Map<String, String>)
}

@Serializable
private data class Envelope(val format: Int = FORMAT, val app: String, val version: Int, val createdAt: Long, val settings: SavedSettings, val data: JsonElement)

/** A backup that was read to its end and checked. */
class OpenedBackup internal constructor(internal val file: File, internal val password: String?, val createdAt: Long, internal val settings: SavedSettings, internal val data: CheckedData) {
    val summary get() = data.summary
}

class Backups(
    private val context: Context,
    private val store: BackupStore,
    private val settings: SettingsRepository,
    private val time: TimeSource,
    private val secrets: SecretBox,
) {
    private val json = Json { encodeDefaults = true }
    private val safetyCopy = File(context.filesDir, "before-restore")
    private val safetyPassword = File(context.filesDir, "before-restore.key")
    private val picked = File(context.cacheDir, "picked-backup")
    private val shared = File(context.cacheDir, "shared")

    fun fileName(ending: String = Brand.FILE_ENDING) = "${Brand.NAME}-${time.today()}.$ending"

    suspend fun save(target: Uri, password: String?) {
        writeTo(target) { write(it, password) }
        rememberBackup()
    }

    /** Writes to a private folder. Only the app the user picks may read the file. */
    suspend fun fileToShare(password: String?): File = withContext(Dispatchers.IO) {
        shared.deleteRecursively()
        shared.mkdirs()
        val file = File(shared, fileName())
        saving { file.outputStream().use { write(it, password) } }
        rememberBackup()
        file
    }

    /** For spreadsheets and reports. */
    suspend fun writeTo(target: Uri, write: suspend (OutputStream) -> Unit) = withContext(Dispatchers.IO) {
        saving {
            val output = context.contentResolver.openOutputStream(target, "wt") ?: throw IOException("No output")
            output.use { write(it) }
        }
    }

    private suspend fun rememberBackup() = settings.update { it.copy(lastBackupAt = time.now().toEpochMilli()) }

    private suspend fun write(target: OutputStream, password: String?) {
        val snapshot = store.snapshot()
        val envelope = Envelope(
            app = Brand.NAME, version = store.dataVersion, createdAt = time.now().toEpochMilli(),
            settings = SavedSettings(settings.current()), data = snapshot.data,
        )
        val buffered = BufferedOutputStream(target)
        val output = if (password.isNullOrEmpty()) buffered else SealedOutput(buffered, password)
        ZipOutputStream(output).use { zip ->
            zip.putNextEntry(ZipEntry(DATA))
            zip.write(json.encodeToString(Envelope.serializer(), envelope).encodeToByteArray())
            zip.closeEntry()
            snapshot.files.forEach { name ->
                // A backup that silently misses a picture would be worse than none.
                val bytes = store.vault.read(name) ?: throw UnreadableFileException()
                zip.putNextEntry(ZipEntry(FILES + name))
                zip.write(bytes)
                zip.closeEntry()
            }
        }
    }

    /** Copies the file first, because the app that owns it may take it away. Returns true when it needs a password. */
    suspend fun pick(source: Uri): Boolean = withContext(Dispatchers.IO) {
        try {
            val input = context.contentResolver.openInputStream(source) ?: throw IOException("No input")
            input.use { from -> picked.outputStream().use { from.copyTo(it) } }
            isSealed(picked.inputStream().use { it.readUpTo(SEALED_HEADER_BYTES) })
        } catch (e: IOException) {
            picked.delete()
            throw AppException("The file could not be opened. Try picking it again.", e)
        } catch (e: SecurityException) {
            picked.delete()
            throw AppException("Android did not allow opening this file. Try picking it again.", e)
        }
    }

    suspend fun openPicked(password: String?): OpenedBackup = open(picked, password)

    /** Reads the whole file once, so a damaged one is noticed before anything changes. */
    private suspend fun open(file: File, password: String?): OpenedBackup = withContext(Dispatchers.IO) {
        checked {
            read(file, password) { zip ->
                val envelope = parse(zip)
                val data = store.check(envelope.data, envelope.version)
                envelope.settings.check()
                val found = HashSet<String>()
                eachFile(zip) { name, _ -> require(found.add(name) && found.size <= MAX_FILES) }
                require(found.containsAll(data.files))
                OpenedBackup(file, password, envelope.createdAt, envelope.settings, data)
            }
        }
    }

    /**
     * Replaces everything. The old data is kept as a safety copy, and stays in use if anything goes wrong.
     * Throws [UnreadableFileException] when no safety copy can be made, unless the user accepts that.
     */
    suspend fun restore(backup: OpenedBackup, withoutSafetyCopy: Boolean = false) = withContext(Dispatchers.IO) {
        val old = settings.current()
        val part = File(safetyCopy.path + ".part")
        val oldPassword = Base64.getEncoder().encodeToString(randomBytes(32))
        val keepsOld = old.started && !withoutSafetyCopy
        val newNames = HashMap<String, String>()
        try {
            if (keepsOld) saving { FileOutputStream(part).use { write(it, oldPassword) } }
            checked {
                read(backup.file, backup.password) { zip ->
                    parse(zip)
                    eachFile(zip) { name, bytes -> if (name in backup.data.files) newNames[name] = store.vault.add(bytes) }
                }
                require(newNames.keys.containsAll(backup.data.files))
            }
            // Must be complete before anything is replaced, because Android can stop the app at any moment.
            if (keepsOld) {
                writeWhole(safetyPassword, secrets.lock(oldPassword).encodeToByteArray())
                Files.move(part.toPath(), safetyCopy.toPath(), StandardCopyOption.ATOMIC_MOVE)
            }
            store.replaceAll(backup.data, newNames)
        } catch (e: Exception) {
            newNames.values.forEach(store.vault::delete)
            part.delete()
            throw if (e is AppException) e else AppException("The backup could not be restored. Your current data was not changed.", e)
        }
        settings.update { backup.settings.applyTo(it) }
        store.vault.deleteUnused(newNames.values.toSet(), olderThanMillis = 0)
        picked.delete()
        Unit
    }

    fun hasSafetyCopy() = safetyCopy.exists() && safetyPassword.exists()

    suspend fun restoreSafetyCopy() {
        val password = withContext(Dispatchers.IO) { secrets.open(safetyPassword.readText()) }
            ?: throw AppException("The old data can no longer be opened on this device.")
        // The restore below replaces the safety copy, so it reads from its own copy.
        withContext(Dispatchers.IO) { saving { safetyCopy.copyTo(picked, overwrite = true) } }
        restore(open(picked, password))
    }

    fun deletePrivateCopies() {
        listOf(safetyCopy, safetyPassword, picked, File(safetyCopy.path + ".part")).forEach(File::delete)
        shared.deleteRecursively()
    }

    /** Removes files that were only needed for a moment. */
    fun deleteTemporaryFiles() {
        picked.delete()
        shared.deleteRecursively()
    }

    private suspend fun <T> read(file: File, password: String?, block: suspend (ZipInputStream) -> T): T {
        val start = file.inputStream().use { it.readUpTo(SEALED_HEADER_BYTES) }
        val raw = BufferedInputStream(file.inputStream())
        return raw.use {
            val input = if (isSealed(start)) SealedInput(raw, password.orEmpty()) else raw
            val zip = ZipInputStream(input)
            val result = block(zip)
            // Reading on to the end proves that nothing was cut off.
            val rest = ByteArray(8 * 1024)
            while (input.read(rest) >= 0) Unit
            result
        }
    }

    private fun parse(zip: ZipInputStream): Envelope {
        require(zip.nextEntry?.name == DATA)
        val text = zip.readLimited(MAX_DATA_BYTES).decodeToString(throwOnInvalidSequence = true)
        val root = json.parseToJsonElement(text).jsonObject
        require(root["app"]?.jsonPrimitive?.content == Brand.NAME)
        val newer = (root["format"]?.jsonPrimitive?.int ?: 0) > FORMAT || (root["version"]?.jsonPrimitive?.int ?: 0) > store.dataVersion
        if (newer) throw AppException("This backup was made by a newer version of ${Brand.NAME}. Update the app first, then try again.")
        return json.decodeFromString(Envelope.serializer(), text)
    }

    private fun eachFile(zip: ZipInputStream, use: (String, ByteArray) -> Unit) {
        while (true) {
            val entry = zip.nextEntry ?: return
            require(entry.name.startsWith(FILES))
            use(entry.name.removePrefix(FILES), zip.readLimited(MAX_FILE_BYTES))
        }
    }

    private suspend fun <T> checked(block: suspend () -> T): T = try {
        block()
    } catch (e: IllegalArgumentException) {
        // Also covers broken JSON and wrong types.
        throw AppException(DAMAGED, e)
    } catch (e: CharacterCodingException) {
        throw AppException(DAMAGED, e)
    } catch (e: DateTimeException) {
        throw AppException(DAMAGED, e)
    } catch (e: IOException) {
        throw AppException(DAMAGED, e)
    }

    private suspend fun saving(block: suspend () -> Unit) = try {
        block()
    } catch (e: IOException) {
        throw AppException("The file could not be saved. Check your free space or pick another folder.", e)
    } catch (e: SecurityException) {
        throw AppException("Android did not allow saving there. Pick another folder.", e)
    }
}

private fun InputStream.readLimited(max: Int): ByteArray {
    val output = java.io.ByteArrayOutputStream()
    val buffer = ByteArray(64 * 1024)
    while (true) {
        val count = read(buffer)
        if (count < 0) return output.toByteArray()
        output.write(buffer, 0, count)
        require(output.size() <= max) { "Too large" }
    }
}
