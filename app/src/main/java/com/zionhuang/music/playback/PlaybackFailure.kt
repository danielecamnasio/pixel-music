package com.zionhuang.music.playback

import androidx.media3.datasource.HttpDataSource
import io.ktor.client.plugins.ResponseException

/** Returns only the status code, never a request URL or authentication data. */
internal fun Throwable.remoteHttpStatus(): Int? {
    val causes = generateSequence(this) { it.cause }.toList()
    return causes.filterIsInstance<HttpDataSource.InvalidResponseCodeException>()
        .firstOrNull()?.responseCode
        ?: causes.filterIsInstance<ResponseException>().firstOrNull()?.response?.status?.value
}
