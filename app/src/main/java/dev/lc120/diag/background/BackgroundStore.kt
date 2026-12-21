package dev.lc120.diag.background

import android.content.Context
import android.graphics.Bitmap
import android.graphics.ImageDecoder
import android.net.Uri
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.withContext
import java.io.File
import kotlin.math.roundToInt

/** What the phone and the car need to know about the background photo. */
data class BackgroundState(
    /** Changes with every new photo; 0 = no photo. */
    val version: Long = 0,
    /** Size of the photo as picked, before the app shrank its copy. */
    val photoW: Int = 0,
    val photoH: Int = 0,
    val dim: Float = BackgroundFit.DIM_DEFAULT,
    /** The car screen as Android Auto last reported it; 0 until the app has run in the car. */
    val carW: Int = 0,
    val carH: Int = 0,
) {
    val hasPhoto get() = version != 0L
}

/**
 * The car-screen background: the app's own copy of the picked photo (so deleting it from the gallery
 * changes nothing), the dimming, and the car screen size for the size advice.
 */
class BackgroundStore(context: Context) {
    private val file = File(context.filesDir, "background.jpg")
    private val prefs = context.getSharedPreferences("background", Context.MODE_PRIVATE)
    private val _state = MutableStateFlow(read())
    val state: StateFlow<BackgroundState> = _state

    @Volatile private var cached: Pair<Long, Bitmap?> = 0L to null

    private fun read(): BackgroundState {
        val version = if (file.exists()) prefs.getLong(K_VERSION, 0) else 0
        return BackgroundState(
            version = version,
            photoW = prefs.getInt(K_PHOTO_W, 0),
            photoH = prefs.getInt(K_PHOTO_H, 0),
            dim = BackgroundFit.dimOk(prefs.getFloat(K_DIM, BackgroundFit.DIM_DEFAULT)),
            carW = prefs.getInt(K_CAR_W, 0),
            carH = prefs.getInt(K_CAR_H, 0),
        )
    }

    /** Copies the photo at [uri], shrunk to what the car screen needs. Runs on the IO dispatcher. */
    suspend fun setPhoto(context: Context, uri: Uri): Result<Unit> = withContext(Dispatchers.IO) {
        runCatching {
            val s = _state.value
            // Keep enough pixels for the known car screen, and at least 720p in case it is a bigger one.
            val minW = maxOf(s.carW, 1280)
            val minH = maxOf(s.carH, 720)
            var origW = 0
            var origH = 0
            val source = ImageDecoder.createSource(context.contentResolver, uri)
            val bitmap = ImageDecoder.decodeBitmap(source) { decoder, info, _ ->
                origW = info.size.width
                origH = info.size.height
                val k = BackgroundFit.storeScale(origW, origH, minW, minH)
                decoder.setTargetSize((origW * k).roundToInt().coerceAtLeast(1), (origH * k).roundToInt().coerceAtLeast(1))
                decoder.allocator = ImageDecoder.ALLOCATOR_SOFTWARE
            }
            val tmp = File(file.parentFile, "background.tmp")
            tmp.outputStream().use { bitmap.compress(Bitmap.CompressFormat.JPEG, 90, it) }
            if (!tmp.renameTo(file)) error("Could not save the photo")
            val version = System.currentTimeMillis()
            prefs.edit().putLong(K_VERSION, version).putInt(K_PHOTO_W, origW).putInt(K_PHOTO_H, origH).apply()
            cached = version to bitmap
            _state.update { it.copy(version = version, photoW = origW, photoH = origH) }
        }
    }

    fun remove() {
        file.delete()
        prefs.edit().remove(K_VERSION).remove(K_PHOTO_W).remove(K_PHOTO_H).apply()
        cached = 0L to null
        _state.update { it.copy(version = 0, photoW = 0, photoH = 0) }
    }

    fun setDim(dim: Float) {
        val d = BackgroundFit.dimOk(dim)
        prefs.edit().putFloat(K_DIM, d).apply()
        _state.update { it.copy(dim = d) }
    }

    /** Called when Android Auto hands over its drawing surface. */
    fun noteCarScreen(width: Int, height: Int) {
        if (width <= 0 || height <= 0) return
        val s = _state.value
        if (s.carW == width && s.carH == height) return
        prefs.edit().putInt(K_CAR_W, width).putInt(K_CAR_H, height).apply()
        _state.update { it.copy(carW = width, carH = height) }
    }

    /** The stored photo, decoded once per version; null when there is none or it cannot be read. */
    fun bitmap(): Bitmap? {
        val version = _state.value.version
        if (version == 0L) return null
        val c = cached
        if (c.first == version) return c.second
        val b = runCatching {
            ImageDecoder.decodeBitmap(ImageDecoder.createSource(file)) { d, _, _ -> d.allocator = ImageDecoder.ALLOCATOR_SOFTWARE }
        }.getOrNull()
        cached = version to b
        return b
    }

    private companion object {
        const val K_VERSION = "version"
        const val K_PHOTO_W = "photo_w"
        const val K_PHOTO_H = "photo_h"
        const val K_DIM = "dim"
        const val K_CAR_W = "car_w"
        const val K_CAR_H = "car_h"
    }
}
