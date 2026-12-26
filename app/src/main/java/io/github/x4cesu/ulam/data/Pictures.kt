package io.github.x4cesu.ulam.data

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Matrix
import android.media.ExifInterface
import android.net.Uri
import androidx.core.content.FileProvider
import io.github.x4cesu.ulam.kit.AppException
import io.github.x4cesu.ulam.kit.FileVault
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.IOException
import java.io.InputStream
import kotlin.math.max
import kotlin.math.min
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

private const val MAX_SIDE = 2400
private const val QUALITY = 88
private const val MAX_INPUT_BYTES = 60 * 1024 * 1024

/** Brings photos into the app's own storage. */
class Pictures(private val context: Context, private val vault: FileVault) {
    private val camera = File(context.cacheDir, "camera")
    private val shared = File(context.cacheDir, "shared")

    /** A place for the camera app to write to. It is deleted as soon as the photo is in the vault. */
    fun newPhoto(): Uri {
        camera.mkdirs()
        val file = File(camera, "photo-${System.currentTimeMillis()}.jpg")
        file.createNewFile()
        return FileProvider.getUriForFile(context, context.packageName + ".files", file)
    }

    /** Left behind when Android stopped the app while the camera was open. A young photo may still be on its way. */
    fun deleteOldPhotos() {
        val limit = System.currentTimeMillis() - 60 * 60 * 1000
        camera.listFiles().orEmpty().filter { it.lastModified() < limit }.forEach(File::delete)
    }

    fun deletePhotos() {
        camera.deleteRecursively()
    }

    fun deleteTemporaryFiles() {
        camera.deleteRecursively()
        shared.deleteRecursively()
    }

    suspend fun addPhoto(uri: Uri): String = withContext(Dispatchers.IO) {
        try {
            addImage(readAll(uri))
        } catch (e: IOException) {
            throw AppException("This picture could not be opened.", e)
        } catch (e: SecurityException) {
            throw AppException("Android did not allow opening this picture. Try picking it again.", e)
        } finally {
            camera.deleteRecursively()
        }
    }

    private fun readAll(uri: Uri): ByteArray {
        val input: InputStream = context.contentResolver.openInputStream(uri) ?: throw IOException("No input")
        return input.use {
            val output = ByteArrayOutputStream()
            val buffer = ByteArray(64 * 1024)
            while (true) {
                val count = it.read(buffer)
                if (count < 0) break
                output.write(buffer, 0, count)
                if (output.size() > MAX_INPUT_BYTES) throw AppException("This file is too large.")
            }
            output.toByteArray()
        }
    }

    /** Made smaller and saved again, which also removes the place and other hidden details of the photo. */
    private fun addImage(bytes: ByteArray): String {
        val size = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeByteArray(bytes, 0, bytes.size, size)
        if (size.outWidth <= 0 || size.outHeight <= 0) throw AppException("This file is not a picture that can be opened.")
        var sample = 1
        while (max(size.outWidth, size.outHeight) / (sample * 2) >= MAX_SIDE) sample *= 2
        val raw = BitmapFactory.decodeByteArray(bytes, 0, bytes.size, BitmapFactory.Options().apply { inSampleSize = sample })
            ?: throw AppException("This file is not a picture that can be opened.")
        val scale = min(1f, MAX_SIDE.toFloat() / max(raw.width, raw.height))
        val matrix = Matrix().apply {
            postScale(scale, scale)
            postRotate(rotationOf(bytes))
        }
        return save(Bitmap.createBitmap(raw, 0, 0, raw.width, raw.height, matrix, true))
    }

    private fun rotationOf(bytes: ByteArray): Float = try {
        when (ExifInterface(ByteArrayInputStream(bytes)).getAttributeInt(ExifInterface.TAG_ORIENTATION, ExifInterface.ORIENTATION_NORMAL)) {
            ExifInterface.ORIENTATION_ROTATE_90 -> 90f
            ExifInterface.ORIENTATION_ROTATE_180 -> 180f
            ExifInterface.ORIENTATION_ROTATE_270 -> 270f
            else -> 0f
        }
    } catch (_: IOException) {
        0f
    }

    private fun save(bitmap: Bitmap): String {
        val output = ByteArrayOutputStream()
        bitmap.compress(Bitmap.CompressFormat.JPEG, QUALITY, output)
        return vault.add(output.toByteArray())
    }

    /** [maxSide] keeps small previews from using much memory. */
    suspend fun load(name: String, maxSide: Int = MAX_SIDE): Bitmap? = withContext(Dispatchers.IO) {
        val bytes = vault.read(name) ?: return@withContext null
        val size = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeByteArray(bytes, 0, bytes.size, size)
        var sample = 1
        while (max(size.outWidth, size.outHeight) / (sample * 2) >= maxSide) sample *= 2
        BitmapFactory.decodeByteArray(bytes, 0, bytes.size, BitmapFactory.Options().apply { inSampleSize = sample; inMutable = true })
    }
}
