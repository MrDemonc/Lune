package com.demonlab.lune.ui.sheets

import android.Manifest
import android.content.pm.PackageManager
import android.net.Uri
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.*
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.demonlab.lune.ui.components.BouncySwitch
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.lifecycle.viewmodel.compose.viewModel
import coil.compose.AsyncImage
import com.demonlab.lune.R
import androidx.compose.material.icons.automirrored.filled.QueueMusic
import com.demonlab.lune.ui.components.SongCoverImage
import com.demonlab.lune.ui.components.OptionButton
import com.demonlab.lune.ui.components.SongItem
import com.demonlab.lune.ui.components.AppBlurBackdrop
import com.demonlab.lune.ui.components.rememberBlurSheetColors
import com.demonlab.lune.ui.utils.bounceClick
import com.demonlab.lune.ui.viewmodels.MusicViewModel
import com.demonlab.lune.tools.PlaybackManager
import com.demonlab.lune.tools.SettingsManager
import com.demonlab.lune.tools.Song
import com.demonlab.lune.tools.CategoryCoverManager
import com.demonlab.lune.ui.activities.EqualizerActivity
import com.demonlab.lune.ui.utils.rememberReorderableState
import com.demonlab.lune.ui.utils.reorderable
import com.demonlab.lune.ui.utils.reorderableItem
import androidx.compose.foundation.lazy.rememberLazyListState
import kotlin.math.abs
import kotlin.math.roundToInt

private sealed interface QueueItem {
    data class Header(val title: String) : QueueItem
    data class Song(val song: com.demonlab.lune.tools.Song, val indexInSection: Int, val isFirstInSection: Boolean, val isLastInSection: Boolean) : QueueItem
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SongOptionsBottomSheet(
    song: Song,
    onDismiss: () -> Unit,
    onAddToPlaylistClick: () -> Unit,
    onEditMetadataClick: () -> Unit,
    onDeleteClick: () -> Unit,
    onHideClick: (() -> Unit)? = null
) {
    val context = LocalContext.current
    val playbackManager = remember { PlaybackManager.getInstance(context) }
    val isPlayingOrLoaded = playbackManager.currentSong != null
    val targetSong = playbackManager.currentSong ?: song
    val blurColors = rememberBlurSheetColors(targetSong)
    val sheetState = rememberBottomSheetState(
        initialValue = SheetValue.Hidden,
        enabledValues = setOf(SheetValue.Hidden, SheetValue.Expanded)
    )

    val iconTint = if (blurColors.hasBlur) {
        blurColors.primaryTint
    } else {
        MaterialTheme.colorScheme.onPrimaryContainer
    }

    val iconBgColor = if (blurColors.hasBlur) {
        if (blurColors.isDark) {
            Color.White.copy(alpha = 0.18f)
        } else {
            if (blurColors.useCustomControlsColor && blurColors.controlsColorPalette != 6) {
                blurColors.primaryTint.copy(alpha = 0.15f)
            } else {
                Color.Black.copy(alpha = 0.08f)
            }
        }
    } else {
        MaterialTheme.colorScheme.primaryContainer
    }

    val deleteIconTint = if (blurColors.hasBlur) {
        if (blurColors.isDark) Color.White else MaterialTheme.colorScheme.error
    } else {
        MaterialTheme.colorScheme.onErrorContainer
    }

    val deleteIconBg = if (blurColors.hasBlur) {
        if (blurColors.isDark) Color.White.copy(alpha = 0.18f) else MaterialTheme.colorScheme.error.copy(alpha = 0.12f)
    } else {
        MaterialTheme.colorScheme.errorContainer
    }

    val deleteTextColor = if (blurColors.hasBlur) {
        if (blurColors.isDark) Color.White else MaterialTheme.colorScheme.error
    } else {
        MaterialTheme.colorScheme.error
    }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = blurColors.containerColor,
        shape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp),
        dragHandle = null,
        scrimColor = if (blurColors.hasBlur && !blurColors.isDark) Color.Black.copy(alpha = 0.14f) else BottomSheetDefaults.ScrimColor,
        contentWindowInsets = { WindowInsets(0, 0, 0, 0) }
    ) {
        AppBlurBackdrop(
            hasBlurBackground = blurColors.hasBlur,
            isDarkTheme = blurColors.isDark,
            currentSong = targetSong,
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp),
            isSheet = true
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .navigationBarsPadding()
                    .verticalScroll(rememberScrollState())
                    .padding(bottom = 8.dp)
            ) {
                Box(
                    modifier = Modifier.fillMaxWidth(),
                    contentAlignment = Alignment.Center
                ) {
                    BottomSheetDefaults.DragHandle(
                        color = if (blurColors.hasBlur) (if (blurColors.isDark) Color.White.copy(alpha = 0.5f) else Color.Black.copy(alpha = 0.3f)) else MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 24.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    SongCoverImage(
                        coverUrl = song.coverUrl ?: song.albumArtUri,
                        contentDescription = null,
                        modifier = Modifier.size(56.dp),
                        shape = RoundedCornerShape(8.dp)
                    )
                    Spacer(modifier = Modifier.width(16.dp))
                    Column {
                        Text(
                            song.title,
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold,
                            color = blurColors.textColor,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Text(
                            "${song.artist} • ${song.album}",
                            style = MaterialTheme.typography.bodyMedium,
                            color = blurColors.textSecondaryColor,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
                Spacer(modifier = Modifier.height(8.dp))
                
                if (isPlayingOrLoaded) {
                    Surface(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp, vertical = 1.dp)
                            .bounceClick(),
                        shape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp, bottomStart = 4.dp, bottomEnd = 4.dp),
                        color = blurColors.itemContainerColor,
                        border = blurColors.itemBorderColor?.let { BorderStroke(1.dp, it) }
                    ) {
                        ListItem(
                            colors = ListItemDefaults.colors(containerColor = Color.Transparent),
                            leadingContent = {
                                Surface(
                                    shape = CircleShape,
                                    color = iconBgColor,
                                    modifier = Modifier.size(40.dp)
                                ) {
                                    Box(contentAlignment = Alignment.Center) {
                                        Icon(
                                            Icons.AutoMirrored.Filled.QueueMusic,
                                            contentDescription = null,
                                            tint = iconTint,
                                            modifier = Modifier.size(20.dp)
                                        )
                                    }
                                }
                            },
                            modifier = Modifier.clickable {
                                onDismiss()
                                playbackManager.playNext(song)
                                Toast.makeText(context, context.getString(R.string.play_next) + ": ${song.title}", Toast.LENGTH_SHORT).show()
                            }
                        ) {
                            Text(stringResource(R.string.play_next), color = blurColors.textColor)
                        }
                    }
                }

                Surface(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 1.dp)
                        .bounceClick(),
                    shape = if (isPlayingOrLoaded) RoundedCornerShape(4.dp) else RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp, bottomStart = 4.dp, bottomEnd = 4.dp),
                    color = blurColors.itemContainerColor,
                    border = blurColors.itemBorderColor?.let { BorderStroke(1.dp, it) }
                ) {
                    ListItem(
                        colors = ListItemDefaults.colors(containerColor = Color.Transparent),
                        leadingContent = {
                            Surface(
                                shape = CircleShape,
                                color = iconBgColor,
                                modifier = Modifier.size(40.dp)
                            ) {
                                Box(contentAlignment = Alignment.Center) {
                                    Icon(
                                        Icons.AutoMirrored.Filled.PlaylistAdd,
                                        contentDescription = null,
                                        tint = iconTint,
                                        modifier = Modifier.size(20.dp)
                                    )
                                }
                            }
                        },
                        modifier = Modifier.clickable {
                            onDismiss()
                            onAddToPlaylistClick()
                        }
                    ) {
                        Text(stringResource(R.string.add_to_playlist), color = blurColors.textColor)
                    }
                }
                Surface(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 1.dp)
                        .bounceClick(),
                    shape = RoundedCornerShape(4.dp),
                    color = blurColors.itemContainerColor,
                    border = blurColors.itemBorderColor?.let { BorderStroke(1.dp, it) }
                ) {
                    ListItem(
                        colors = ListItemDefaults.colors(containerColor = Color.Transparent),
                        leadingContent = {
                            Surface(
                                shape = CircleShape,
                                color = iconBgColor,
                                modifier = Modifier.size(40.dp)
                            ) {
                                Box(contentAlignment = Alignment.Center) {
                                    Icon(
                                        Icons.Default.Edit,
                                        contentDescription = null,
                                        tint = iconTint,
                                        modifier = Modifier.size(20.dp)
                                    )
                                }
                            }
                        },
                        modifier = Modifier.clickable {
                            onDismiss()
                            onEditMetadataClick()
                        }
                    ) {
                        Text(stringResource(R.string.edit_information), color = blurColors.textColor)
                    }
                }
                Surface(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 1.dp)
                        .bounceClick(),
                    shape = RoundedCornerShape(4.dp),
                    color = blurColors.itemContainerColor,
                    border = blurColors.itemBorderColor?.let { BorderStroke(1.dp, it) }
                ) {
                    ListItem(
                        colors = ListItemDefaults.colors(containerColor = Color.Transparent),
                        leadingContent = {
                            Surface(
                                shape = CircleShape,
                                color = iconBgColor,
                                modifier = Modifier.size(40.dp)
                            ) {
                                Box(contentAlignment = Alignment.Center) {
                                    Icon(
                                        Icons.Default.VisibilityOff,
                                        contentDescription = null,
                                        tint = iconTint,
                                        modifier = Modifier.size(20.dp)
                                    )
                                }
                            }
                        },
                        modifier = Modifier.clickable {
                            onDismiss()
                            if (onHideClick != null) {
                                onHideClick()
                            } else {
                                val sm = SettingsManager.getInstance(context)
                                sm.hideSong(song)
                                if (playbackManager.currentSong?.id == song.id) {
                                    playbackManager.playNextFromService(startPlayback = playbackManager.isPlaying)
                                }
                                playbackManager.removeFromQueue(song.id)
                                Toast.makeText(context, context.getString(R.string.song_hidden_success), Toast.LENGTH_SHORT).show()
                            }
                        }
                    ) {
                        Text(stringResource(R.string.hide_from_library), color = blurColors.textColor)
                    }
                }
                Surface(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 1.dp)
                        .bounceClick(),
                    shape = RoundedCornerShape(topStart = 4.dp, topEnd = 4.dp, bottomStart = 28.dp, bottomEnd = 28.dp),
                    color = blurColors.itemContainerColor,
                    border = blurColors.itemBorderColor?.let { BorderStroke(1.dp, it) }
                ) {
                    ListItem(
                        colors = ListItemDefaults.colors(containerColor = Color.Transparent),
                        leadingContent = {
                            Surface(
                                shape = CircleShape,
                                color = deleteIconBg,
                                modifier = Modifier.size(40.dp)
                            ) {
                                Box(contentAlignment = Alignment.Center) {
                                    Icon(
                                        Icons.Default.Delete,
                                        contentDescription = null,
                                        tint = deleteIconTint,
                                        modifier = Modifier.size(20.dp)
                                    )
                                }
                            }
                        },
                        modifier = Modifier.clickable {
                            onDismiss()
                            onDeleteClick()
                        }
                    ) {
                        Text(stringResource(R.string.delete_song), color = deleteTextColor)
                    }
                }
                Spacer(modifier = Modifier.height(16.dp))
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SortBottomSheet(
    sortOption: String,
    isSortAscending: Boolean,
    isCaseSensitive: Boolean,
    allowCustomOrder: Boolean = false,
    availableOptions: List<Pair<String, Int>>? = null,
    defaultSortOption: String = "ALPHABETICAL",
    defaultIsSortAscending: Boolean = true,
    defaultIsCaseSensitive: Boolean = false,
    onSortSettingsChange: (String, Boolean, Boolean) -> Unit,
    onDismiss: () -> Unit
) {
    val context = LocalContext.current
    val playbackManager = remember { PlaybackManager.getInstance(context) }
    val currentSong = playbackManager.currentSong
    val sheetState = rememberBottomSheetState(initialValue = SheetValue.Hidden)
    val blurColors = rememberBlurSheetColors(currentSong)

    val options = availableOptions ?: buildList {
        if (allowCustomOrder) {
            add("CUSTOM" to R.string.sort_custom)
        }
        add("TRACK_NUMBER" to R.string.sort_track_number)
        add("ALPHABETICAL" to R.string.sort_alphabetical)
        add("ARTIST" to R.string.sort_artist)
        add("ALBUM" to R.string.sort_album)
        add("DURATION" to R.string.sort_duration)
        add("DATE_ADDED" to R.string.sort_date_added)
    }
    val effectiveSortOption = if (options.any { it.first == sortOption }) sortOption else (options.firstOrNull()?.first ?: "ALPHABETICAL")

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = blurColors.containerColor,
        shape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp),
        dragHandle = null,
        scrimColor = if (blurColors.hasBlur && !blurColors.isDark) Color.Black.copy(alpha = 0.14f) else BottomSheetDefaults.ScrimColor,
        contentWindowInsets = { WindowInsets(0, 0, 0, 0) }
    ) {
        AppBlurBackdrop(
            hasBlurBackground = blurColors.hasBlur,
            isDarkTheme = blurColors.isDark,
            currentSong = currentSong,
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp),
            isSheet = true
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .navigationBarsPadding()
                    .verticalScroll(rememberScrollState())
                    .padding(bottom = 24.dp)
            ) {
                Box(
                    modifier = Modifier.fillMaxWidth(),
                    contentAlignment = Alignment.Center
                ) {
                    BottomSheetDefaults.DragHandle(
                        color = if (blurColors.hasBlur) (if (blurColors.isDark) Color.White.copy(alpha = 0.5f) else Color.Black.copy(alpha = 0.3f)) else MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                Text(
                    text = stringResource(R.string.sort_options_title),
                    style = MaterialTheme.typography.titleLarge,
                    fontWeight = FontWeight.Bold,
                    color = blurColors.textColor,
                    modifier = Modifier.padding(start = 24.dp, end = 24.dp, bottom = 16.dp)
                )
            
            // Top row with Pill switch and Restore button (Restore + Switch side by side on the left)
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(start = 24.dp, end = 24.dp, bottom = 16.dp),
                horizontalArrangement = Arrangement.Start,
                verticalAlignment = Alignment.CenterVertically
            ) {
                // Restore defaults circular button
                IconButton(
                    onClick = {
                        val fallbackOption = if (options.any { it.first == "ALPHABETICAL" }) "ALPHABETICAL" else (options.firstOrNull()?.first ?: "ALPHABETICAL")
                        val restoreOption = if (options.any { it.first == defaultSortOption }) defaultSortOption else fallbackOption
                        onSortSettingsChange(restoreOption, defaultIsSortAscending, defaultIsCaseSensitive)
                    },
                    modifier = Modifier
                        .size(40.dp)
                        .bounceClick()
                        .background(blurColors.itemContainerColor, CircleShape)
                ) {
                    Icon(
                        imageVector = Icons.Default.Refresh,
                        contentDescription = stringResource(R.string.restore_defaults),
                        tint = blurColors.primaryTint,
                        modifier = Modifier.size(24.dp)
                    )
                }
                
                Spacer(modifier = Modifier.width(12.dp))
                
                // Pill Ascending/Descending Toggle
                Surface(
                    shape = CircleShape,
                    color = blurColors.itemContainerColor,
                    border = blurColors.itemBorderColor?.let { BorderStroke(1.dp, it) },
                    onClick = {
                        onSortSettingsChange(effectiveSortOption, !isSortAscending, isCaseSensitive)
                    },
                    modifier = Modifier.bounceClick()
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp)
                    ) {
                        Text(
                            text = if (isSortAscending) stringResource(R.string.sort_ascending) else stringResource(R.string.sort_descending),
                            style = MaterialTheme.typography.labelMedium,
                            color = blurColors.textColor,
                            modifier = Modifier.padding(end = 8.dp)
                        )
                        BouncySwitch(
                            checked = isSortAscending,
                            onCheckedChange = {
                                onSortSettingsChange(effectiveSortOption, it, isCaseSensitive)
                            },
                            thumbContent = {
                                Icon(
                                    imageVector = if (isSortAscending) Icons.Default.ArrowUpward else Icons.Default.ArrowDownward,
                                    contentDescription = null,
                                    modifier = Modifier.size(SwitchDefaults.IconSize)
                                )
                            }
                        )
                    }
                }

                Spacer(modifier = Modifier.width(8.dp))

                // Pill Case-Sensitive Toggle
                Surface(
                    shape = CircleShape,
                    color = blurColors.itemContainerColor,
                    border = blurColors.itemBorderColor?.let { BorderStroke(1.dp, it) },
                    onClick = {
                        onSortSettingsChange(effectiveSortOption, isSortAscending, !isCaseSensitive)
                    },
                    modifier = Modifier.bounceClick()
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp)
                    ) {
                        Text(
                            text = "Aa",
                            style = MaterialTheme.typography.labelMedium,
                            fontWeight = if (isCaseSensitive) FontWeight.Bold else FontWeight.Normal,
                            color = blurColors.textColor,
                            modifier = Modifier.padding(end = 8.dp)
                        )
                        BouncySwitch(
                            checked = isCaseSensitive,
                            onCheckedChange = {
                                onSortSettingsChange(effectiveSortOption, isSortAscending, it)
                            },
                            thumbContent = {
                                Icon(
                                    imageVector = if (isCaseSensitive) Icons.Default.TextFields else Icons.Default.TextFormat,
                                    contentDescription = null,
                                    modifier = Modifier.size(SwitchDefaults.IconSize)
                                )
                            }
                        )
                    }
                }
            }

            // Options cards
            options.forEachIndexed { index, (option, stringResId) ->
                val isSelected = effectiveSortOption == option
                val shape = when (index) {
                    0 -> RoundedCornerShape(topStart = 16.dp, topEnd = 16.dp, bottomStart = 4.dp, bottomEnd = 4.dp)
                    options.lastIndex -> RoundedCornerShape(topStart = 4.dp, topEnd = 4.dp, bottomStart = 16.dp, bottomEnd = 16.dp)
                    else -> RoundedCornerShape(4.dp)
                }
                
                Surface(
                    onClick = {
                        onSortSettingsChange(option, isSortAscending, isCaseSensitive)
                    },
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 24.dp, vertical = 2.dp)
                        .bounceClick(),
                    shape = shape,
                    color = if (isSelected && blurColors.hasBlur) blurColors.primaryTint.copy(alpha = 0.2f) else blurColors.itemContainerColor,
                    border = blurColors.itemBorderColor?.let { BorderStroke(1.dp, it) }
                ) {
                    ListItem(
                        trailingContent = {
                            Surface(
                                shape = CircleShape,
                                color = if (isSelected) (if (blurColors.hasBlur) blurColors.primaryTint else MaterialTheme.colorScheme.primary) else Color.Transparent,
                                border = BorderStroke(1.dp, if (isSelected) (if (blurColors.hasBlur) blurColors.primaryTint else MaterialTheme.colorScheme.primary) else (if (blurColors.hasBlur) blurColors.textSecondaryColor else MaterialTheme.colorScheme.outline)),
                                modifier = Modifier.size(24.dp)
                            ) {
                                Box(contentAlignment = Alignment.Center) {
                                    Icon(
                                        imageVector = if (isSelected) Icons.Default.Check else Icons.Default.Close,
                                        contentDescription = null,
                                        tint = if (isSelected) (if (blurColors.hasBlur) (if (blurColors.isDark) Color.Black else Color.White) else MaterialTheme.colorScheme.onPrimary) else Color.Transparent,
                                        modifier = Modifier.size(16.dp)
                                    )
                                }
                            }
                        },
                        colors = ListItemDefaults.colors(containerColor = Color.Transparent)
                    ) {
                        Text(
                            text = stringResource(stringResId),
                            style = MaterialTheme.typography.bodyMedium,
                            fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Normal,
                            color = if (isSelected) (if (blurColors.hasBlur) blurColors.primaryTint else MaterialTheme.colorScheme.primary) else blurColors.textColor
                        )
                    }
                }
            }
        }
    }
}
}

@OptIn(ExperimentalMaterial3Api::class)
@Suppress("DEPRECATION")
@Composable
fun EqBottomSheet(
    playbackManager: PlaybackManager,
    onDismiss: () -> Unit
) {
    val currentSong = playbackManager.currentSong
    val blurColors = rememberBlurSheetColors(currentSong)
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        containerColor = blurColors.containerColor,
        shape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp),
        dragHandle = null,
        scrimColor = if (blurColors.hasBlur && !blurColors.isDark) Color.Black.copy(alpha = 0.14f) else BottomSheetDefaults.ScrimColor,
        contentWindowInsets = { WindowInsets(0, 0, 0, 0) }
    ) {
        AppBlurBackdrop(
            hasBlurBackground = blurColors.hasBlur,
            isDarkTheme = blurColors.isDark,
            currentSong = currentSong,
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp),
            isSheet = true
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .fillMaxHeight(0.9f)
                    .verticalScroll(rememberScrollState())
                    .navigationBarsPadding()
                    .padding(horizontal = 24.dp, vertical = 8.dp)
                    .padding(bottom = 16.dp),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Box(
                    modifier = Modifier.fillMaxWidth(),
                    contentAlignment = Alignment.Center
                ) {
                    BottomSheetDefaults.DragHandle(
                        color = if (blurColors.hasBlur) (if (blurColors.isDark) Color.White.copy(alpha = 0.5f) else Color.Black.copy(alpha = 0.3f)) else MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        stringResource(R.string.eq_title),
                        style = MaterialTheme.typography.titleLarge,
                        fontWeight = FontWeight.Bold,
                        color = blurColors.textColor
                    )
                    IconButton(
                        onClick = { playbackManager.toggleEq() },
                        modifier = Modifier.bounceClick()
                    ) {
                        Icon(
                            Icons.Default.PowerSettingsNew,
                            contentDescription = stringResource(R.string.cd_activate_eq),
                            tint = if (playbackManager.isEqEnabled) blurColors.primaryTint else blurColors.textSecondaryColor
                        )
                    }
                }
                
                Spacer(modifier = Modifier.height(24.dp))
                
                val isEnabled = playbackManager.isEqEnabled
                val numBands = playbackManager.getEqNumberOfBands()
                val bandRange = playbackManager.getEqBandLevelRange()
                val friendlyNames = listOf(
                    stringResource(R.string.band_sub_bass),
                    stringResource(R.string.band_bass),
                    stringResource(R.string.band_mid),
                    stringResource(R.string.band_presence),
                    stringResource(R.string.band_brilliance)
                )
                
                if (numBands > 0 && bandRange != null) {
                    val minLevel = bandRange[0]
                    val maxLevel = bandRange[1]
                    
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceEvenly
                    ) {
                        for (i in 0 until numBands) {
                            val freq = playbackManager.getEqCenterFreq(i.toShort())
                            val freqLabel = if (freq >= 1000000) "${freq / 1000000}k" else "${freq / 1000}"
                            val displayLabel = friendlyNames.getOrElse(i) { freqLabel }
                            val level = playbackManager.eqBandLevels.getOrElse(i) { 0.toShort() }
                            val value = ((level - minLevel).toFloat() / (maxLevel - minLevel).toFloat()).coerceIn(0f, 1f)
                            
                            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                                Text(
                                    displayLabel,
                                    style = MaterialTheme.typography.labelSmall,
                                    color = if(isEnabled) blurColors.textColor else blurColors.textSecondaryColor
                                )
                                Spacer(modifier = Modifier.height(16.dp))
                                Box(modifier = Modifier.height(170.dp).width(60.dp), contentAlignment = Alignment.Center) {
                                    Slider(
                                        value = value,
                                        onValueChange = { newVal ->
                                            val newLevel = (minLevel + newVal * (maxLevel - minLevel)).toInt().toShort()
                                            playbackManager.setEqBandLevel(i.toShort(), newLevel)
                                        },
                                        enabled = isEnabled,
                                        colors = SliderDefaults.colors(
                                            thumbColor = if (blurColors.hasBlur) (if (blurColors.isDark) Color.White else blurColors.primaryTint) else MaterialTheme.colorScheme.primary,
                                            activeTrackColor = if (blurColors.hasBlur) (if (blurColors.isDark) Color.White else blurColors.primaryTint) else MaterialTheme.colorScheme.primary,
                                            inactiveTrackColor = if (blurColors.hasBlur) Color.White.copy(alpha = 0.2f) else MaterialTheme.colorScheme.surfaceVariant
                                        ),
                                        modifier = Modifier
                                            .requiredWidth(170.dp)
                                            .rotate(-90f)
                                    )
                                }
                                Spacer(modifier = Modifier.height(16.dp))
                                val dbLabel = if (level > 0) "+${level/100}" else "${level/100}"
                                Text(
                                    dbLabel,
                                    style = MaterialTheme.typography.labelSmall,
                                    color = if(isEnabled) blurColors.textColor else blurColors.textSecondaryColor
                                )
                            }
                        }
                    }
                    
                    Spacer(modifier = Modifier.height(24.dp))
                    
                    val presets = playbackManager.getEqPresets()
                    if (presets.isNotEmpty()) {
                        LazyRow(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            items(presets.size) { index ->
                                val isActive = presets[index] == playbackManager.activeEqPresetName
                                FilterChip(
                                    selected = isActive,
                                    onClick = { playbackManager.applyEqPreset(index.toShort()) },
                                    label = { Text(presets[index]) },
                                    enabled = isEnabled,
                                    border = null,
                                    colors = FilterChipDefaults.filterChipColors(
                                        selectedContainerColor = if (blurColors.hasBlur) (if (blurColors.isDark) Color.White.copy(alpha = 0.25f) else Color.Black.copy(alpha = 0.12f)) else MaterialTheme.colorScheme.primaryContainer,
                                        selectedLabelColor = if (blurColors.hasBlur) blurColors.textColor else MaterialTheme.colorScheme.onPrimaryContainer,
                                        containerColor = blurColors.itemContainerColor,
                                        labelColor = blurColors.textSecondaryColor
                                    ),
                                    modifier = Modifier.bounceClick()
                                )
                            }
                        }
                    }
                } else {
                    Box(modifier = Modifier.height(170.dp), contentAlignment = Alignment.Center) {
                        Text(stringResource(R.string.eq_empty_hint), color = blurColors.textSecondaryColor)
                    }
                }
                
                Spacer(modifier = Modifier.height(32.dp))
                
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        stringResource(R.string.bass_label),
                        style = MaterialTheme.typography.titleMedium,
                        color = blurColors.textColor
                    )
                    BouncySwitch(
                        checked = playbackManager.isBassBoostEnabled,
                        onCheckedChange = { playbackManager.toggleBassBoost() },
                        thumbContent = {
                            Icon(
                                imageVector = if (playbackManager.isBassBoostEnabled) Icons.Default.Check else Icons.Default.Close,
                                contentDescription = null,
                                modifier = Modifier.size(SwitchDefaults.IconSize)
                            )
                        }
                    )
                }
                
                Spacer(modifier = Modifier.height(16.dp))
                
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        stringResource(R.string.spatial_audio_label),
                        style = MaterialTheme.typography.titleMedium,
                        color = blurColors.textColor
                    )
                    BouncySwitch(
                        checked = playbackManager.isSpatialAudioEnabled,
                        onCheckedChange = { playbackManager.toggleSpatialAudio() },
                        thumbContent = {
                            Icon(
                                imageVector = if (playbackManager.isSpatialAudioEnabled) Icons.Default.Check else Icons.Default.Close,
                                contentDescription = null,
                                modifier = Modifier.size(SwitchDefaults.IconSize)
                            )
                        }
                    )
                }
                
                Spacer(modifier = Modifier.height(24.dp))
                
                Button(
                    onClick = { playbackManager.resetEq() },
                    modifier = Modifier.fillMaxWidth().bounceClick(),
                    enabled = isEnabled,
                    colors = ButtonDefaults.buttonColors(
                        containerColor = blurColors.itemContainerColor,
                        contentColor = blurColors.textColor
                    )
                ) {
                    Icon(Icons.Default.Refresh, contentDescription = null, tint = blurColors.primaryTint)
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(stringResource(R.string.restore_defaults), color = blurColors.textColor)
                }
                Spacer(modifier = Modifier.height(16.dp))
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun QueueBottomSheet(
    playbackManager: PlaybackManager,
    onDismiss: () -> Unit
) {
    val context = LocalContext.current
    val musicViewModel: MusicViewModel = viewModel()
    val currentSong = playbackManager.currentSong
    val blurColors = rememberBlurSheetColors(currentSong)
    var optionsSong by remember { mutableStateOf<Song?>(null) }
    var showOptionsSheet by remember { mutableStateOf(false) }
    var showAddToPlaylist by remember { mutableStateOf(false) }
    var showEditSheet by remember { mutableStateOf(false) }

    val fullQueue = playbackManager.getCurrentQueue()
    val currentIdxInFull = fullQueue.indexOfFirst { it.id == currentSong?.id }
    
    // Up Next is the part of the queue after the current song
    val upNextSongs = remember(fullQueue, currentIdxInFull) {
        if (currentIdxInFull != -1 && currentIdxInFull < fullQueue.size - 1) {
            fullQueue.subList(currentIdxInFull + 1, fullQueue.size)
        } else {
            emptyList()
        }
    }

    var isRecentlyPlayedExpanded by remember { mutableStateOf(false) }

    val historyHeaderCount = if (playbackManager.recentlyPlayed.isNotEmpty()) 1 else 0
    val historyItemsCount = if (isRecentlyPlayedExpanded && playbackManager.recentlyPlayed.isNotEmpty()) playbackManager.recentlyPlayed.size else 0
    val historySpacerCount = if (isRecentlyPlayedExpanded && playbackManager.recentlyPlayed.isNotEmpty()) 1 else 0
    val nowPlayingItemCount = if (currentSong != null) 1 else 0
    val upNextHeaderCount = 1

    val upNextOffset = historyHeaderCount + historyItemsCount + historySpacerCount + nowPlayingItemCount + upNextHeaderCount

    val listState = rememberLazyListState()
    val reorderState = rememberReorderableState(
        listState = listState,
        canDragOver = { it >= upNextOffset && it < upNextOffset + upNextSongs.size },
        onMove = { from, to ->
            val fromIdx = from - upNextOffset
            val toIdx = to - upNextOffset
            if (fromIdx in upNextSongs.indices && toIdx in upNextSongs.indices) {
                playbackManager.reorderQueue(fromIdx + currentIdxInFull + 1, toIdx + currentIdxInFull + 1)
            }
        }
    )

    if (showOptionsSheet && optionsSong != null) {
        SongOptionsBottomSheet(
            song = optionsSong!!,
            onDismiss = { showOptionsSheet = false },
            onAddToPlaylistClick = { 
                showOptionsSheet = false
                showAddToPlaylist = true 
            },
            onEditMetadataClick = {
                showOptionsSheet = false
                showEditSheet = true
            },
            onDeleteClick = {
                showOptionsSheet = false
                Toast.makeText(context, "Funcionalidad de borrado disponible en la lista principal", Toast.LENGTH_SHORT).show()
            },
        )
    }

    if (showAddToPlaylist && optionsSong != null) {
        AddToPlaylistDialog(
            song = optionsSong!!,
            viewModel = musicViewModel,
            playbackManager = playbackManager,
            onDismiss = { showAddToPlaylist = false }
        )
    }

    if (showEditSheet && optionsSong != null) {
        EditSongBottomSheet(
            song = optionsSong!!,
            onDismiss = { showEditSheet = false },
            onRestore = {
                musicViewModel.restoreOriginalMetadata(
                    song = optionsSong!!,
                    onSuccess = {
                        val updatedSong = musicViewModel.allSongs.find { it.id == optionsSong!!.id }
                        if (updatedSong != null) {
                            playbackManager.updateSongMetadata(updatedSong)
                        }
                        showEditSheet = false
                        Toast.makeText(context, context.getString(R.string.info_restored), Toast.LENGTH_SHORT).show()
                    }
                )
            },
            onSave = { updatedTitle, updatedArtist, updatedAlbum, updatedGenre, updatedCoverUri ->
                musicViewModel.updateMetadata(
                    song = optionsSong!!,
                    title = updatedTitle,
                    artist = updatedArtist,
                    album = updatedAlbum,
                    genre = updatedGenre,
                    coverUri = updatedCoverUri,
                    onSuccess = {
                        val updatedSong = optionsSong!!.copy(
                            title = updatedTitle,
                            artist = updatedArtist,
                            album = updatedAlbum,
                            genre = updatedGenre,
                            coverUrl = updatedCoverUri?.toString() ?: optionsSong!!.coverUrl
                        )
                        playbackManager.updateSongMetadata(updatedSong)
                        Toast.makeText(context, context.getString(R.string.info_updated), Toast.LENGTH_SHORT).show()
                        showEditSheet = false
                    }
                )
            }
        )
    }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        containerColor = blurColors.containerColor,
        shape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp),
        dragHandle = null,
        scrimColor = if (blurColors.hasBlur && !blurColors.isDark) Color.Black.copy(alpha = 0.14f) else BottomSheetDefaults.ScrimColor,
        contentWindowInsets = { WindowInsets(0, 0, 0, 0) }
    ) {
        val activePlaylist = playbackManager.activePlaylist
        
        AppBlurBackdrop(
            hasBlurBackground = blurColors.hasBlur,
            isDarkTheme = blurColors.isDark,
            currentSong = currentSong,
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp),
            isSheet = true
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .fillMaxHeight(0.85f)
                    .navigationBarsPadding()
            ) {
                Box(
                    modifier = Modifier.fillMaxWidth(),
                    contentAlignment = Alignment.Center
                ) {
                    BottomSheetDefaults.DragHandle(
                        color = if (blurColors.hasBlur) (if (blurColors.isDark) Color.White.copy(alpha = 0.5f) else Color.Black.copy(alpha = 0.3f)) else MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                Text(
                    stringResource(R.string.player_queue),
                    style = MaterialTheme.typography.titleLarge,
                    fontWeight = FontWeight.Bold,
                    color = blurColors.textColor,
                    modifier = Modifier.padding(bottom = 16.dp, start = 16.dp, end = 16.dp)
                )

                LazyColumn(
                    state = listState,
                    modifier = Modifier
                        .fillMaxWidth()
                        .reorderable(reorderState)
                ) {
                    // 1. Recently Played Section
                    if (playbackManager.recentlyPlayed.isNotEmpty()) {
                        item {
                            val arrowRotation by animateFloatAsState(
                                targetValue = if (isRecentlyPlayedExpanded) 180f else 0f,
                                animationSpec = tween(durationMillis = 250),
                                label = "recently_played_arrow"
                            )
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clickable { isRecentlyPlayedExpanded = !isRecentlyPlayedExpanded }
                                    .padding(horizontal = 16.dp, vertical = 6.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Text(
                                        text = stringResource(R.string.recently_played),
                                        style = MaterialTheme.typography.labelLarge,
                                        color = blurColors.textSecondaryColor
                                    )
                                    Spacer(modifier = Modifier.width(8.dp))
                                    Surface(
                                        shape = CircleShape,
                                        color = blurColors.itemContainerColor
                                    ) {
                                        Text(
                                            text = "${playbackManager.recentlyPlayed.size}",
                                            style = MaterialTheme.typography.labelSmall,
                                            color = blurColors.textSecondaryColor,
                                            modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                                        )
                                    }
                                }
                                IconButton(
                                    onClick = { isRecentlyPlayedExpanded = !isRecentlyPlayedExpanded },
                                    modifier = Modifier.size(32.dp).bounceClick()
                                ) {
                                    Icon(
                                        imageVector = Icons.Default.KeyboardArrowDown,
                                        contentDescription = null,
                                        tint = blurColors.textSecondaryColor,
                                        modifier = Modifier
                                            .size(22.dp)
                                            .rotate(arrowRotation)
                                    )
                                }
                            }
                        }
                        if (isRecentlyPlayedExpanded) {
                            itemsIndexed(playbackManager.recentlyPlayed, key = { index, s -> "history_${s.id}_$index" }) { index, song ->
                                SongItem(
                                    isFirst = index == 0,
                                    isLast = index == playbackManager.recentlyPlayed.lastIndex,
                                    song = song,
                                    currentlyPlaying = false,
                                    isPlaying = false,
                                    hasBlurBackground = blurColors.hasBlur,
                                    useCustomControlsColor = blurColors.useCustomControlsColor,
                                    controlsColorPalette = blurColors.controlsColorPalette,
                                    modifier = Modifier.graphicsLayer { alpha = 0.6f },
                                    onClick = {
                                        playbackManager.play(song)
                                    },
                                    onOptionsClick = {
                                        optionsSong = song
                                        showOptionsSheet = true
                                    },
                                    onFavoriteClick = { s ->
                                        playbackManager.toggleFavorite(s)?.let { updated ->
                                            musicViewModel.syncFavoriteStatusInMemory(updated.id, updated.isFavorite)
                                        }
                                    }
                                )
                            }
                            item { Spacer(modifier = Modifier.height(12.dp)) }
                        }
                    }

                    // 2. Now Playing Section
                    if (currentSong != null) {
                        item {
                            Text(
                                stringResource(R.string.queue_now_playing),
                                style = MaterialTheme.typography.labelLarge,
                                fontWeight = FontWeight.SemiBold,
                                color = blurColors.primaryTint,
                                modifier = Modifier.padding(bottom = 8.dp, start = 16.dp, end = 16.dp)
                            )
                            SongItem(
                                isFirst = true,
                                isLast = true,
                                song = currentSong,
                                currentlyPlaying = true,
                                isPlaying = playbackManager.isPlaying,
                                hasBlurBackground = blurColors.hasBlur,
                                useCustomControlsColor = blurColors.useCustomControlsColor,
                                controlsColorPalette = blurColors.controlsColorPalette,
                                onClick = { onDismiss() },
                                onOptionsClick = {
                                    optionsSong = currentSong
                                    showOptionsSheet = true
                                },
                                onFavoriteClick = { song ->
                                    playbackManager.toggleFavorite(song)?.let { updated ->
                                        musicViewModel.syncFavoriteStatusInMemory(updated.id, updated.isFavorite)
                                    }
                                }
                            )
                            Spacer(modifier = Modifier.height(16.dp))
                        }
                    }
                    
                    // 3. Up Next Section
                    item {
                        Text(
                            stringResource(R.string.queue_up_next),
                            style = MaterialTheme.typography.labelLarge,
                            fontWeight = FontWeight.SemiBold,
                            color = blurColors.textColor,
                            modifier = Modifier.padding(vertical = 8.dp, horizontal = 16.dp)
                        )
                    }

                    itemsIndexed(upNextSongs, key = { index, s -> "song_${s.id}_$index" }) { index, song ->
                        val isFirst = index == 0
                        val isLast = index == upNextSongs.lastIndex
                        
                        var rawOffset by remember { mutableFloatStateOf(0f) }
                        var isSwiping by remember { mutableStateOf(false) }
                        val displayOffset by animateFloatAsState(
                            targetValue = if (isSwiping) rawOffset else 0f,
                            animationSpec = if (isSwiping) snap() else tween(durationMillis = 250),
                            label = "swipe"
                        )
                        val threshold = with(LocalDensity.current) { 80.dp.toPx() }
                        val maxOffset = with(LocalDensity.current) { 150.dp.toPx() }

                        Box(modifier = Modifier.reorderableItem(reorderState, index + upNextOffset)) {
                            val swipeProgress = (abs(displayOffset) / threshold).coerceAtMost(1f)
                            if (displayOffset > 0f) {
                                Box(
                                    modifier = Modifier
                                        .align(Alignment.CenterStart)
                                        .padding(start = 24.dp)
                                        .size(40.dp)
                                        .graphicsLayer {
                                            alpha = swipeProgress
                                            scaleX = swipeProgress
                                            scaleY = swipeProgress
                                        }
                                        .clip(CircleShape)
                                        .background(if (blurColors.hasBlur) Color(0xFFE53935).copy(alpha = 0.85f) else MaterialTheme.colorScheme.errorContainer),
                                    contentAlignment = Alignment.Center
                                ) {
                                    Icon(
                                        Icons.Default.Delete,
                                        contentDescription = null,
                                        tint = if (blurColors.hasBlur) Color.White else MaterialTheme.colorScheme.onErrorContainer,
                                        modifier = Modifier.size(20.dp)
                                    )
                                }
                            }
                            if (displayOffset < 0f) {
                                Box(
                                    modifier = Modifier
                                        .align(Alignment.CenterEnd)
                                        .padding(end = 24.dp)
                                        .size(40.dp)
                                        .graphicsLayer {
                                            alpha = swipeProgress
                                            scaleX = swipeProgress
                                            scaleY = swipeProgress
                                        }
                                        .clip(CircleShape)
                                        .background(if (blurColors.hasBlur) blurColors.primaryTint.copy(alpha = 0.85f) else MaterialTheme.colorScheme.tertiaryContainer),
                                    contentAlignment = Alignment.Center
                                ) {
                                    Icon(
                                        Icons.Default.SkipNext,
                                        contentDescription = null,
                                        tint = if (blurColors.hasBlur) (if (blurColors.isDark) Color.Black else Color.White) else MaterialTheme.colorScheme.onTertiaryContainer,
                                        modifier = Modifier.size(20.dp)
                                    )
                                }
                            }
                            Box(modifier = Modifier.offset { IntOffset(displayOffset.roundToInt(), 0) }) {
                                SongItem(
                                    isFirst = isFirst,
                                    isLast = isLast,
                                    song = song,
                                    currentlyPlaying = false,
                                    isPlaying = false,
                                    hasBlurBackground = blurColors.hasBlur,
                                    useCustomControlsColor = blurColors.useCustomControlsColor,
                                    controlsColorPalette = blurColors.controlsColorPalette,
                                    onClick = {
                                        playbackManager.play(song, activePlaylist, playbackManager.activePlaylistId, playbackManager.activeCategory, fromQueue = true)
                                    },
                                    onOptionsClick = {
                                        optionsSong = song
                                        showOptionsSheet = true
                                    },
                                    onFavoriteClick = { s ->
                                        playbackManager.toggleFavorite(s)?.let { updated ->
                                            musicViewModel.syncFavoriteStatusInMemory(updated.id, updated.isFavorite)
                                        }
                                    },
                                    modifier = Modifier.pointerInput(song.id) {
                                        detectHorizontalDragGestures(
                                            onDragStart = {
                                                rawOffset = 0f
                                                isSwiping = true
                                            },
                                            onDragEnd = {
                                                isSwiping = false
                                                if (rawOffset < -threshold) {
                                                    playbackManager.moveToNextInQueue(song.id)
                                                } else if (rawOffset > threshold) {
                                                    playbackManager.removeFromQueue(song.id)
                                                }
                                                rawOffset = 0f
                                            },
                                            onDragCancel = {
                                                isSwiping = false
                                                rawOffset = 0f
                                            },
                                            onHorizontalDrag = { _, dragAmount ->
                                                rawOffset = (rawOffset + dragAmount).coerceIn(-maxOffset, maxOffset)
                                            }
                                        )
                                    }
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class, ExperimentalFoundationApi::class)
@Composable
fun PlayerOptionsBottomSheet(
    playbackManager: PlaybackManager,
    showWaveform: Boolean = false,
    onToggleWaveform: () -> Unit = {},
    onRefreshSongs: (() -> Unit)? = null,
    onSyncFavorite: ((Long, Boolean) -> Unit)? = null,
    onDismiss: () -> Unit,
    onAddToPlaylistClick: () -> Unit = {},
    onShowVisualizerSettings: () -> Unit,
    onShowLyrics: () -> Unit = {}
) {
    val currentSong = playbackManager.currentSong
    val blurColors = rememberBlurSheetColors(currentSong)
    val context = LocalContext.current
    val settingsManager = remember { SettingsManager.getInstance(context) }
    val sheetState = rememberBottomSheetState(
        initialValue = SheetValue.Hidden,
        enabledValues = setOf(SheetValue.Hidden, SheetValue.Expanded)
    )

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = blurColors.containerColor,
        shape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp),
        dragHandle = null,
        scrimColor = if (blurColors.hasBlur && !blurColors.isDark) Color.Black.copy(alpha = 0.14f) else BottomSheetDefaults.ScrimColor,
        contentWindowInsets = { WindowInsets(0, 0, 0, 0) }
    ) {
        AppBlurBackdrop(
            hasBlurBackground = blurColors.hasBlur,
            isDarkTheme = blurColors.isDark,
            currentSong = currentSong,
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp),
            isSheet = true
        ) {
            var showCustomTimerDialog by remember { mutableStateOf(false) }
            var showFilterDurationDialog by remember { mutableStateOf(false) }

            if (showCustomTimerDialog) {
                CustomSleepTimerDialog(
                    currentMinutes = playbackManager.sleepTimerMinutes,
                    currentSong = currentSong,
                    onDismiss = { showCustomTimerDialog = false },
                    onSetTimer = { minutes ->
                        playbackManager.setCustomSleepTimer(minutes)
                    }
                )
            }

            if (showFilterDurationDialog) {
                FilterDurationDialog(
                    currentSong = currentSong,
                    settingsManager = settingsManager,
                    onDismiss = { showFilterDurationDialog = false },
                    onRefreshSongs = onRefreshSongs
                )
            }

            var sliderValue by remember { mutableStateOf(playbackManager.currentVolumePercent) }
            var lastNonZeroVolume by remember { mutableStateOf(if (playbackManager.currentVolumePercent > 0f) playbackManager.currentVolumePercent else 0.5f) }

            LaunchedEffect(playbackManager.currentVolumePercent) {
                sliderValue = playbackManager.currentVolumePercent
                if (playbackManager.currentVolumePercent > 0f) {
                    lastNonZeroVolume = playbackManager.currentVolumePercent
                }
            }

            var speedValue by remember { mutableStateOf(playbackManager.playbackSpeed) }
            LaunchedEffect(playbackManager.playbackSpeed) {
                speedValue = playbackManager.playbackSpeed
            }

            val volumeIcon = when {
                sliderValue == 0f -> Icons.AutoMirrored.Filled.VolumeOff
                playbackManager.currentOutputIcon == Icons.Default.Headphones -> Icons.Default.Headphones
                sliderValue < 0.5f -> Icons.AutoMirrored.Filled.VolumeDown
                else -> Icons.AutoMirrored.Filled.VolumeUp
            }

            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .navigationBarsPadding()
                    .verticalScroll(rememberScrollState())
                    .padding(bottom = 24.dp)
            ) {
                Box(
                    modifier = Modifier.fillMaxWidth(),
                    contentAlignment = Alignment.Center
                ) {
                    BottomSheetDefaults.DragHandle(
                        color = if (blurColors.hasBlur) (if (blurColors.isDark) Color.White.copy(alpha = 0.5f) else Color.Black.copy(alpha = 0.3f)) else MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }

                // Audio device header
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 24.dp, vertical = 2.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.Center
                ) {
                    Icon(
                        imageVector = playbackManager.currentOutputIcon,
                        contentDescription = null,
                        tint = if (blurColors.hasBlur) (if (blurColors.isDark) Color.White else blurColors.primaryTint) else MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(18.dp)
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(
                        text = playbackManager.currentOutputName,
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.SemiBold,
                        color = if (blurColors.hasBlur) blurColors.textColor else MaterialTheme.colorScheme.onSurface
                    )
                }

                Spacer(modifier = Modifier.height(14.dp))

                // Volume Bar
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 20.dp, vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Box(
                        modifier = Modifier
                            .size(36.dp)
                            .bounceClick(0.92f)
                            .clip(CircleShape)
                            .clickable {
                                if (sliderValue > 0f) {
                                    lastNonZeroVolume = sliderValue
                                    playbackManager.setVolume(0f)
                                } else {
                                    playbackManager.setVolume(if (lastNonZeroVolume > 0f) lastNonZeroVolume else 0.5f)
                                }
                            },
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = volumeIcon,
                            contentDescription = playbackManager.currentOutputName,
                            tint = if (blurColors.hasBlur) (if (blurColors.isDark) Color.White else blurColors.textColor) else MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(24.dp)
                        )
                    }

                    Spacer(modifier = Modifier.width(8.dp))

                    val volumeSliderState = remember { SliderState(sliderValue.coerceIn(0f, 1f)) }
                    LaunchedEffect(sliderValue) {
                        volumeSliderState.value = sliderValue.coerceIn(0f, 1f)
                    }

                    Slider(
                        state = volumeSliderState,
                        onValueChange = {
                            sliderValue = it
                            playbackManager.setVolume(it)
                        },
                        thumb = { _ -> },
                        modifier = Modifier
                            .weight(1f)
                            .padding(horizontal = 4.dp),
                        colors = SliderDefaults.colors(
                            activeTrackColor = if (blurColors.hasBlur) (if (blurColors.isDark) Color.White else blurColors.primaryTint) else MaterialTheme.colorScheme.primary,
                            inactiveTrackColor = if (blurColors.hasBlur) (if (blurColors.isDark) Color.White.copy(alpha = 0.3f) else blurColors.primaryTint.copy(alpha = 0.2f)) else MaterialTheme.colorScheme.primary.copy(alpha = 0.2f)
                        )
                    )

                    Box(
                        modifier = Modifier.width(44.dp),
                        contentAlignment = Alignment.CenterEnd
                    ) {
                        Text(
                            text = "${(sliderValue * 100).toInt()}%",
                            style = MaterialTheme.typography.labelMedium,
                            color = if (blurColors.hasBlur) blurColors.textSecondaryColor else MaterialTheme.colorScheme.onSurfaceVariant,
                            textAlign = TextAlign.End
                        )
                    }
                }

                Spacer(modifier = Modifier.height(4.dp))

                // Music Sleep Timer Bar
                var timerMinutes by remember { mutableIntStateOf(playbackManager.sleepTimerMinutes) }
                LaunchedEffect(playbackManager.sleepTimerMinutes) {
                    timerMinutes = playbackManager.sleepTimerMinutes
                }

                val isTimerActive = timerMinutes > 0
                val timerSliderState = remember {
                    SliderState((timerMinutes / 120f).coerceIn(0f, 1f))
                }
                LaunchedEffect(timerMinutes) {
                    timerSliderState.value = (timerMinutes / 120f).coerceIn(0f, 1f)
                }

                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 20.dp, vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Box(
                        modifier = Modifier
                            .size(36.dp)
                            .bounceClick(0.92f)
                            .clip(CircleShape)
                            .combinedClickable(
                                onClick = {
                                    playbackManager.toggleSleepTimer()
                                },
                                onLongClick = {
                                    showCustomTimerDialog = true
                                }
                            ),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = if (isTimerActive) Icons.Default.Bedtime else Icons.Default.BedtimeOff,
                            contentDescription = stringResource(R.string.option_timer),
                            tint = if (isTimerActive) {
                                if (blurColors.hasBlur) (if (blurColors.isDark) Color.White else blurColors.primaryTint) else MaterialTheme.colorScheme.primary
                            } else {
                                if (blurColors.hasBlur) (if (blurColors.isDark) Color.White.copy(alpha = 0.38f) else Color.Black.copy(alpha = 0.35f)) else MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.38f)
                            },
                            modifier = Modifier.size(24.dp)
                        )
                    }

                    Spacer(modifier = Modifier.width(8.dp))

                    Slider(
                        state = timerSliderState,
                        onValueChange = { newValue ->
                            val rawMinutes = (newValue * 120f).roundToInt()
                            val minutes = ((rawMinutes / 5f).roundToInt() * 5).coerceIn(0, 120)
                            timerMinutes = minutes
                            playbackManager.setCustomSleepTimer(minutes)
                        },
                        thumb = { _ -> },
                        modifier = Modifier
                            .weight(1f)
                            .padding(horizontal = 4.dp),
                        colors = SliderDefaults.colors(
                            activeTrackColor = if (isTimerActive) {
                                if (blurColors.hasBlur) (if (blurColors.isDark) Color.White else blurColors.primaryTint) else MaterialTheme.colorScheme.primary
                            } else {
                                if (blurColors.hasBlur) (if (blurColors.isDark) Color.White.copy(alpha = 0.25f) else Color.Black.copy(alpha = 0.15f)) else MaterialTheme.colorScheme.onSurface.copy(alpha = 0.15f)
                            },
                            inactiveTrackColor = if (isTimerActive) {
                                if (blurColors.hasBlur) (if (blurColors.isDark) Color.White.copy(alpha = 0.3f) else blurColors.primaryTint.copy(alpha = 0.2f)) else MaterialTheme.colorScheme.primary.copy(alpha = 0.2f)
                            } else {
                                if (blurColors.hasBlur) (if (blurColors.isDark) Color.White.copy(alpha = 0.15f) else Color.Black.copy(alpha = 0.08f)) else MaterialTheme.colorScheme.onSurface.copy(alpha = 0.08f)
                            }
                        )
                    )

                    Box(
                        modifier = Modifier.width(48.dp),
                        contentAlignment = Alignment.CenterEnd
                    ) {
                        Text(
                            text = if (isTimerActive) {
                                if (timerMinutes >= 60) {
                                    val h = timerMinutes / 60
                                    val m = timerMinutes % 60
                                    if (m == 0) "${h}h" else "${h}h${m}m"
                                } else {
                                    "${timerMinutes}m"
                                }
                            } else {
                                stringResource(R.string.filter_duration_off)
                            },
                            style = MaterialTheme.typography.labelMedium,
                            fontWeight = if (isTimerActive) FontWeight.Bold else FontWeight.Normal,
                            color = if (isTimerActive) {
                                if (blurColors.hasBlur) blurColors.textSecondaryColor else MaterialTheme.colorScheme.onSurfaceVariant
                            } else {
                                if (blurColors.hasBlur) (if (blurColors.isDark) Color.White.copy(alpha = 0.38f) else Color.Black.copy(alpha = 0.35f)) else MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.38f)
                            },
                            textAlign = TextAlign.End,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }

                Spacer(modifier = Modifier.height(4.dp))

                // Playback Speed Bar
                val speedSteps = listOf(0.25f, 0.5f, 0.75f, 1.0f, 1.25f, 1.5f, 2.0f)
                Surface(
                    shape = CircleShape,
                    color = if (blurColors.hasBlur) (if (blurColors.isDark) Color.White.copy(alpha = 0.15f) else Color.Black.copy(alpha = 0.08f)) else MaterialTheme.colorScheme.surfaceVariant,
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 20.dp, vertical = 6.dp)
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(4.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        speedSteps.forEach { speedOption ->
                            val isSelected = Math.abs(speedOption - speedValue) < 0.05f
                            Surface(
                                onClick = {
                                    speedValue = speedOption
                                    playbackManager.updatePlaybackSpeed(speedOption)
                                },
                                shape = CircleShape,
                                color = if (isSelected) {
                                    if (blurColors.hasBlur) (if (blurColors.isDark) Color.White else blurColors.primaryTint) else MaterialTheme.colorScheme.primary
                                } else Color.Transparent,
                                contentColor = if (isSelected) {
                                    if (blurColors.hasBlur) (if (blurColors.isDark) Color.Black.copy(alpha = 0.75f) else Color.White) else MaterialTheme.colorScheme.onPrimary
                                } else {
                                    if (blurColors.hasBlur) blurColors.textColor else MaterialTheme.colorScheme.onSurfaceVariant
                                },
                                modifier = Modifier.weight(1f)
                            ) {
                                Text(
                                    text = if (speedOption == 1.0f) "1x" else "${speedOption}x",
                                    style = MaterialTheme.typography.labelSmall,
                                    textAlign = TextAlign.Center,
                                    modifier = Modifier.padding(vertical = 6.dp)
                                )
                            }
                        }
                    }
                }

                Spacer(modifier = Modifier.height(18.dp))

                // Dedicated audio options row: Filter, Crossfade, Automix, Visualizer, Share
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 4.dp, vertical = 6.dp),
                    horizontalArrangement = Arrangement.SpaceEvenly
                ) {
                    // 1. Filter Short Audios (Excluir audios cortos)
                    Box(Modifier.weight(1f), contentAlignment = Alignment.Center) {
                        OptionButton(
                            icon = Icons.Default.FilterAlt,
                            label = if (settingsManager.isFilterDurationEnabled && settingsManager.filterMinDurationSeconds > 0) {
                                "${settingsManager.filterMinDurationSeconds}s"
                            } else {
                                stringResource(R.string.option_filter_short_audios)
                            },
                            active = settingsManager.isFilterDurationEnabled,
                            onClick = { showFilterDurationDialog = true },
                            onLongClick = { showFilterDurationDialog = true }
                        )
                    }

                    // 2. Crossfade
                    Box(Modifier.weight(1f), contentAlignment = Alignment.Center) {
                        OptionButton(
                            icon = Icons.Default.Tune,
                            label = stringResource(R.string.option_crossfade),
                            active = playbackManager.isCrossfade,
                            onClick = { playbackManager.toggleCrossfade() }
                        )
                    }

                    // 3. Automix
                    Box(Modifier.weight(1f), contentAlignment = Alignment.Center) {
                        OptionButton(
                            icon = Icons.Default.AutoAwesome,
                            label = stringResource(R.string.option_automix),
                            active = playbackManager.isAutomix,
                            onClick = { playbackManager.toggleAutomix() }
                        )
                    }

                    // 4. Waveform Visualizer
                    Box(Modifier.weight(1f), contentAlignment = Alignment.Center) {
                        OptionButton(
                            icon = Icons.Default.Audiotrack,
                            label = stringResource(R.string.option_visualizer),
                            active = playbackManager.isFullPlayerVisualizerEnabled || playbackManager.isMiniPlayerVisualizerEnabled,
                            onClick = onShowVisualizerSettings
                        )
                    }

                    // 5. Share
                    Box(Modifier.weight(1f), contentAlignment = Alignment.Center) {
                        OptionButton(
                            icon = Icons.Default.Share,
                            label = stringResource(R.string.option_share),
                            active = false,
                            onClick = {
                                currentSong?.let { song ->
                                    try {
                                        val shareIntent = android.content.Intent(android.content.Intent.ACTION_SEND).apply {
                                            type = "audio/*"
                                            putExtra(android.content.Intent.EXTRA_STREAM, song.uri)
                                            addFlags(android.content.Intent.FLAG_GRANT_READ_URI_PERMISSION)
                                        }
                                        context.startActivity(android.content.Intent.createChooser(shareIntent, context.getString(R.string.option_share)))
                                    } catch (e: Exception) {
                                        e.printStackTrace()
                                    }
                                }
                            }
                        )
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun VisualizerSettingsBottomSheet(
    playbackManager: PlaybackManager,
    onClose: () -> Unit,
    onRequestPermission: () -> Unit
) {
    val context = LocalContext.current
    val currentSong = playbackManager.currentSong
    val blurColors = rememberBlurSheetColors(currentSong)
    fun toggleVisualizer(isFull: Boolean) {
        val hasPermission = ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED
        if (!hasPermission) {
            onRequestPermission()
        } else {
            if (isFull) playbackManager.toggleFullPlayerVisualizer()
            else playbackManager.toggleMiniPlayerVisualizer()
        }
    }

    val sheetState = rememberBottomSheetState(
        initialValue = SheetValue.Hidden,
        enabledValues = setOf(SheetValue.Hidden, SheetValue.Expanded)
    )

    ModalBottomSheet(
        onDismissRequest = onClose,
        sheetState = sheetState,
        containerColor = blurColors.containerColor,
        shape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp),
        dragHandle = null,
        contentWindowInsets = { WindowInsets(0, 0, 0, 0) }
    ) {
        AppBlurBackdrop(
            hasBlurBackground = blurColors.hasBlur,
            isDarkTheme = blurColors.isDark,
            currentSong = currentSong,
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp),
            isSheet = true
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .navigationBarsPadding()
                    .padding(horizontal = 24.dp)
                    .padding(bottom = 24.dp)
            ) {
                Box(
                    modifier = Modifier.fillMaxWidth(),
                    contentAlignment = Alignment.Center
                ) {
                    BottomSheetDefaults.DragHandle(
                        color = if (blurColors.hasBlur) (if (blurColors.isDark) Color.White.copy(alpha = 0.5f) else Color.Black.copy(alpha = 0.3f)) else MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                Text(
                    stringResource(R.string.option_visualizer),
                    style = MaterialTheme.typography.titleLarge,
                    fontWeight = FontWeight.Bold,
                    color = blurColors.textColor,
                    modifier = Modifier.padding(bottom = 24.dp)
                )

                ListItem(
                    colors = ListItemDefaults.colors(containerColor = Color.Transparent),
                    trailingContent = {
                        BouncySwitch(
                            checked = playbackManager.isFullPlayerVisualizerEnabled,
                            onCheckedChange = { toggleVisualizer(true) },
                            thumbContent = {
                                Icon(
                                    imageVector = if (playbackManager.isFullPlayerVisualizerEnabled) Icons.Default.Check else Icons.Default.Close,
                                    contentDescription = null,
                                    modifier = Modifier.size(SwitchDefaults.IconSize)
                                )
                            }
                        )
                    },
                    modifier = Modifier.clickable { toggleVisualizer(true) }
                ) {
                    Text(stringResource(R.string.visualizer_full_player), color = blurColors.textColor)
                }

                ListItem(
                    colors = ListItemDefaults.colors(containerColor = Color.Transparent),
                    trailingContent = {
                        BouncySwitch(
                            checked = playbackManager.isMiniPlayerVisualizerEnabled,
                            onCheckedChange = { toggleVisualizer(false) },
                            thumbContent = {
                                Icon(
                                    imageVector = if (playbackManager.isMiniPlayerVisualizerEnabled) Icons.Default.Check else Icons.Default.Close,
                                    contentDescription = null,
                                    modifier = Modifier.size(SwitchDefaults.IconSize)
                                )
                            }
                        )
                    },
                    modifier = Modifier.clickable { toggleVisualizer(false) }
                ) {
                    Text(stringResource(R.string.visualizer_mini_player), color = blurColors.textColor)
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun EditSongBottomSheet(
    song: Song,
    onDismiss: () -> Unit,
    onRestore: () -> Unit,
    onSave: (title: String, artist: String, album: String, genre: String, coverUri: Uri?) -> Unit
) {
    val context = LocalContext.current
    val playbackManager = remember { PlaybackManager.getInstance(context) }
    val currentSong = playbackManager.currentSong ?: song
    val blurColors = rememberBlurSheetColors(currentSong)
    var title by remember { mutableStateOf(song.title) }
    var artist by remember { mutableStateOf(song.artist) }
    var album by remember { mutableStateOf(song.album) }
    var genre by remember { mutableStateOf(song.genre ?: "") }
    var selectedCoverUri by remember { mutableStateOf<Uri?>(null) }
    val photoPickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickVisualMedia(),
        onResult = { uri -> selectedCoverUri = uri }
    )

    val textFieldColors = OutlinedTextFieldDefaults.colors(
        focusedTextColor = blurColors.textColor,
        unfocusedTextColor = blurColors.textColor,
        focusedBorderColor = blurColors.primaryTint,
        unfocusedBorderColor = if (blurColors.hasBlur) Color.White.copy(alpha = 0.35f) else MaterialTheme.colorScheme.outline,
        focusedLabelColor = blurColors.primaryTint,
        unfocusedLabelColor = blurColors.textSecondaryColor
    )

    val sheetState = rememberBottomSheetState(
        initialValue = SheetValue.Hidden,
        enabledValues = setOf(SheetValue.Hidden, SheetValue.Expanded)
    )

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        shape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp),
        containerColor = blurColors.containerColor,
        dragHandle = null,
        contentWindowInsets = { WindowInsets(0, 0, 0, 0) }
    ) {
        AppBlurBackdrop(
            hasBlurBackground = blurColors.hasBlur,
            isDarkTheme = blurColors.isDark,
            currentSong = currentSong,
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp),
            isSheet = true
        ) {
            val screenHeight = LocalConfiguration.current.screenHeightDp.dp
            val isSmallHeight = screenHeight < 680.dp
            val coverSize = if (isSmallHeight) 110.dp else 160.dp

            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .imePadding()
                    .navigationBarsPadding()
                    .padding(horizontal = 24.dp)
                    .padding(bottom = 24.dp)
                    .verticalScroll(rememberScrollState()),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Box(
                    modifier = Modifier.fillMaxWidth(),
                    contentAlignment = Alignment.Center
                ) {
                    BottomSheetDefaults.DragHandle(
                        color = if (blurColors.hasBlur) (if (blurColors.isDark) Color.White.copy(alpha = 0.5f) else Color.Black.copy(alpha = 0.3f)) else MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(bottom = 16.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        stringResource(R.string.edit_information),
                        style = MaterialTheme.typography.headlineSmall,
                        fontWeight = FontWeight.Bold,
                        color = blurColors.textColor
                    )
                    
                    IconButton(
                        onClick = { onRestore() },
                        modifier = Modifier.bounceClick()
                    ) {
                        Icon(
                            Icons.Default.Refresh, 
                            contentDescription = stringResource(R.string.cd_restore),
                            tint = blurColors.primaryTint
                        )
                    }
                }

                // Cover with Circular Edit Button
                Box(
                    modifier = Modifier
                        .size(coverSize)
                        .clip(RoundedCornerShape(24.dp))
                        .background(blurColors.itemContainerColor),
                    contentAlignment = Alignment.Center
                ) {
                    AsyncImage(
                        model = selectedCoverUri ?: song.coverUrl ?: song.albumArtUri,
                        contentDescription = null,
                        modifier = Modifier.fillMaxSize(),
                        contentScale = ContentScale.Crop
                    )
                    
                    Surface(
                        onClick = { 
                            photoPickerLauncher.launch(
                                PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)
                            )
                        },
                        modifier = Modifier
                            .align(Alignment.Center)
                            .size(48.dp)
                            .bounceClick(),
                        shape = CircleShape,
                        color = (if (blurColors.hasBlur) blurColors.primaryTint else MaterialTheme.colorScheme.primaryContainer).copy(alpha = 0.85f),
                        tonalElevation = 4.dp
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Icon(
                                Icons.Default.Edit,
                                contentDescription = stringResource(R.string.cd_change_cover),
                                tint = if (blurColors.hasBlur && blurColors.isDark) Color.Black else MaterialTheme.colorScheme.onPrimaryContainer,
                                modifier = Modifier.size(24.dp)
                            )
                        }
                    }
                }

                Spacer(modifier = Modifier.height(if (isSmallHeight) 14.dp else 24.dp))

                OutlinedTextField(
                    value = title,
                    onValueChange = { title = it },
                    label = { Text(stringResource(R.string.edit_title)) },
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(16.dp),
                    singleLine = true,
                    colors = textFieldColors
                )

                Spacer(modifier = Modifier.height(16.dp))

                OutlinedTextField(
                    value = artist,
                    onValueChange = { artist = it },
                    label = { Text(stringResource(R.string.edit_artist)) },
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(16.dp),
                    singleLine = true,
                    colors = textFieldColors
                )

                Spacer(modifier = Modifier.height(16.dp))

                OutlinedTextField(
                    value = album,
                    onValueChange = { album = it },
                    label = { Text(stringResource(R.string.edit_album)) },
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(16.dp),
                    singleLine = true,
                    colors = textFieldColors
                )

                Spacer(modifier = Modifier.height(16.dp))

                OutlinedTextField(
                    value = genre,
                    onValueChange = { genre = it },
                    label = { Text(stringResource(R.string.edit_genre)) },
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(16.dp),
                    singleLine = true,
                    colors = textFieldColors
                )

                Spacer(modifier = Modifier.height(if (isSmallHeight) 20.dp else 32.dp))

                val saveButtonBg = if (blurColors.hasBlur) {
                    blurColors.primaryTint
                } else {
                    MaterialTheme.colorScheme.primary
                }
                val saveButtonText = if (blurColors.hasBlur) {
                    if (blurColors.isDark) Color.Black else Color.White
                } else {
                    MaterialTheme.colorScheme.onPrimary
                }

                Button(
                    onClick = { onSave(title, artist, album, genre, selectedCoverUri) },
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(56.dp)
                        .bounceClick(),
                    shape = RoundedCornerShape(16.dp),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = saveButtonBg,
                        contentColor = saveButtonText
                    )
                ) {
                    Icon(
                        Icons.Default.Save,
                        contentDescription = null,
                        tint = saveButtonText
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(
                        stringResource(R.string.save_changes),
                        fontWeight = FontWeight.Bold,
                        color = saveButtonText
                    )
                }
            }
        }
    }
}

@Suppress("DEPRECATION")
@Composable
fun CustomSleepTimerDialog(
    currentMinutes: Int,
    currentSong: Song? = null,
    onDismiss: () -> Unit,
    onSetTimer: (Int) -> Unit
) {
    val blurColors = rememberBlurSheetColors(currentSong)
    var selectedMinutes by remember {
        mutableStateOf(if (currentMinutes > 0) currentMinutes else 30)
    }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        AppBlurBackdrop(
            hasBlurBackground = blurColors.hasBlur,
            isDarkTheme = blurColors.isDark,
            currentSong = currentSong,
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 24.dp)
                .widthIn(max = 380.dp),
            shape = RoundedCornerShape(28.dp),
            isSheet = true
        ) {
            Surface(
                color = Color.Transparent,
                shape = RoundedCornerShape(28.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(24.dp),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    Surface(
                        shape = CircleShape,
                        color = if (blurColors.hasBlur) blurColors.primaryTint.copy(alpha = 0.2f) else MaterialTheme.colorScheme.primaryContainer,
                        modifier = Modifier.size(52.dp)
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Icon(
                                imageVector = Icons.Default.Bedtime,
                                contentDescription = null,
                                tint = blurColors.primaryTint,
                                modifier = Modifier.size(26.dp)
                            )
                        }
                    }

                    Spacer(modifier = Modifier.height(16.dp))

                    Text(
                        text = stringResource(R.string.option_timer),
                        style = MaterialTheme.typography.headlineSmall,
                        fontWeight = FontWeight.Bold,
                        color = blurColors.textColor,
                        textAlign = TextAlign.Center
                    )

                    Spacer(modifier = Modifier.height(12.dp))

                    // Expressive duration badge
                    val offLabel = stringResource(R.string.option_repeat_off)
                    val minUnit = stringResource(R.string.timer_minutes_unit)
                    Surface(
                        shape = RoundedCornerShape(20.dp),
                        color = if (selectedMinutes > 0) (if (blurColors.hasBlur) blurColors.primaryTint.copy(alpha = 0.25f) else MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.5f))
                        else blurColors.itemContainerColor,
                        modifier = Modifier.padding(bottom = 16.dp)
                    ) {
                        Text(
                            text = when {
                                selectedMinutes == 0 -> offLabel
                                selectedMinutes >= 60 -> {
                                    val h = selectedMinutes / 60
                                    val m = selectedMinutes % 60
                                    if (m == 0) "${h}h" else "${h}h ${m}${minUnit}"
                                }
                                else -> "$selectedMinutes $minUnit"
                            },
                            style = MaterialTheme.typography.headlineMedium,
                            fontWeight = FontWeight.Bold,
                            color = if (selectedMinutes > 0) blurColors.primaryTint
                            else blurColors.textSecondaryColor,
                            modifier = Modifier.padding(horizontal = 20.dp, vertical = 10.dp)
                        )
                    }

                    // Quick preset chips row
                    val presets = listOf(0, 15, 30, 45, 60, 90, 120)
                    LazyRow(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        contentPadding = PaddingValues(horizontal = 2.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        items(presets) { preset ->
                            val isSelected = selectedMinutes == preset
                            FilterChip(
                                selected = isSelected,
                                onClick = { selectedMinutes = preset },
                                label = {
                                    Text(
                                        text = if (preset == 0) offLabel else "${preset}m",
                                        style = MaterialTheme.typography.labelMedium,
                                        fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Normal
                                    )
                                },
                                shape = RoundedCornerShape(12.dp),
                                border = null,
                                colors = FilterChipDefaults.filterChipColors(
                                    selectedContainerColor = if (blurColors.hasBlur) blurColors.primaryTint.copy(alpha = 0.35f) else MaterialTheme.colorScheme.primary,
                                    selectedLabelColor = if (blurColors.hasBlur) blurColors.textColor else MaterialTheme.colorScheme.onPrimary,
                                    containerColor = blurColors.itemContainerColor,
                                    labelColor = blurColors.textSecondaryColor
                                ),
                                modifier = Modifier.bounceClick()
                            )
                        }
                    }

                    Spacer(modifier = Modifier.height(20.dp))

                    // Stepper + Slider
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        FilledTonalIconButton(
                            onClick = { selectedMinutes = (selectedMinutes - 5).coerceAtLeast(0) },
                            enabled = selectedMinutes > 0,
                            modifier = Modifier.size(44.dp).bounceClick(),
                            shape = CircleShape
                        ) {
                            Icon(Icons.Default.Remove, contentDescription = stringResource(R.string.cd_timer_decrease))
                        }

                        Slider(
                            value = selectedMinutes.toFloat(),
                            onValueChange = { selectedMinutes = ((it / 5).roundToInt() * 5) },
                            valueRange = 0f..180f,
                            steps = 35,
                            modifier = Modifier
                                .weight(1f)
                                .padding(horizontal = 12.dp),
                            colors = SliderDefaults.colors(
                                thumbColor = blurColors.primaryTint,
                                activeTrackColor = blurColors.primaryTint,
                                inactiveTrackColor = if (blurColors.hasBlur) Color.White.copy(alpha = 0.2f) else MaterialTheme.colorScheme.surfaceContainerHighest
                            )
                        )

                        FilledTonalIconButton(
                            onClick = { selectedMinutes = (selectedMinutes + 5).coerceAtMost(180) },
                            enabled = selectedMinutes < 180,
                            modifier = Modifier.size(44.dp).bounceClick(),
                            shape = CircleShape
                        ) {
                            Icon(Icons.Default.Add, contentDescription = stringResource(R.string.cd_timer_increase))
                        }
                    }

                    Spacer(modifier = Modifier.height(24.dp))

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.End,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        TextButton(
                            onClick = onDismiss,
                            shape = RoundedCornerShape(16.dp),
                            modifier = Modifier.bounceClick()
                        ) {
                            Text(stringResource(R.string.cancel), color = blurColors.textSecondaryColor)
                        }

                        Spacer(modifier = Modifier.width(8.dp))

                        val saveButtonBg = if (blurColors.hasBlur) {
                            blurColors.primaryTint
                        } else {
                            MaterialTheme.colorScheme.primary
                        }
                        val saveButtonText = if (blurColors.hasBlur) {
                            if (blurColors.isDark) Color.Black else Color.White
                        } else {
                            MaterialTheme.colorScheme.onPrimary
                        }

                        Button(
                            onClick = {
                                onSetTimer(selectedMinutes)
                                onDismiss()
                            },
                            shape = RoundedCornerShape(16.dp),
                            colors = ButtonDefaults.buttonColors(
                                containerColor = saveButtonBg,
                                contentColor = saveButtonText
                            ),
                            modifier = Modifier.bounceClick()
                        ) {
                            Text(
                                text = if (selectedMinutes == 0) stringResource(R.string.timer_turn_off) else stringResource(R.string.timer_set),
                                fontWeight = FontWeight.SemiBold,
                                color = saveButtonText
                            )
                        }
                    }
                }
            }
        }
    }
}

@Suppress("DEPRECATION")
@Composable
fun FilterDurationDialog(
    currentSong: Song? = null,
    settingsManager: SettingsManager,
    onDismiss: () -> Unit,
    onRefreshSongs: (() -> Unit)? = null
) {
    val blurColors = rememberBlurSheetColors(currentSong)
    var isEnabled by remember { mutableStateOf(settingsManager.isFilterDurationEnabled) }
    var selectedSeconds by remember {
        mutableIntStateOf(if (settingsManager.filterMinDurationSeconds > 0) settingsManager.filterMinDurationSeconds else 30)
    }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        AppBlurBackdrop(
            hasBlurBackground = blurColors.hasBlur,
            isDarkTheme = blurColors.isDark,
            currentSong = currentSong,
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 24.dp)
                .widthIn(max = 380.dp),
            shape = RoundedCornerShape(28.dp),
            isSheet = true
        ) {
            Surface(
                color = Color.Transparent,
                shape = RoundedCornerShape(28.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(24.dp),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    Surface(
                        shape = CircleShape,
                        color = if (blurColors.hasBlur) blurColors.primaryTint.copy(alpha = 0.2f) else MaterialTheme.colorScheme.primaryContainer,
                        modifier = Modifier.size(52.dp)
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Icon(
                                imageVector = Icons.Default.FilterAlt,
                                contentDescription = null,
                                tint = blurColors.primaryTint,
                                modifier = Modifier.size(26.dp)
                            )
                        }
                    }

                    Spacer(modifier = Modifier.height(14.dp))

                    Text(
                        text = stringResource(R.string.filter_duration_title),
                        style = MaterialTheme.typography.titleLarge,
                        fontWeight = FontWeight.Bold,
                        color = blurColors.textColor,
                        textAlign = TextAlign.Center
                    )

                    Spacer(modifier = Modifier.height(8.dp))

                    Text(
                        text = stringResource(R.string.filter_duration_description),
                        style = MaterialTheme.typography.bodyMedium,
                        color = blurColors.textSecondaryColor,
                        textAlign = TextAlign.Center
                    )

                    Spacer(modifier = Modifier.height(16.dp))

                    // Expressive duration badge
                    val offLabel = stringResource(R.string.filter_duration_off)
                    Surface(
                        shape = RoundedCornerShape(20.dp),
                        color = if (isEnabled && selectedSeconds > 0) {
                            if (blurColors.hasBlur) blurColors.primaryTint.copy(alpha = 0.25f) else MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.5f)
                        } else blurColors.itemContainerColor,
                        modifier = Modifier.padding(bottom = 14.dp)
                    ) {
                        Text(
                            text = if (isEnabled && selectedSeconds > 0) {
                                if (selectedSeconds >= 60) "1m" else "< ${selectedSeconds}s"
                            } else offLabel,
                            style = MaterialTheme.typography.headlineMedium,
                            fontWeight = FontWeight.Bold,
                            color = if (isEnabled && selectedSeconds > 0) blurColors.primaryTint else blurColors.textSecondaryColor,
                            modifier = Modifier.padding(horizontal = 20.dp, vertical = 8.dp)
                        )
                    }

                    // Quick preset chips row
                    val presets = listOf(0, 10, 20, 30, 45, 60)
                    LazyRow(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        contentPadding = PaddingValues(horizontal = 2.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        items(presets) { preset ->
                            val isSelected = (preset == 0 && (!isEnabled || selectedSeconds == 0)) ||
                                    (isEnabled && selectedSeconds == preset && preset > 0)
                            FilterChip(
                                selected = isSelected,
                                onClick = {
                                    if (preset == 0) {
                                        isEnabled = false
                                    } else {
                                        isEnabled = true
                                        selectedSeconds = preset
                                    }
                                },
                                label = {
                                    Text(
                                        text = if (preset == 0) offLabel else if (preset >= 60) "1m" else "${preset}s",
                                        style = MaterialTheme.typography.labelMedium,
                                        fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Normal
                                    )
                                },
                                shape = RoundedCornerShape(12.dp),
                                border = null,
                                colors = FilterChipDefaults.filterChipColors(
                                    selectedContainerColor = if (blurColors.hasBlur) blurColors.primaryTint.copy(alpha = 0.35f) else MaterialTheme.colorScheme.primary,
                                    selectedLabelColor = if (blurColors.hasBlur) blurColors.textColor else MaterialTheme.colorScheme.onPrimary,
                                    containerColor = blurColors.itemContainerColor,
                                    labelColor = blurColors.textSecondaryColor
                                ),
                                modifier = Modifier.bounceClick()
                            )
                        }
                    }

                    Spacer(modifier = Modifier.height(16.dp))

                    val tonalBtnColors = IconButtonDefaults.filledTonalIconButtonColors(
                        containerColor = if (blurColors.hasBlur) blurColors.itemContainerColor else MaterialTheme.colorScheme.secondaryContainer,
                        contentColor = if (blurColors.hasBlur) blurColors.textColor else MaterialTheme.colorScheme.onSecondaryContainer
                    )

                    // Stepper + Slider
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        FilledTonalIconButton(
                            onClick = {
                                val next = (selectedSeconds - 5).coerceAtLeast(0)
                                if (next == 0) {
                                    isEnabled = false
                                }
                                selectedSeconds = next
                            },
                            enabled = isEnabled && selectedSeconds > 0,
                            modifier = Modifier.size(44.dp).bounceClick(),
                            shape = CircleShape,
                            colors = tonalBtnColors
                        ) {
                            Icon(Icons.Default.Remove, contentDescription = null)
                        }

                        Slider(
                            value = if (isEnabled) selectedSeconds.toFloat() else 0f,
                            onValueChange = {
                                val rounded = it.roundToInt().coerceIn(0, 60)
                                selectedSeconds = rounded
                                isEnabled = rounded > 0
                            },
                            valueRange = 0f..60f,
                            modifier = Modifier
                                .weight(1f)
                                .padding(horizontal = 12.dp),
                            colors = SliderDefaults.colors(
                                thumbColor = blurColors.primaryTint,
                                activeTrackColor = blurColors.primaryTint,
                                inactiveTrackColor = if (blurColors.hasBlur) (if (blurColors.isDark) Color.White.copy(alpha = 0.2f) else Color.Black.copy(alpha = 0.12f)) else MaterialTheme.colorScheme.surfaceContainerHighest
                            )
                        )

                        FilledTonalIconButton(
                            onClick = {
                                isEnabled = true
                                selectedSeconds = (selectedSeconds + 5).coerceAtMost(60)
                            },
                            enabled = selectedSeconds < 60,
                            modifier = Modifier.size(44.dp).bounceClick(),
                            shape = CircleShape,
                            colors = tonalBtnColors
                        ) {
                            Icon(Icons.Default.Add, contentDescription = null)
                        }
                    }

                    Spacer(modifier = Modifier.height(22.dp))

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.End,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        TextButton(
                            onClick = onDismiss,
                            shape = RoundedCornerShape(16.dp),
                            modifier = Modifier.bounceClick()
                        ) {
                            Text(stringResource(R.string.cancel), color = blurColors.textSecondaryColor)
                        }

                        Spacer(modifier = Modifier.width(8.dp))

                        val saveButtonBg = if (blurColors.hasBlur) {
                            blurColors.primaryTint
                        } else {
                            MaterialTheme.colorScheme.primary
                        }
                        val saveButtonText = if (blurColors.hasBlur) {
                            if (blurColors.isDark) Color.Black else Color.White
                        } else {
                            MaterialTheme.colorScheme.onPrimary
                        }

                        Button(
                            onClick = {
                                settingsManager.isFilterDurationEnabled = isEnabled && selectedSeconds > 0
                                if (selectedSeconds > 0) {
                                    settingsManager.filterMinDurationSeconds = selectedSeconds
                                }
                                onRefreshSongs?.invoke()
                                onDismiss()
                            },
                            shape = RoundedCornerShape(16.dp),
                            colors = ButtonDefaults.buttonColors(
                                containerColor = saveButtonBg,
                                contentColor = saveButtonText
                            ),
                            modifier = Modifier.bounceClick()
                        ) {
                            Text(
                                stringResource(R.string.save),
                                fontWeight = FontWeight.Bold,
                                color = saveButtonText
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun CustomRepeatDialog(
    playbackManager: PlaybackManager,
    currentSong: Song? = null,
    onDismiss: () -> Unit
) {
    val blurColors = rememberBlurSheetColors(currentSong)
    var selectedMode by remember { mutableStateOf(playbackManager.repeatMode) }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        AppBlurBackdrop(
            hasBlurBackground = blurColors.hasBlur,
            isDarkTheme = blurColors.isDark,
            currentSong = currentSong,
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 24.dp)
                .widthIn(max = 380.dp),
            shape = RoundedCornerShape(28.dp),
            isSheet = true
        ) {
            Surface(
                color = Color.Transparent,
                shape = RoundedCornerShape(28.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(24.dp),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    Surface(
                        shape = CircleShape,
                        color = if (blurColors.hasBlur) blurColors.primaryTint.copy(alpha = 0.2f) else MaterialTheme.colorScheme.primaryContainer,
                        modifier = Modifier.size(52.dp)
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Icon(
                                imageVector = when (selectedMode) {
                                    1 -> Icons.Default.RepeatOne
                                    else -> Icons.Default.Repeat
                                },
                                contentDescription = null,
                                tint = blurColors.primaryTint,
                                modifier = Modifier.size(26.dp)
                            )
                        }
                    }

                    Spacer(modifier = Modifier.height(16.dp))

                    Text(
                        text = stringResource(R.string.option_repeat),
                        style = MaterialTheme.typography.headlineSmall,
                        fontWeight = FontWeight.Bold,
                        color = blurColors.textColor,
                        textAlign = TextAlign.Center
                    )

                    Spacer(modifier = Modifier.height(20.dp))

                    val options = listOf(
                        Triple(0, stringResource(R.string.option_repeat_off), Icons.Default.Repeat),
                        Triple(1, stringResource(R.string.option_repeat_one), Icons.Default.RepeatOne),
                        Triple(2, stringResource(R.string.option_repeat_all), Icons.Default.Repeat)
                    )

                    Column(
                        modifier = Modifier.fillMaxWidth(),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        options.forEach { (mode, label, icon) ->
                            val isSelected = selectedMode == mode
                            Surface(
                                shape = RoundedCornerShape(16.dp),
                                color = if (isSelected) {
                                    if (blurColors.hasBlur) blurColors.primaryTint.copy(alpha = 0.35f)
                                    else MaterialTheme.colorScheme.primaryContainer
                                } else blurColors.itemContainerColor,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .bounceClick()
                                    .clickable {
                                        selectedMode = mode
                                    }
                            ) {
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(horizontal = 16.dp, vertical = 14.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Icon(
                                        imageVector = icon,
                                        contentDescription = null,
                                        tint = if (isSelected) blurColors.primaryTint else blurColors.textSecondaryColor,
                                        modifier = Modifier.size(22.dp)
                                    )
                                    Spacer(modifier = Modifier.width(16.dp))
                                    Text(
                                        text = label,
                                        style = MaterialTheme.typography.bodyLarge,
                                        fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Normal,
                                        color = if (isSelected) blurColors.textColor else blurColors.textSecondaryColor,
                                        modifier = Modifier.weight(1f)
                                    )
                                    RadioButton(
                                        selected = isSelected,
                                        onClick = { selectedMode = mode },
                                        colors = RadioButtonDefaults.colors(
                                            selectedColor = blurColors.primaryTint,
                                            unselectedColor = blurColors.textSecondaryColor
                                        )
                                    )
                                }
                            }
                        }
                    }

                    Spacer(modifier = Modifier.height(24.dp))

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.End,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        TextButton(
                            onClick = onDismiss,
                            shape = RoundedCornerShape(16.dp),
                            modifier = Modifier.bounceClick()
                        ) {
                            Text(stringResource(R.string.cancel), color = blurColors.textSecondaryColor)
                        }

                        Spacer(modifier = Modifier.width(8.dp))

                        val saveButtonBg = if (blurColors.hasBlur) {
                            blurColors.primaryTint
                        } else {
                            MaterialTheme.colorScheme.primary
                        }
                        val saveButtonText = if (blurColors.hasBlur) {
                            if (blurColors.isDark) Color.Black else Color.White
                        } else {
                            MaterialTheme.colorScheme.onPrimary
                        }

                        Button(
                            onClick = {
                                playbackManager.applyRepeatMode(selectedMode)
                                onDismiss()
                            },
                            shape = RoundedCornerShape(16.dp),
                            colors = ButtonDefaults.buttonColors(
                                containerColor = saveButtonBg,
                                contentColor = saveButtonText
                            ),
                            modifier = Modifier.bounceClick()
                        ) {
                            Text(
                                text = stringResource(R.string.ok),
                                fontWeight = FontWeight.SemiBold,
                                color = saveButtonText
                            )
                        }
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AudioDetailsBottomSheet(
    song: Song,
    sampleRate: Int?,
    bitDepth: Int?,
    bitrate: Int?,
    onDismiss: () -> Unit
) {
    val blurColors = rememberBlurSheetColors(song)
    val context = LocalContext.current

    val format = song.format.uppercase().ifEmpty {
        song.path.substringAfterLast('.', "").uppercase().ifEmpty { "AUDIO" }
    }
    val effectiveSampleRate = sampleRate ?: song.sampleRate
    val effectiveBitDepth = bitDepth ?: song.bitDepth
    val effectiveBitrate = bitrate ?: song.bitrate

    val isHiRes = song.isHiRes ||
        ((effectiveSampleRate ?: 0) >= 48000 && (effectiveBitDepth ?: 0) >= 24) ||
        (effectiveSampleRate ?: 0) >= 88200 ||
        format in listOf("DSF", "DFF") ||
        ((effectiveBitrate ?: 0) >= 2304000)

    val isHiFi = !isHiRes && (song.isHiFi ||
        format in listOf("FLAC", "WAV", "ALAC", "APE", "AIFF", "WV", "WAVPACK") ||
        ((effectiveBitrate ?: 0) > 320000))

    val isHq = !isHiRes && !isHiFi && ((effectiveBitrate ?: 0) >= 256000)

    val qualityTitle = when {
        isHiRes -> "Hi-Res Lossless"
        isHiFi -> "Hi-Fi Lossless"
        isHq -> "High Quality"
        else -> "Standard"
    }

    val qualityColor = when {
        isHiRes -> if (blurColors.isDark) Color(0xFFFFB300) else Color(0xFFB26A00)
        isHiFi -> if (blurColors.useCustomControlsColor) blurColors.primaryTint else MaterialTheme.colorScheme.primary
        else -> if (blurColors.hasBlur) Color.White else MaterialTheme.colorScheme.primary
    }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        containerColor = blurColors.containerColor,
        shape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp),
        dragHandle = null,
        scrimColor = if (blurColors.hasBlur && !blurColors.isDark) Color.Black.copy(alpha = 0.14f) else BottomSheetDefaults.ScrimColor,
        contentWindowInsets = { WindowInsets(0, 0, 0, 0) }
    ) {
        AppBlurBackdrop(
            hasBlurBackground = blurColors.hasBlur,
            isDarkTheme = blurColors.isDark,
            currentSong = song,
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp)
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .navigationBarsPadding()
                    .padding(horizontal = 24.dp)
                    .padding(bottom = 28.dp)
            ) {
                Box(
                    modifier = Modifier.fillMaxWidth(),
                    contentAlignment = Alignment.Center
                ) {
                    BottomSheetDefaults.DragHandle(
                        color = if (blurColors.hasBlur) (if (blurColors.isDark) Color.White.copy(alpha = 0.5f) else Color.Black.copy(alpha = 0.3f)) else MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }

                Spacer(modifier = Modifier.height(8.dp))

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Surface(
                        shape = RoundedCornerShape(16.dp),
                        color = qualityColor.copy(alpha = 0.18f),
                        border = BorderStroke(1.dp, qualityColor.copy(alpha = 0.45f)),
                        modifier = Modifier.size(52.dp)
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Icon(
                                imageVector = if (isHiRes || isHiFi) Icons.Default.GraphicEq else Icons.Default.MusicNote,
                                contentDescription = null,
                                tint = qualityColor,
                                modifier = Modifier.size(28.dp)
                            )
                        }
                    }

                    Spacer(modifier = Modifier.width(16.dp))

                    Column {
                        Text(
                            text = qualityTitle,
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold,
                            color = blurColors.textColor
                        )
                        Text(
                            text = "$format • ${if (isHiRes || isHiFi) stringResource(R.string.audio_lossless) else stringResource(R.string.audio_compressed)}",
                            style = MaterialTheme.typography.bodySmall,
                            color = blurColors.textSecondaryColor
                        )
                    }
                }

                Spacer(modifier = Modifier.height(20.dp))

                val dividerColor = blurColors.itemBorderColor ?: MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.2f)

                Surface(
                    shape = RoundedCornerShape(20.dp),
                    color = blurColors.itemContainerColor,
                    border = BorderStroke(1.dp, blurColors.itemBorderColor ?: MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.2f)),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(modifier = Modifier.padding(16.dp)) {
                        effectiveBitrate?.let {
                            AudioDetailItem(
                                label = stringResource(R.string.audio_bitrate),
                                value = "${it / 1000} kbps",
                                blurColors = blurColors
                            )
                            HorizontalDivider(modifier = Modifier.padding(vertical = 10.dp), color = dividerColor)
                        }

                        effectiveSampleRate?.let {
                            val hzStr = if (it % 1000 == 0) "${it / 1000} kHz (${it} Hz)" else "${String.format(java.util.Locale.US, "%.1f", it / 1000f)} kHz (${it} Hz)"
                            AudioDetailItem(
                                label = stringResource(R.string.audio_sample_rate),
                                value = hzStr,
                                blurColors = blurColors
                            )
                            HorizontalDivider(modifier = Modifier.padding(vertical = 10.dp), color = dividerColor)
                        }

                        effectiveBitDepth?.let {
                            AudioDetailItem(
                                label = stringResource(R.string.audio_bit_depth),
                                value = "$it-bit",
                                blurColors = blurColors
                            )
                            HorizontalDivider(modifier = Modifier.padding(vertical = 10.dp), color = dividerColor)
                        }

                        AudioDetailItem(
                            label = stringResource(R.string.audio_file_format),
                            value = format,
                            blurColors = blurColors
                        )

                        if (song.path.isNotBlank()) {
                            HorizontalDivider(modifier = Modifier.padding(vertical = 10.dp), color = dividerColor)
                            AudioDetailItem(
                                label = stringResource(R.string.audio_file_path),
                                value = song.path,
                                blurColors = blurColors,
                                isCopyable = true,
                                onCopy = {
                                    val cm = context.getSystemService(android.content.Context.CLIPBOARD_SERVICE) as? android.content.ClipboardManager
                                    val clip = android.content.ClipData.newPlainText("Path", song.path)
                                    cm?.setPrimaryClip(clip)
                                    Toast.makeText(context, context.getString(R.string.copied), Toast.LENGTH_SHORT).show()
                                }
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun AudioDetailItem(
    label: String,
    value: String,
    blurColors: com.demonlab.lune.ui.components.BlurSheetColors,
    isCopyable: Boolean = false,
    onCopy: (() -> Unit)? = null
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .then(if (isCopyable) Modifier.clickable { onCopy?.invoke() } else Modifier),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.bodyMedium,
            color = blurColors.textSecondaryColor,
            fontWeight = FontWeight.Medium
        )
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                text = value,
                style = MaterialTheme.typography.bodyMedium,
                color = blurColors.textColor,
                fontWeight = FontWeight.Bold,
                maxLines = if (isCopyable) 1 else 2,
                overflow = TextOverflow.Ellipsis,
                modifier = if (isCopyable) Modifier.widthIn(max = 200.dp) else Modifier
            )
            if (isCopyable) {
                Spacer(modifier = Modifier.width(6.dp))
                Icon(
                    imageVector = Icons.Default.ContentCopy,
                    contentDescription = null,
                    tint = blurColors.textSecondaryColor,
                    modifier = Modifier.size(16.dp)
                )
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun GoToArtistOrAlbumBottomSheet(
    song: Song,
    onDismiss: () -> Unit,
    onGoToArtist: (String) -> Unit,
    onGoToAlbum: (String) -> Unit
) {
    val blurColors = rememberBlurSheetColors(song)
    val context = LocalContext.current

    val customArtistCovers = remember(song.artist) {
        CategoryCoverManager.getCustomCovers(context, "ARTISTS", song.artist)
    }
    val artistCover = customArtistCovers.firstOrNull() ?: song.coverUrl ?: song.albumArtUri
    val albumCover = song.coverUrl ?: song.albumArtUri

    val displayArtist = song.artist.trim().let { if (it.isEmpty() || it.equals("<unknown>", ignoreCase = true)) stringResource(R.string.unknown_artist) else it }
    val displayAlbum = song.album.trim().let { if (it.isEmpty() || it.equals("<unknown>", ignoreCase = true)) stringResource(R.string.unknown_album) else it }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        containerColor = blurColors.containerColor,
        shape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp),
        dragHandle = null,
        scrimColor = if (blurColors.hasBlur && !blurColors.isDark) Color.Black.copy(alpha = 0.14f) else BottomSheetDefaults.ScrimColor,
        contentWindowInsets = { WindowInsets(0, 0, 0, 0) }
    ) {
        AppBlurBackdrop(
            hasBlurBackground = blurColors.hasBlur,
            isDarkTheme = blurColors.isDark,
            currentSong = song,
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp)
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .navigationBarsPadding()
                    .padding(horizontal = 20.dp)
                    .padding(bottom = 24.dp)
            ) {
                Box(
                    modifier = Modifier.fillMaxWidth(),
                    contentAlignment = Alignment.Center
                ) {
                    BottomSheetDefaults.DragHandle(
                        color = if (blurColors.hasBlur) (if (blurColors.isDark) Color.White.copy(alpha = 0.5f) else Color.Black.copy(alpha = 0.3f)) else MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }

                Spacer(modifier = Modifier.height(4.dp))

                // Song Header Preview
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 4.dp, vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    SongCoverImage(
                        coverUrl = albumCover,
                        contentDescription = null,
                        modifier = Modifier.size(48.dp),
                        shape = RoundedCornerShape(12.dp)
                    )
                    Spacer(modifier = Modifier.width(14.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = song.title,
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold,
                            color = blurColors.textColor,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Spacer(modifier = Modifier.height(2.dp))
                        Text(
                            text = "$displayArtist • $displayAlbum",
                            style = MaterialTheme.typography.bodySmall,
                            color = blurColors.textSecondaryColor,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }

                Spacer(modifier = Modifier.height(14.dp))

                // Option 1: Go to Artist
                Surface(
                    onClick = {
                        onDismiss()
                        onGoToArtist(song.artist)
                    },
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(vertical = 4.dp)
                        .bounceClick(),
                    shape = RoundedCornerShape(18.dp),
                    color = blurColors.itemContainerColor,
                    border = blurColors.itemBorderColor?.let { BorderStroke(1.dp, it) }
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(14.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Surface(
                            shape = CircleShape,
                            color = if (blurColors.hasBlur) blurColors.primaryTint.copy(alpha = 0.2f) else MaterialTheme.colorScheme.primaryContainer,
                            modifier = Modifier.size(44.dp)
                        ) {
                            if (artistCover != null) {
                                SongCoverImage(
                                    coverUrl = artistCover,
                                    contentDescription = null,
                                    modifier = Modifier.fillMaxSize(),
                                    shape = CircleShape
                                )
                            } else {
                                Box(contentAlignment = Alignment.Center) {
                                    Icon(
                                        imageVector = Icons.Default.Person,
                                        contentDescription = null,
                                        tint = if (blurColors.hasBlur) blurColors.primaryTint else MaterialTheme.colorScheme.onPrimaryContainer,
                                        modifier = Modifier.size(22.dp)
                                    )
                                }
                            }
                        }

                        Spacer(modifier = Modifier.width(14.dp))

                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = stringResource(R.string.go_to_artist),
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = FontWeight.Bold,
                                color = blurColors.textColor
                            )
                            Spacer(modifier = Modifier.height(2.dp))
                            Text(
                                text = displayArtist,
                                style = MaterialTheme.typography.bodySmall,
                                color = blurColors.textSecondaryColor,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }

                        Icon(
                            imageVector = Icons.AutoMirrored.Filled.ArrowForwardIos,
                            contentDescription = null,
                            tint = blurColors.textSecondaryColor,
                            modifier = Modifier.size(16.dp)
                        )
                    }
                }

                // Option 2: Go to Album
                Surface(
                    onClick = {
                        onDismiss()
                        onGoToAlbum(song.album)
                    },
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(vertical = 4.dp)
                        .bounceClick(),
                    shape = RoundedCornerShape(18.dp),
                    color = blurColors.itemContainerColor,
                    border = blurColors.itemBorderColor?.let { BorderStroke(1.dp, it) }
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(14.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Surface(
                            shape = RoundedCornerShape(12.dp),
                            color = if (blurColors.hasBlur) blurColors.primaryTint.copy(alpha = 0.2f) else MaterialTheme.colorScheme.primaryContainer,
                            modifier = Modifier.size(44.dp)
                        ) {
                            if (albumCover != null) {
                                SongCoverImage(
                                    coverUrl = albumCover,
                                    contentDescription = null,
                                    modifier = Modifier.fillMaxSize(),
                                    shape = RoundedCornerShape(12.dp)
                                )
                            } else {
                                Box(contentAlignment = Alignment.Center) {
                                    Icon(
                                        imageVector = Icons.Default.Album,
                                        contentDescription = null,
                                        tint = if (blurColors.hasBlur) blurColors.primaryTint else MaterialTheme.colorScheme.onPrimaryContainer,
                                        modifier = Modifier.size(22.dp)
                                    )
                                }
                            }
                        }

                        Spacer(modifier = Modifier.width(14.dp))

                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = stringResource(R.string.go_to_album),
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = FontWeight.Bold,
                                color = blurColors.textColor
                            )
                            Spacer(modifier = Modifier.height(2.dp))
                            Text(
                                text = displayAlbum,
                                style = MaterialTheme.typography.bodySmall,
                                color = blurColors.textSecondaryColor,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }

                        Icon(
                            imageVector = Icons.AutoMirrored.Filled.ArrowForwardIos,
                            contentDescription = null,
                            tint = blurColors.textSecondaryColor,
                            modifier = Modifier.size(16.dp)
                        )
                    }
                }
            }
        }
    }
}

