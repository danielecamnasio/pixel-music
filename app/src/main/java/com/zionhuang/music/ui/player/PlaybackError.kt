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
import io.ktor.client.plugins.ResponseException

@Composable
fun PlaybackError(
    error: PlaybackException,
    retry: () -> Unit,
) {
    val causes = generateSequence<Throwable>(error) { it.cause }.toList()
    val detail = causes.filterIsInstance<PlaybackException>().last()
    val httpStatus = causes.filterIsInstance<HttpDataSource.InvalidResponseCodeException>()
        .firstOrNull()?.responseCode
        ?: causes.filterIsInstance<ResponseException>().firstOrNull()?.response?.status?.value
    val errorType = causes.lastOrNull { it !is PlaybackException }?.javaClass?.simpleName
    val incompatibleResponse = causes.any {
        it.javaClass.simpleName in setOf(
            "JsonConvertException", "SerializationException", "MissingFieldException",
            "JsonDecodingException", "NoTransformationFoundException"
        )
    }
    val message = when {
        httpStatus == 401 || httpStatus == 403 -> stringResource(R.string.error_stream_access_denied)
        httpStatus == 429 || (httpStatus != null && httpStatus >= 500) -> stringResource(R.string.error_stream_server)
        incompatibleResponse -> stringResource(R.string.error_stream_response)
        detail.errorCode == ERROR_CODE_NO_STREAM -> stringResource(R.string.error_no_stream)
        detail.errorCode == PlaybackException.ERROR_CODE_IO_NETWORK_CONNECTION_FAILED -> stringResource(R.string.error_no_internet)
        detail.errorCode == PlaybackException.ERROR_CODE_IO_NETWORK_CONNECTION_TIMEOUT -> stringResource(R.string.error_timeout)
        detail.errorCode == PlaybackException.ERROR_CODE_REMOTE_ERROR -> detail.message?.takeIf { detail.cause == null }
            ?: stringResource(R.string.error_stream_remote)
        else -> stringResource(R.string.error_unknown)
    }
    // Only show a status or exception class, never private/signed URLs from exception messages.
    val diagnostic = httpStatus?.let { "HTTP $it" } ?: errorType ?: detail.errorCodeName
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
            text = "$message ($diagnostic)",
            style = MaterialTheme.typography.bodyMedium
        )
    }
}
