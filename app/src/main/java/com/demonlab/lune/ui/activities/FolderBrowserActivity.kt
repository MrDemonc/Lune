package com.demonlab.lune.ui.activities

import android.content.Intent
import android.os.Bundle
import android.os.Vibrator
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Folder
import androidx.compose.material.icons.filled.FolderOpen
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LargeTopAppBar
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.demonlab.lune.R
import com.demonlab.lune.tools.MusicProvider
import com.demonlab.lune.tools.PlaybackManager
import com.demonlab.lune.tools.SettingsManager
import com.demonlab.lune.tools.Song
import com.demonlab.lune.ui.components.AppBlurBackdrop
import com.demonlab.lune.ui.components.BouncySwitch
import com.demonlab.lune.ui.theme.LuneTheme
import com.demonlab.lune.ui.utils.bounceClick
import com.demonlab.lune.ui.utils.triggerLightVibration
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

class FolderBrowserActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val settingsManager = SettingsManager.getInstance(this)
        enableEdgeToEdge()
        setContent {
            val systemInDarkTheme = isSystemInDarkTheme()
            val targetDarkTheme = when (settingsManager.themeMode) {
                1 -> false
                2 -> true
                else -> systemInDarkTheme
            }

            LuneTheme(
                darkTheme = targetDarkTheme,
                useCustomColors = settingsManager.useCustomColors,
                customColorPalette = settingsManager.customColorPalette,
                useAmoledPitchBlack = settingsManager.useAmoledPitchBlack
            ) {
                FolderBrowserScreen(onBack = { finish() })
            }
        }
    }
}

private data class DetectedFolder(
    val name: String,
    val songCount: Int,
    val path: String?
)

private fun isFolderExcluded(folderName: String, hiddenFolders: Set<String>): Boolean =
    hiddenFolders.contains(folderName)

private fun toggleFolder(
    folderName: String,
    folderPath: String?,
    isIncluded: Boolean,
    settingsManager: SettingsManager
) {
    settingsManager.setFolderExcluded(
        folderName = folderName,
        excluded = !isIncluded,
        legacyFolderPath = folderPath
    )
}

private fun sectionPosition(index: Int, count: Int): SectionPosition = when {
    count == 1 -> SectionPosition.SINGLE
    index == 0 -> SectionPosition.FIRST
    index == count - 1 -> SectionPosition.LAST
    else -> SectionPosition.MIDDLE
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun FolderBrowserScreen(onBack: () -> Unit) {
    val context = LocalContext.current
    val vibrator = remember(context) { context.getSystemService(Vibrator::class.java) }
    val settingsManager = remember { SettingsManager.getInstance(context) }
    val musicProvider = remember { MusicProvider(context) }
    val playbackManager = remember { PlaybackManager.getInstance(context) }
    val scope = rememberCoroutineScope()

    val isDarkTheme = when (settingsManager.themeMode) {
        1 -> false
        2 -> true
        else -> isSystemInDarkTheme()
    }
    val hasBlurBackground = settingsManager.isBlurEnabled &&
        ((isDarkTheme && settingsManager.isBlurDarkMode) || (!isDarkTheme && settingsManager.isBlurLightMode))
    val backdropSong = playbackManager.currentSong

    var allSongs by remember { mutableStateOf<List<Song>?>(null) }
    var isScanning by remember { mutableStateOf(false) }

    LaunchedEffect(Unit) {
        allSongs = withContext(Dispatchers.IO) { musicProvider.getCachedSongs() }
    }

    val detectedFolders = remember(allSongs) {
        allSongs.orEmpty()
            .groupBy { it.folderName }
            .map { (name, songs) ->
                DetectedFolder(
                    name = name,
                    songCount = songs.size,
                    path = songs.firstOrNull()?.path?.substringBeforeLast("/")
                )
            }
            .sortedWith(compareByDescending<DetectedFolder> { it.songCount }.thenBy { it.name.lowercase() })
    }

    // Reading the prefs-backed state here makes the switches react immediately.
    val hiddenFolders = settingsManager.hiddenFolders

    val safLauncher = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocumentTree()) { uri ->
        if (uri != null) {
            try {
                context.contentResolver.takePersistableUriPermission(
                    uri,
                    Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION
                )
                settingsManager.musicFolderUri = uri.toString()
                settingsManager.isInitialFolderScanPending = true
                vibrator?.triggerLightVibration()
                val folderName = uri.lastPathSegment?.substringAfterLast(":") ?: uri.lastPathSegment.orEmpty()
                Toast.makeText(
                    context,
                    context.getString(R.string.folder_selected_toast, folderName),
                    Toast.LENGTH_SHORT
                ).show()
            } catch (e: Exception) {
                e.printStackTrace()
            }
        }
    }

    val topBarIconTint = if (hasBlurBackground) Color.White else MaterialTheme.colorScheme.primary
    val topBarIconBg = if (hasBlurBackground) {
        Color.White.copy(alpha = 0.15f)
    } else MaterialTheme.colorScheme.primary.copy(alpha = 0.1f)

    AppBlurBackdrop(
        hasBlurBackground = hasBlurBackground,
        isDarkTheme = isDarkTheme,
        currentSong = backdropSong
    ) {
        Scaffold(
            containerColor = if (hasBlurBackground) Color.Transparent else MaterialTheme.colorScheme.surface,
            topBar = {
                LargeTopAppBar(
                    title = {
                        Text(
                            text = stringResource(R.string.manage_audio_folders),
                            style = MaterialTheme.typography.headlineLarge,
                            fontWeight = FontWeight.Bold,
                            color = if (hasBlurBackground) Color.White else MaterialTheme.colorScheme.primary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    },
                    navigationIcon = {
                        IconButton(onClick = onBack, modifier = Modifier.bounceClick()) {
                            Surface(shape = CircleShape, color = topBarIconBg, modifier = Modifier.size(40.dp)) {
                                Box(contentAlignment = Alignment.Center) {
                                    Icon(
                                        Icons.AutoMirrored.Filled.ArrowBack,
                                        contentDescription = stringResource(R.string.cd_back),
                                        tint = topBarIconTint,
                                        modifier = Modifier.size(24.dp)
                                    )
                                }
                            }
                        }
                    },
                    actions = {
                        if (isScanning) {
                            Box(modifier = Modifier.size(48.dp), contentAlignment = Alignment.Center) {
                                CircularProgressIndicator(
                                    modifier = Modifier.size(20.dp),
                                    strokeWidth = 2.dp,
                                    color = topBarIconTint
                                )
                            }
                        } else {
                            IconButton(
                                onClick = {
                                    scope.launch {
                                        isScanning = true
                                        try {
                                            val refreshed = withContext(Dispatchers.IO) { musicProvider.refreshLibrary() }
                                            // Keep the previous list if the scan could not read anything
                                            // (e.g. permission revoked) instead of showing an empty screen.
                                            if (refreshed.isNotEmpty()) {
                                                settingsManager.applyPendingFolderScanExclusions(refreshed)
                                                allSongs = refreshed
                                            }
                                        } catch (e: Exception) {
                                            e.printStackTrace()
                                        } finally {
                                            isScanning = false
                                        }
                                    }
                                },
                                modifier = Modifier.bounceClick()
                            ) {
                                Surface(shape = CircleShape, color = topBarIconBg, modifier = Modifier.size(40.dp)) {
                                    Box(contentAlignment = Alignment.Center) {
                                        Icon(
                                            Icons.Default.Refresh,
                                            contentDescription = stringResource(R.string.rescan_library),
                                            tint = topBarIconTint,
                                            modifier = Modifier.size(22.dp)
                                        )
                                    }
                                }
                            }
                        }
                    },
                    colors = TopAppBarDefaults.topAppBarColors(
                        containerColor = if (hasBlurBackground) Color.Transparent else MaterialTheme.colorScheme.surface,
                        scrolledContainerColor = if (hasBlurBackground) Color.Transparent else MaterialTheme.colorScheme.surface,
                        titleContentColor = if (hasBlurBackground) Color.White else MaterialTheme.colorScheme.onSurface
                    )
                )
            }
        ) { innerPadding ->
            Column(
                modifier = Modifier
                    .padding(innerPadding)
                    .fillMaxSize()
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = 16.dp, vertical = 8.dp)
            ) {
                if (allSongs == null) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(vertical = 32.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        CircularProgressIndicator(
                            color = if (hasBlurBackground) Color.White else MaterialTheme.colorScheme.primary
                        )
                    }
                    Spacer(modifier = Modifier.height(16.dp))
                } else if (detectedFolders.isNotEmpty()) {
                    SettingsSection(title = stringResource(R.string.detected_folders)) {
                        detectedFolders.forEachIndexed { index, folder ->
                            val excluded = isFolderExcluded(folder.name, hiddenFolders)
                            val songCount = stringResource(R.string.songs_count_format, folder.songCount)
                            SettingsPreferenceItem(
                                headlineText = folder.name,
                                supportingText = if (folder.path.isNullOrBlank()) songCount else "${folder.path} • $songCount",
                                icon = Icons.Default.Folder,
                                position = sectionPosition(index, detectedFolders.size),
                                trailingContent = {
                                    BouncySwitch(
                                        checked = !excluded,
                                        onCheckedChange = { isIncluded ->
                                            vibrator?.triggerLightVibration()
                                            toggleFolder(folder.name, folder.path, isIncluded, settingsManager)
                                        }
                                    )
                                }
                            )
                        }
                    }
                    Spacer(modifier = Modifier.height(16.dp))
                } else {
                    Text(
                        text = stringResource(R.string.no_music_available),
                        style = MaterialTheme.typography.bodyMedium,
                        color = if (hasBlurBackground) Color.White.copy(alpha = 0.75f) else MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(horizontal = 16.dp, vertical = 24.dp)
                    )
                    Spacer(modifier = Modifier.height(8.dp))
                }

                // The scanned music folder is still chosen through the system picker.
                SettingsPreferenceItem(
                    headlineText = stringResource(R.string.system_folder_picker),
                    supportingText = stringResource(R.string.onboarding_perm_manage_files_desc),
                    icon = Icons.Default.FolderOpen,
                    position = SectionPosition.SINGLE,
                    onClick = { safLauncher.launch(null) }
                )
            }
        }
    }
}
