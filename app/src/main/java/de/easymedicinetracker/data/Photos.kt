package de.easymedicinetracker.data

import android.content.Context
import android.graphics.Bitmap
import android.graphics.ImageDecoder
import android.net.Uri
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.ByteArrayOutputStream
import java.io.File
import java.util.UUID
import kotlin.math.max

/** Fotos liegen nur im internen Speicher, verkleinert auf unter 500 KB. */
class Photos(private val context: Context) {
    private val dir = File(context.filesDir, "photos").apply { mkdirs() }

    fun exists(name: String) = File(dir, name).isFile

    fun cameraFile(): File = File(context.cacheDir, "camera").apply { mkdirs() }.let { File(it, "photo.jpg") }

    suspend fun import(uri: Uri): String = withContext(Dispatchers.IO) {
        var bitmap = decode(ImageDecoder.createSource(context.contentResolver, uri), 1600)
        var bytes = compress(bitmap)
        while (bytes.size >= MAX_BYTES) {
            bitmap = Bitmap.createScaledBitmap(bitmap, max(1, bitmap.width * 3 / 4), max(1, bitmap.height * 3 / 4), true)
            bytes = compress(bitmap)
        }
        val name = "${UUID.randomUUID()}.jpg"
        File(dir, name).writeBytes(bytes)
        name
    }

    suspend fun load(name: String, maxSide: Int): Bitmap? = withContext(Dispatchers.IO) {
        runCatching { decode(ImageDecoder.createSource(File(dir, name)), maxSide) }.getOrNull()
    }

    /** Entfernt Fotos, auf die kein Medikament mehr verweist. */
    fun cleanUp(used: Set<String>) {
        dir.listFiles()?.filter { it.name !in used }?.forEach { it.delete() }
    }

    private fun decode(source: ImageDecoder.Source, maxSide: Int): Bitmap = ImageDecoder.decodeBitmap(source) { d, info, _ ->
        d.allocator = ImageDecoder.ALLOCATOR_SOFTWARE
        val side = max(info.size.width, info.size.height)
        if (side > maxSide) d.setTargetSize(max(1, info.size.width * maxSide / side), max(1, info.size.height * maxSide / side))
    }

    private fun compress(b: Bitmap): ByteArray {
        var bytes = ByteArray(0)
        for (quality in listOf(85, 75, 60)) {
            bytes = ByteArrayOutputStream().also { b.compress(Bitmap.CompressFormat.JPEG, quality, it) }.toByteArray()
            if (bytes.size < MAX_BYTES) break
        }
        return bytes
    }

    private companion object { const val MAX_BYTES = 500_000 }
}
