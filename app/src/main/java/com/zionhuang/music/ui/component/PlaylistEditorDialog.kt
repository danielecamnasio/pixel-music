package com.zionhuang.music.ui.component

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.core.graphics.drawable.toBitmap
import coil.imageLoader
import coil.request.CachePolicy
import coil.request.ImageRequest
import coil.request.SuccessResult
import coil.size.Scale
import com.zionhuang.music.R
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.ByteArrayOutputStream

private const val COVER_DIMENSION = 512

@Composable
fun PlaylistCoverImage(
    coverImage: ByteArray,
    modifier: Modifier = Modifier,
    placeholder: @Composable () -> Unit = {},
) {
    val bitmap by produceState<ImageBitmap?>(null, coverImage) {
        value = withContext(Dispatchers.IO) {
            BitmapFactory.decodeByteArray(coverImage, 0, coverImage.size)?.asImageBitmap()
        }
    }

    Box(modifier = modifier, contentAlignment = Alignment.Center) {
        bitmap?.let {
            Image(
                bitmap = it,
                contentDescription = null,
                modifier = Modifier.fillMaxSize(),
                contentScale = ContentScale.Crop
            )
        } ?: placeholder()
    }
}

/**
 * Shared by both creation entry points and by the playlist edit actions.
 * The selected image is copied into a bounded JPEG BLOB; no persistent URI grant is needed.
 */
@Composable
fun PlaylistEditorDialog(
    initialName: String = "",
    initialCover: ByteArray? = null,
    isEditing: Boolean = false,
    onDismiss: () -> Unit,
    onDone: (name: String, cover: ByteArray?) -> Unit,
) {
    val context = LocalContext.current
    var name by rememberSaveable { mutableStateOf(initialName) }
    var selectedUri by rememberSaveable { mutableStateOf<String?>(null) }
    var removed by rememberSaveable { mutableStateOf(false) }
    var selectedCover by remember(selectedUri) { mutableStateOf<ByteArray?>(null) }
    var loadFailed by remember(selectedUri) { mutableStateOf(false) }

    val picker = rememberLauncherForActivityResult(ActivityResultContracts.GetContent()) { uri ->
        if (uri != null) {
            removed = false
            selectedUri = uri.toString()
        }
    }

    LaunchedEffect(selectedUri) {
        val uri = selectedUri ?: return@LaunchedEffect
        try {
            selectedCover = withContext(Dispatchers.IO) {
                val request = ImageRequest.Builder(context)
                    .data(Uri.parse(uri))
                    .size(COVER_DIMENSION, COVER_DIMENSION)
                    .scale(Scale.FIT)
                    .allowHardware(false)
                    .memoryCachePolicy(CachePolicy.DISABLED)
                    .diskCachePolicy(CachePolicy.DISABLED)
                    .build()
                val result = context.imageLoader.execute(request) as? SuccessResult
                    ?: error("Unable to decode selected image")
                val bitmap = result.drawable.toBitmap()
                val side = minOf(bitmap.width, bitmap.height)
                val square = Bitmap.createBitmap(
                    bitmap, (bitmap.width - side) / 2, (bitmap.height - side) / 2, side, side
                )
                val scaled = if (side > COVER_DIMENSION) {
                    Bitmap.createScaledBitmap(square, COVER_DIMENSION, COVER_DIMENSION, true)
                } else {
                    square
                }
                ByteArrayOutputStream().use { output ->
                    check(scaled.compress(Bitmap.CompressFormat.JPEG, 85, output))
                    output.toByteArray()
                }
            }
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            loadFailed = true
        }
    }

    val loading = selectedUri != null && selectedCover == null && !loadFailed
    val currentCover = if (removed) null else selectedCover ?: initialCover

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(if (isEditing) R.string.edit_playlist else R.string.create_playlist)) },
        text = {
            Column(
                modifier = Modifier.verticalScroll(rememberScrollState()),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                OutlinedTextField(
                    value = name,
                    onValueChange = { name = it },
                    label = { Text(stringResource(R.string.playlist_name)) },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )

                Box(
                    modifier = Modifier
                        .size(120.dp)
                        .clip(RoundedCornerShape(16.dp))
                        .background(MaterialTheme.colorScheme.surfaceVariant),
                    contentAlignment = Alignment.Center
                ) {
                    if (loading) {
                        CircularProgressIndicator(modifier = Modifier.size(32.dp))
                    } else if (currentCover != null) {
                        PlaylistCoverImage(currentCover, Modifier.fillMaxSize())
                    } else {
                        Icon(
                            painterResource(R.drawable.queue_music),
                            contentDescription = stringResource(R.string.playlist_cover),
                            modifier = Modifier.size(48.dp),
                            tint = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }

                OutlinedButton(onClick = { picker.launch("image/*") }) {
                    Text(stringResource(if (currentCover == null) R.string.choose_playlist_cover else R.string.change_playlist_cover))
                }
                if (currentCover != null || selectedUri != null) {
                    TextButton(onClick = {
                        selectedUri = null
                        removed = true
                    }) {
                        Text(stringResource(R.string.remove_playlist_cover))
                    }
                }
                if (loadFailed) {
                    Text(
                        stringResource(R.string.playlist_cover_error),
                        color = MaterialTheme.colorScheme.error,
                        style = MaterialTheme.typography.bodySmall
                    )
                }
            }
        },
        confirmButton = {
            TextButton(
                enabled = name.isNotBlank() && !loading && !loadFailed,
                onClick = {
                    onDone(name.trim(), currentCover)
                    onDismiss()
                }
            ) {
                Text(stringResource(android.R.string.ok))
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text(stringResource(android.R.string.cancel))
            }
        }
    )
}
