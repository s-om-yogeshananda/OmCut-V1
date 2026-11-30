@file:OptIn(ExperimentalMaterial3Api::class)

package com.omcut.app.ui

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Animation
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.ContentCut
import androidx.compose.material.icons.filled.FileUpload
import androidx.compose.material.icons.filled.Layers
import androidx.compose.material.icons.filled.MusicNote
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material.icons.filled.VideoLibrary
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Slider
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.media3.ui.AspectRatioFrameLayout
import androidx.media3.ui.PlayerView
import com.omcut.app.editor.ExportUi
import com.omcut.app.editor.OmCutViewModel
import com.omcut.app.editor.Tool
import com.omcut.app.utils.PermissionHelper
import com.omcut.app.utils.formatTime
import com.omcut.app.utils.openUri
import com.omcut.app.utils.shareUri

private fun iconFor(tool: Tool): ImageVector = when (tool) {
    Tool.TRIM -> Icons.Filled.ContentCut
    Tool.EFFECTS -> Icons.Filled.AutoAwesome
    Tool.FILTER -> Icons.Filled.Tune
    Tool.ANIMATION -> Icons.Filled.Animation
    Tool.AUDIO -> Icons.Filled.MusicNote
    Tool.OVERLAY -> Icons.Filled.Layers
    Tool.EXPORT -> Icons.Filled.FileUpload
}

@Composable
fun OmCutApp(vm: OmCutViewModel) {
    val context = LocalContext.current
    val source by vm.source.collectAsState()
    val project by vm.project.collectAsState()
    val tool by vm.tool.collectAsState()
    val exportUi by vm.exportUi.collectAsState()
    val snackbar = remember { SnackbarHostState() }

    // Keep the screen awake while exporting.
    val view = LocalView.current
    val exporting = exportUi is ExportUi.Running
    DisposableEffect(exporting) {
        view.keepScreenOn = exporting
        onDispose { view.keepScreenOn = false }
    }

    LaunchedEffect(Unit) { vm.messages.collect { snackbar.showSnackbar(it) } }

    // ---- permissions (Android 13/14 granular media permissions, legacy storage on older versions)
    val permissionLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { result ->
        if (result.values.any { !it }) {
            vm.toast("Some permissions were denied. The picker still works; saving may need storage access on older Android.")
        }
    }
    var asked by rememberSaveable { mutableStateOf(false) }
    LaunchedEffect(Unit) {
        if (!asked) {
            asked = true
            val missing = PermissionHelper.missing(context)
            if (missing.isNotEmpty()) permissionLauncher.launch(missing)
        }
    }
    LaunchedEffect(Unit) {
        vm.permissionRequests.collect { permissionLauncher.launch(PermissionHelper.writePermission()) }
    }

    // ---- pickers
    val videoPicker = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri ->
        if (uri != null) vm.onVideoPicked(uri)
    }
    val audioVideoPicker = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri ->
        if (uri != null) vm.extractAudioFrom(uri)
    }
    val overlayPicker = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri ->
        if (uri != null) vm.onOverlayPicked(uri)
    }
    val musicPicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) vm.onMusicPicked(uri)
    }
    val pickVideo = { videoPicker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.VideoOnly)) }
    val onOpen: (ExportUi.Done) -> Unit = { openUri(context, it.uri, it.mime) }
    val onShare: (ExportUi.Done) -> Unit = { shareUri(context, it.uri, it.mime) }

    Scaffold(
        containerColor = AppBg,
        snackbarHost = { SnackbarHost(snackbar) },
        topBar = {
            Row(
                Modifier.fillMaxWidth().background(AppBg).padding(horizontal = 16.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text("OMCut", fontWeight = FontWeight.Bold, fontSize = 20.sp, color = Accent, modifier = Modifier.weight(1f))
                if (source != null) {
                    IconButton(onClick = pickVideo) {
                        Icon(Icons.Filled.VideoLibrary, contentDescription = "Pick another video", tint = Color.White)
                    }
                }
            }
        }
    ) { padding ->
        Column(Modifier.padding(padding).fillMaxSize()) {
            val src = source
            if (src == null) {
                Box(Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.Center) {
                    Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(12.dp)) {
                        Text("Start a new project", color = Color.White, fontSize = 18.sp, fontWeight = FontWeight.SemiBold)
                        Text("Pick a video from your gallery", color = MaterialTheme.colorScheme.onSurfaceVariant)
                        Button(onClick = pickVideo) { Text("Pick video") }
                    }
                }
            } else {
                PreviewSection(vm, Modifier.fillMaxWidth().fillMaxHeight(0.36f))
                PlaybackBar(vm)
                Box(Modifier.weight(1f).fillMaxWidth().background(PanelBg)) {
                    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(12.dp)) {
                        when (tool) {
                            Tool.TRIM -> TrimPanel(vm, project, src)
                            Tool.EFFECTS -> EffectsPanel(vm, project)
                            Tool.FILTER -> FilterPanel(vm, project)
                            Tool.ANIMATION -> AnimationPanel(vm, project)
                            Tool.AUDIO -> AudioPanel(
                                vm = vm,
                                project = project,
                                exportUi = exportUi,
                                onPickMusic = { musicPicker.launch(arrayOf("audio/*")) },
                                onPickVideoForAudio = {
                                    audioVideoPicker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.VideoOnly))
                                },
                                onOpen = onOpen,
                                onShare = onShare
                            )
                            Tool.OVERLAY -> OverlayPanel(vm, project) {
                                overlayPicker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageAndVideo))
                            }
                            Tool.EXPORT -> ExportPanel(vm, project, src, exportUi, onOpen, onShare)
                        }
                    }
                }
            }
            BottomToolbar(selected = tool, onSelect = { vm.selectTool(it) })
        }
    }
}

@Composable
private fun PreviewSection(vm: OmCutViewModel, modifier: Modifier) {
    Box(modifier.background(Color.Black), contentAlignment = Alignment.Center) {
        AndroidView(
            modifier = Modifier.fillMaxSize(),
            factory = { ctx ->
                PlayerView(ctx).apply {
                    useController = false
                    resizeMode = AspectRatioFrameLayout.RESIZE_MODE_FIT
                    setShutterBackgroundColor(android.graphics.Color.BLACK)
                    player = vm.player
                }
            },
            update = { it.player = vm.player },
            onRelease = { it.player = null }
        )
    }
}

@Composable
private fun PlaybackBar(vm: OmCutViewModel) {
    val position by vm.position.collectAsState()
    val playing by vm.playing.collectAsState()
    val project by vm.project.collectAsState()
    val total = project.sourceDurationMs().coerceAtLeast(1L)
    var dragFraction by remember { mutableStateOf<Float?>(null) }
    Row(
        Modifier.fillMaxWidth().background(AppBg).padding(horizontal = 8.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        IconButton(onClick = { vm.togglePlay() }) {
            Icon(
                if (playing) Icons.Filled.Pause else Icons.Filled.PlayArrow,
                contentDescription = if (playing) "Pause" else "Play",
                tint = Color.White
            )
        }
        Slider(
            value = dragFraction ?: (position.toFloat() / total).coerceIn(0f, 1f),
            onValueChange = {
                dragFraction = it
                vm.seekToFraction(it)
            },
            onValueChangeFinished = { dragFraction = null },
            modifier = Modifier.weight(1f)
        )
        Text(
            "${formatTime(position)} / ${formatTime(total)}",
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            fontSize = 11.sp,
            modifier = Modifier.padding(start = 6.dp, end = 4.dp)
        )
    }
}

@Composable
private fun BottomToolbar(selected: Tool, onSelect: (Tool) -> Unit) {
    Row(
        Modifier.fillMaxWidth().background(AppBg).horizontalScroll(rememberScrollState()).padding(vertical = 6.dp),
        horizontalArrangement = Arrangement.SpaceEvenly
    ) {
        Tool.values().forEach { t ->
            val active = t == selected
            Column(
                Modifier.width(76.dp).clickable { onSelect(t) }.padding(vertical = 4.dp),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Icon(
                    iconFor(t),
                    contentDescription = t.label,
                    tint = if (active) Accent else MaterialTheme.colorScheme.onSurfaceVariant
                )
                Text(
                    t.label,
                    fontSize = 11.sp,
                    color = if (active) Accent else MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
    }
}
