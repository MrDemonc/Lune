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
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Folder
import androidx.compose.material.icons.filled.FolderOpen
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.demonlab.lune.R
import com.demonlab.lune.tools.MusicProvider
import com.demonlab.lune.tools.SettingsManager
import com.demonlab.lune.tools.Song
import com.demonlab.lune.ui.components.BouncySwitch
import com.demonlab.lune.ui.theme.LuneTheme
import com.demonlab.lune.ui.utils.bounceClick
import com.demonlab.lune.ui.utils.triggerLightVibration
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * Screen used to include / exclude whole folders from the library.
 *
 * Exclusions are keyed by the folder display name, exactly like every library
 * filter (`Song.folderName`), so a switch here has the same effect as the
 * filter inside the "Folders" tab.
 *
 * The screen only reads folders already indexed by MediaStore (via the song
 * cache). It never walks the file system with [java.io.File]: with only
 * READ_MEDIA_AUDIO such a listing is incomplete on Android 11+, and the old
 * "select this folder" action wrote a raw path into
 * [SettingsManager.musicFolderUri], which bypasses the SAF based scan.
 * Changing the scanned folder is delegated to the system picker.
 */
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
    val newHidden = settingsManager.hiddenFolders.toMutableSet()
    if (isIncluded) {
        newHidden.remove(folderName)
        // Older builds also stored absolute paths. The library only reads names,
        // so the stale entry is dropped when the folder is included again.
        if (folderPath != null) newHidden.remove(folderPath)
    } else {
        newHidden.add(folderName)
    }
    settingsManager.hiddenFolders = newHidden
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun FolderBrowserScreen(onBack: () -> Unit) {
    val context = LocalContext.current
    val vibrator = remember(context) { context.getSystemService(Vibrator::class.java) }
    val settingsManager = remember { SettingsManager.getInstance(context) }
    val musicProvider = remember { MusicProvider(context) }
    val scope = rememberCoroutineScope()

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

    Scaffold(
        topBar = {
            TopAppBar(
                title = {
                    Text(
                        text = stringResource(R.string.manage_audio_folders),
                        fontWeight = FontWeight.Bold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(
                            Icons.AutoMirrored.Filled.ArrowBack,
                            contentDescription = stringResource(R.string.cd_back)
                        )
                    }
                },
                actions = {
                    if (isScanning) {
                        Box(modifier = Modifier.size(48.dp), contentAlignment = Alignment.Center) {
                            CircularProgressIndicator(modifier = Modifier.size(20.dp), strokeWidth = 2.dp)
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
                                        if (refreshed.isNotEmpty()) allSongs = refreshed
                                    } catch (e: Exception) {
                                        e.printStackTrace()
                                    } finally {
                                        isScanning = false
                                    }
                                }
                            }
                        ) {
                            Icon(
                                Icons.Default.Refresh,
                                contentDescription = stringResource(R.string.rescan_library),
                                tint = MaterialTheme.colorScheme.primary
                            )
                        }
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = MaterialTheme.colorScheme.surface
                )
            )
        }
    ) { padding ->
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding),
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            item {
                Surface(
                    shape = RoundedCornerShape(20.dp),
                    color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.45f),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier.padding(16.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Surface(
                            shape = CircleShape,
                            color = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(40.dp)
                        ) {
                            Box(contentAlignment = Alignment.Center) {
                                Icon(
                                    Icons.Default.Folder,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.onPrimary,
                                    modifier = Modifier.size(20.dp)
                                )
                            }
                        }
                        Spacer(Modifier.width(14.dp))
                        Column {
                            Text(
                                stringResource(R.string.manage_audio_folders),
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.Bold,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                            Spacer(Modifier.height(2.dp))
                            Text(
                                stringResource(R.string.manage_audio_folders_desc),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }
            }

            if (detectedFolders.isNotEmpty()) {
                item {
                    Text(
                        text = stringResource(R.string.detected_folders),
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.padding(top = 8.dp, start = 4.dp, bottom = 4.dp)
                    )
                }

                items(detectedFolders, key = { it.name }) { folder ->
                    FolderRow(
                        folder = folder,
                        isExcluded = isFolderExcluded(folder.name, hiddenFolders),
                        onToggle = { isIncluded ->
                            vibrator?.triggerLightVibration()
                            toggleFolder(folder.name, folder.path, isIncluded, settingsManager)
                        }
                    )
                }
            }

            // The scanned music folder is still chosen through the system picker.
            item {
                Surface(
                    onClick = { safLauncher.launch(null) },
                    shape = RoundedCornerShape(16.dp),
                    color = MaterialTheme.colorScheme.surfaceContainerHigh,
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = 4.dp)
                        .bounceClick()
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(16.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Surface(
                            shape = CircleShape,
                            color = MaterialTheme.colorScheme.tertiaryContainer,
                            modifier = Modifier.size(44.dp)
                        ) {
                            Box(contentAlignment = Alignment.Center) {
                                Icon(
                                    Icons.Default.FolderOpen,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.onTertiaryContainer,
                                    modifier = Modifier.size(24.dp)
                                )
                            }
                        }
                        Spacer(Modifier.width(16.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = stringResource(R.string.system_folder_picker),
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.SemiBold
                            )
                            Text(
                                text = stringResource(R.string.onboarding_perm_manage_files_desc),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun FolderRow(
    folder: DetectedFolder,
    isExcluded: Boolean,
    onToggle: (Boolean) -> Unit
) {
    Surface(
        shape = RoundedCornerShape(16.dp),
        color = MaterialTheme.colorScheme.surfaceContainerHigh,
        modifier = Modifier.fillMaxWidth()
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Surface(
                shape = CircleShape,
                color = if (isExcluded) MaterialTheme.colorScheme.errorContainer else MaterialTheme.colorScheme.secondaryContainer,
                modifier = Modifier.size(44.dp)
            ) {
                Box(contentAlignment = Alignment.Center) {
                    Icon(
                        Icons.Default.Folder,
                        contentDescription = null,
                        tint = if (isExcluded) MaterialTheme.colorScheme.onErrorContainer else MaterialTheme.colorScheme.onSecondaryContainer,
                        modifier = Modifier.size(22.dp)
                    )
                }
            }
            Spacer(Modifier.width(14.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = folder.name,
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                if (!folder.path.isNullOrBlank()) {
                    Text(
                        text = folder.path,
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                Text(
                    text = stringResource(R.string.songs_count_format, folder.songCount),
                    style = MaterialTheme.typography.bodySmall,
                    color = if (isExcluded) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            BouncySwitch(
                checked = !isExcluded,
                onCheckedChange = onToggle
            )
        }
    }
}
