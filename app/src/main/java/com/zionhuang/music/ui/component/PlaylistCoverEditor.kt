package com.zionhuang.music.ui.component

import android.content.ContentResolver
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.ImageDecoder
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.Rect
import android.media.ExifInterface
import android.net.Uri
import android.os.Build
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import com.zionhuang.music.LocalDatabase
import com.zionhuang.music.R
import com.zionhuang.music.utils.reportException
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.ByteArrayOutputStream

data class PlaylistCoverEditor(
    val busy: Boolean,
    val choose: () -> Unit,
    val remove: () -> Unit,
)

@Composable
fun rememberPlaylistCoverEditor(playlistId: String, onSaved: () -> Unit = {}): PlaylistCoverEditor {
    val context = LocalContext.current
    val database = LocalDatabase.current
    val scope = rememberCoroutineScope()
    val saved by rememberUpdatedState(onSaved)
    var busy by remember(playlistId) { mutableStateOf(false) }

    fun save(uri: Uri?) {
        if (busy) return
        busy = true
        scope.launch {
            try {
                val cover = uri?.let { withContext(Dispatchers.IO) { squareCover(context.contentResolver, it) } }
                check(database.setPlaylistCover(playlistId, cover) > 0)
                saved()
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (exception: Exception) {
                reportException(exception)
                Toast.makeText(context, R.string.playlist_cover_error, Toast.LENGTH_SHORT).show()
            } finally {
                busy = false
            }
        }
    }

    val launcher = rememberLauncherForActivityResult(ActivityResultContracts.GetContent()) { uri ->
        if (uri != null) save(uri)
    }
    return PlaylistCoverEditor(
        busy = busy,
        choose = { if (!busy) launcher.launch("image/*") },
        remove = { save(null) }
    )
}

private fun squareCover(resolver: ContentResolver, uri: Uri): ByteArray {
    val decoded = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
        ImageDecoder.decodeBitmap(ImageDecoder.createSource(resolver, uri)) { decoder, info, _ ->
            val w = info.size.width
            val h = info.size.height
            val scale = minOf(1f, 1600f / maxOf(w, h))
            decoder.allocator = ImageDecoder.ALLOCATOR_SOFTWARE
            decoder.setTargetSize((w * scale).toInt().coerceAtLeast(1), (h * scale).toInt().coerceAtLeast(1))
        }
    } else {
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        resolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, bounds) }
        require(bounds.outWidth > 0 && bounds.outHeight > 0)
        var sample = 1
        while (maxOf(bounds.outWidth, bounds.outHeight) / sample > 1600) sample *= 2
        val bitmap = resolver.openInputStream(uri)?.use {
            BitmapFactory.decodeStream(it, null, BitmapFactory.Options().apply { inSampleSize = sample })
        } ?: error("Unable to decode image")
        val orientation = runCatching {
            resolver.openInputStream(uri)?.use {
                ExifInterface(it).getAttributeInt(ExifInterface.TAG_ORIENTATION, ExifInterface.ORIENTATION_NORMAL)
            }
        }.getOrNull()
        val matrix = Matrix().apply {
            when (orientation) {
                2 -> setScale(-1f, 1f)
                3 -> setRotate(180f)
                4 -> setScale(1f, -1f)
                5 -> { setRotate(90f); postScale(-1f, 1f) }
                6 -> setRotate(90f)
                7 -> { setRotate(-90f); postScale(-1f, 1f) }
                8 -> setRotate(-90f)
            }
        }
        Bitmap.createBitmap(bitmap, 0, 0, bitmap.width, bitmap.height, matrix, true).also {
            if (it !== bitmap) bitmap.recycle()
        }
    }
    val square = Bitmap.createBitmap(512, 512, Bitmap.Config.ARGB_8888)
    try {
        val side = minOf(decoded.width, decoded.height)
        val left = (decoded.width - side) / 2
        val top = (decoded.height - side) / 2
        Canvas(square).apply {
            drawColor(Color.WHITE)
            drawBitmap(decoded, Rect(left, top, left + side, top + side), Rect(0, 0, 512, 512),
                Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG))
        }
        val output = ByteArrayOutputStream()
        var quality = 88
        do {
            output.reset()
            check(square.compress(Bitmap.CompressFormat.JPEG, quality, output))
            quality -= 8
        } while (output.size() > 200_000 && quality >= 40)
        check(output.size() <= 200_000)
        return output.toByteArray()
    } finally {
        decoded.recycle()
        square.recycle()
    }
}
