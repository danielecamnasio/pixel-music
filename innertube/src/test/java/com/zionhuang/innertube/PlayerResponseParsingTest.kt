package com.zionhuang.innertube

import com.zionhuang.innertube.models.response.PlayerResponse
import kotlinx.serialization.ExperimentalSerializationApi
import kotlinx.serialization.decodeFromString
import kotlinx.serialization.json.Json
import org.junit.Assert.*
import org.junit.Test

/** Offline fixtures only: no calls to the streaming service. */
@OptIn(ExperimentalSerializationApi::class)
class PlayerResponseParsingTest {
    private val json = Json {
        ignoreUnknownKeys = true
        explicitNulls = false
    }

    @Test
    fun acceptsMissingOptionalMetadata() {
        val response = json.decodeFromString<PlayerResponse>(
            """{"playabilityStatus":{"status":"OK"},"streamingData":{"adaptiveFormats":[
                {"itag":1,"mimeType":"audio/mp4","bitrate":128000,"url":"https://example.invalid/audio","contentLength":123}
            ]}}"""
        )
        assertEquals("OK", response.playabilityStatus.status)
        val streamingData = requireNotNull(response.streamingData)
        assertTrue(streamingData.adaptiveFormats.single().isAudio)
        assertNull(response.videoDetails)
        assertEquals(0, streamingData.expiresInSeconds)
    }

    @Test
    fun preservesAccessDeniedStatus() {
        val response = json.decodeFromString<PlayerResponse>(
            """{"playabilityStatus":{"status":"LOGIN_REQUIRED","reason":"Sign-in required"}}"""
        )
        assertEquals("LOGIN_REQUIRED", response.playabilityStatus.status)
        assertNull(response.streamingData)
    }

    @Test
    fun videoWithoutWidthIsNotAudio() {
        val response = json.decodeFromString<PlayerResponse>(
            """{"playabilityStatus":{"status":"OK"},"streamingData":{"adaptiveFormats":[
                {"itag":2,"mimeType":"video/mp4","bitrate":256000}
            ]}}"""
        )
        assertFalse(response.streamingData!!.adaptiveFormats.single().isAudio)
    }
}
