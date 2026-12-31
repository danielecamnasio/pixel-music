package com.zionhuang.music.ui.component

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.systemBars
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.zionhuang.music.R
import com.zionhuang.music.constants.AppBarHeight
import com.zionhuang.music.ui.screens.Screens

@Composable
fun LibraryHeader(
    selectedRoute: String,
    showTabs: Boolean,
    onSelect: (Screens) -> Unit,
    onSearch: () -> Unit,
    onSettings: () -> Unit,
    onAddPlaylist: (() -> Unit)?,
    onBack: (() -> Unit)?,
    modifier: Modifier = Modifier,
) {
    val colors = MaterialTheme.colorScheme
    Column(
        modifier = modifier
            .fillMaxWidth()
            .background(colors.surface)
            .statusBarsPadding()
            .windowInsetsPadding(WindowInsets.systemBars.only(WindowInsetsSides.Horizontal))
    ) {
        Row(
            modifier = Modifier.fillMaxWidth().height(AppBarHeight).padding(start = 16.dp, end = 8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            if (onBack != null) {
                androidx.compose.material3.IconButton(onClick = onBack) {
                    Icon(painterResource(R.drawable.arrow_back), stringResource(R.string.musica_back))
                }
            }
            Text(
                text = when (selectedRoute) {
                    "recent_tracks" -> stringResource(R.string.musica_recent)
                    "most_played_tracks" -> stringResource(R.string.musica_most_played)
                    else -> "Musica"
                },
                color = colors.onSurface,
                fontSize = 26.sp,
                fontWeight = FontWeight.SemiBold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f)
            )
            if (onAddPlaylist != null) {
                androidx.compose.material3.IconButton(onClick = onAddPlaylist) {
                    Icon(painterResource(R.drawable.add), stringResource(R.string.create_playlist), tint = colors.primary)
                }
            }
            androidx.compose.material3.IconButton(onClick = onSearch) {
                Icon(painterResource(R.drawable.search), stringResource(R.string.search))
            }
            androidx.compose.material3.IconButton(onClick = onSettings) {
                Icon(painterResource(R.drawable.settings), stringResource(R.string.settings))
            }
        }
        if (showTabs) {
            val tabs = Screens.MainScreens
            val listState = rememberLazyListState()
            LaunchedEffect(selectedRoute) {
                val index = tabs.indexOfFirst { it.route == selectedRoute }
                if (index >= 0 && listState.layoutInfo.visibleItemsInfo.none { it.index == index }) {
                    listState.animateScrollToItem(index)
                }
            }
            LazyRow(
                state = listState,
                contentPadding = PaddingValues(horizontal = 16.dp),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.fillMaxWidth().height(54.dp)
            ) {
                items(tabs, key = { it.route }) { screen ->
                    val isSelected = selectedRoute == screen.route
                    Text(
                        text = stringResource(screen.titleId),
                        fontSize = 16.sp,
                        fontWeight = if (isSelected) FontWeight.SemiBold else FontWeight.Medium,
                        color = if (isSelected) colors.onPrimaryContainer else colors.onSurfaceVariant,
                        maxLines = 1,
                        modifier = Modifier
                            .clip(RoundedCornerShape(14.dp))
                            .background(if (isSelected) colors.primaryContainer else colors.surface)
                            .semantics { selected = isSelected }
                            .clickable(role = Role.Tab) { onSelect(screen) }
                            .padding(horizontal = 14.dp, vertical = 10.dp)
                    )
                }
            }
        }
    }
}
