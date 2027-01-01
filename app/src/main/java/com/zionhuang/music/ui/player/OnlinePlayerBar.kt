package com.zionhuang.music.ui.player

import android.view.ViewGroup
import android.webkit.WebView
import androidx.compose.foundation.background
import androidx.compose.foundation.basicMarquee
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.systemBars
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.FilledIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.net.toUri
import com.zionhuang.music.R
import com.zionhuang.music.constants.MiniPlayerHeight
import com.zionhuang.music.playback.OfficialMusicLauncher
import com.zionhuang.music.playback.OfficialMusicLink
import com.zionhuang.music.playback.OfficialMusicPlayerActivity
import com.zionhuang.music.playback.OnlinePlayer

/** YouTube requires embedded players to be visible and at least 200x200. */
private val MinVideoSize = 200.dp
private val WideScreen = 600.dp
private val WideScreenBarWidth = 360.dp

/** 16:9 on phones; as small as allowed where the bar does not take the whole width. */
fun onlineVideoHeight(screenWidth: Dp): Dp =
    if (screenWidth >= WideScreen) MinVideoSize else (screenWidth * 9 / 16).coerceAtLeast(MinVideoSize)

/**
 * Bottom bar for online tracks: the YouTube player, with the Music controls right below it.
 * Nothing may be drawn over the video.
 */
@Composable
fun OnlinePlayerBar(
    player: OnlinePlayer,
    videoHeight: Dp,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val state by player.state.collectAsState()
    val officialUrl = OfficialMusicLink.track(state.track?.id)

    Column(
        modifier = modifier
            .windowInsetsPadding(WindowInsets.systemBars.only(WindowInsetsSides.Horizontal))
            .widthIn(max = if (videoHeight > MinVideoSize) Dp.Unspecified else WideScreenBarWidth)
            .fillMaxWidth()
            .background(MaterialTheme.colorScheme.surfaceContainerHigh)
            // Do not let touches reach the list behind the bar.
            .clickable(enabled = false) {}
    ) {
        AndroidView(
            factory = {
                WebView(it).apply {
                    layoutParams = ViewGroup.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT
                    )
                    setBackgroundColor(android.graphics.Color.BLACK)
                    player.attach(this)
                }
            },
            onRelease = player::detach,
            modifier = Modifier
                .fillMaxWidth()
                .height(videoHeight)
                // A WebView otherwise paints its background over the whole screen.
                .clipToBounds()
        )
        LinearProgressIndicator(
            progress = {
                if (state.durationMs > 0) (state.positionMs.toFloat() / state.durationMs).coerceIn(0f, 1f) else 0f
            },
            modifier = Modifier
                .fillMaxWidth()
                .height(3.dp)
        )
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier
                .fillMaxWidth()
                .height(MiniPlayerHeight - 3.dp)
                .padding(start = 12.dp, end = 4.dp)
        ) {
            Column(
                modifier = Modifier
                    .weight(1f)
                    .clickable(enabled = officialUrl != null) {
                        // The full screen player continues from the same point.
                        if (officialUrl != null &&
                            OfficialMusicPlayerActivity.open(context, officialUrl, state.positionMs / 1000)
                        ) player.pause()
                    }
            ) {
                Text(
                    text = state.track?.title ?: stringResource(R.string.online_player_loading),
                    color = MaterialTheme.colorScheme.onSurface,
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.basicMarquee()
                )
                val error = state.error
                Text(
                    text = when {
                        error == null -> state.track?.artists?.joinToString { it.name }.orEmpty()
                        OnlinePlayer.isEmbeddingForbidden(error) -> stringResource(R.string.online_player_forbidden)
                        else -> stringResource(R.string.online_player_error)
                    },
                    color = if (error == null) MaterialTheme.colorScheme.onSurfaceVariant else MaterialTheme.colorScheme.error,
                    style = MaterialTheme.typography.bodySmall,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.basicMarquee()
                )
            }

            IconButton(enabled = state.hasPrevious, onClick = player::previous) {
                Icon(painterResource(R.drawable.skip_previous), stringResource(R.string.online_player_previous))
            }
            if (state.error?.let(OnlinePlayer::isEmbeddingForbidden) == true && officialUrl != null) {
                TextButton(onClick = { OfficialMusicLauncher.openExternal(context, officialUrl.toUri()) }) {
                    Text("YouTube")
                }
            } else {
                FilledIconButton(
                    onClick = player::togglePlayPause,
                    shape = RoundedCornerShape(if (state.isPlaying) 14.dp else 22.dp),
                    modifier = Modifier.size(44.dp),
                ) {
                    Icon(
                        painter = painterResource(
                            if (state.isEnded) R.drawable.replay else if (state.isPlaying) R.drawable.pause else R.drawable.play
                        ),
                        contentDescription = stringResource(
                            if (state.isEnded) R.string.online_player_replay
                            else if (state.isPlaying) R.string.online_player_pause
                            else R.string.play
                        )
                    )
                }
            }
            IconButton(enabled = state.hasNext, onClick = player::next) {
                Icon(painterResource(R.drawable.skip_next), stringResource(R.string.online_player_next))
            }
            IconButton(onClick = player::close) {
                Icon(painterResource(R.drawable.close), stringResource(R.string.online_player_close))
            }
        }
    }
}
