package com.zionhuang.music.ui.player

import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.media3.common.PlaybackException
import androidx.media3.datasource.HttpDataSource
import com.zionhuang.music.R
import com.zionhuang.music.playback.MusicService.Companion.ERROR_CODE_NO_STREAM

@Composable
fun PlaybackError(
    error: PlaybackException,
    retry: () -> Unit,
) {
    val causes = generateSequence<Throwable>(error) { it.cause }.toList()
    val detail = causes.filterIsInstance<PlaybackException>().last()
    val httpStatus = causes.filterIsInstance<HttpDataSource.InvalidResponseCodeException>()
        .firstOrNull()?.responseCode
    val message = when (detail.errorCode) {
        ERROR_CODE_NO_STREAM -> stringResource(R.string.error_no_stream)
        PlaybackException.ERROR_CODE_IO_NETWORK_CONNECTION_FAILED -> stringResource(R.string.error_no_internet)
        PlaybackException.ERROR_CODE_IO_NETWORK_CONNECTION_TIMEOUT -> stringResource(R.string.error_timeout)
        PlaybackException.ERROR_CODE_REMOTE_ERROR -> detail.message?.takeIf { detail.cause == null }
            ?: stringResource(R.string.error_unknown)
        else -> stringResource(R.string.error_unknown)
    }
    Row(
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier.pointerInput(Unit) {
            detectTapGestures(
                onTap = { retry() }
            )
        }
    ) {
        Icon(
            painter = painterResource(R.drawable.info),
            contentDescription = null,
            tint = MaterialTheme.colorScheme.error
        )

        Text(
            text = "$message (${httpStatus?.let { "HTTP $it" } ?: detail.errorCodeName})",
            style = MaterialTheme.typography.bodyMedium
        )
    }
}
