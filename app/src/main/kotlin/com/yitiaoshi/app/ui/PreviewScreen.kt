package com.yitiaoshi.app.ui

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.widget.Toast
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.CameraAlt
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.content.FileProvider
import androidx.media3.common.MediaItem
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.rtsp.RtspMediaSource
import androidx.media3.ui.PlayerView
import com.yitiaoshi.app.data.Credentials
import com.yitiaoshi.core.onvif.OnvifPreset
import com.yitiaoshi.core.onvif.OnvifProfile
import com.yitiaoshi.core.onvif.OnvifPtzInfo
import java.io.File
import kotlinx.coroutines.launch

@androidx.annotation.OptIn(androidx.media3.common.util.UnstableApi::class)
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun PreviewScreen(
    viewModel: MainViewModel,
    state: MainUiState,
    deviceId: String?,
    onBack: () -> Unit,
) {
    val device = state.devices.firstOrNull { it.id == deviceId }
    val context = LocalContext.current
    val scope = rememberCoroutineScope()

    var credentials by remember { mutableStateOf(device?.let { viewModel.credentialsFor(it) }) }
    var url by remember { mutableStateOf<String?>(null) }
    var error by remember { mutableStateOf<String?>(null) }
    var loading by remember { mutableStateOf(false) }
    var profiles by remember { mutableStateOf<List<OnvifProfile>>(emptyList()) }
    var selectedToken by remember { mutableStateOf<String?>(null) }
    var profilesLoaded by remember { mutableStateOf(false) }
    var attempt by remember { mutableIntStateOf(0) }
    var message by remember { mutableStateOf<String?>(null) }
    var snapshotBusy by remember { mutableStateOf(false) }
    var ptzInfo by remember { mutableStateOf<OnvifPtzInfo?>(null) }
    var presets by remember { mutableStateOf<List<OnvifPreset>>(emptyList()) }

    LaunchedEffect(device?.id, credentials, attempt) {
        val currentDevice = device ?: return@LaunchedEffect
        val currentCredentials = credentials ?: return@LaunchedEffect

        if (currentDevice.onvifXAddr != null) {
            val result = viewModel.loadProfiles(currentDevice, currentCredentials.username, currentCredentials.password)
            profiles = result.getOrDefault(emptyList())
            if (selectedToken == null || profiles.none { it.token == selectedToken }) {
                selectedToken = profiles.firstOrNull()?.token
            }
        } else {
            profiles = emptyList()
        }
        profilesLoaded = true

        viewModel.loadPtzInfo(currentDevice, currentCredentials.username, currentCredentials.password)
            .onSuccess { ptzInfo = it }
            .onFailure {
                ptzInfo = OnvifPtzInfo(
                    supported = currentDevice.ptzSupported,
                    zoom = currentDevice.ptzZoom,
                    xaddr = currentDevice.ptzXAddr,
                )
            }
    }

    LaunchedEffect(device?.id, credentials, selectedToken, ptzInfo?.supported, device?.vigiOpenApi) {
        val currentDevice = device ?: return@LaunchedEffect
        val currentCredentials = credentials ?: return@LaunchedEffect
        if (ptzInfo?.supported != true) {
            presets = emptyList()
            return@LaunchedEffect
        }
        if (selectedToken == null && currentDevice.vigiOpenApi != true) {
            presets = emptyList()
            return@LaunchedEffect
        }
        viewModel.loadPresets(
            currentDevice,
            currentCredentials.username,
            currentCredentials.password,
            selectedToken,
        )
            .onSuccess { presets = it }
            .onFailure { presets = emptyList() }
    }

    LaunchedEffect(device?.id, credentials, selectedToken, attempt, profilesLoaded) {
        val currentDevice = device ?: return@LaunchedEffect
        val currentCredentials = credentials ?: return@LaunchedEffect
        if (!profilesLoaded) return@LaunchedEffect

        loading = true
        error = null
        viewModel.resolveRtspUri(
            device = currentDevice,
            username = currentCredentials.username,
            password = currentCredentials.password,
            profileToken = selectedToken,
        )
            .onSuccess {
                url = it
                loading = false
            }
            .onFailure {
                url = null
                error = it.message ?: "获取 RTSP 地址失败"
                loading = false
            }
    }

    val player = remember(url) {
        url?.let { rtspUrl ->
            ExoPlayer.Builder(context).build().apply {
                val source = RtspMediaSource.Factory()
                    .setForceUseRtpTcp(true)
                    .createMediaSource(MediaItem.fromUri(rtspUrl))
                setMediaSource(source)
                prepare()
                playWhenReady = true
            }
        }
    }

    DisposableEffect(player) {
        val listener = object : Player.Listener {
            override fun onPlayerError(playerError: PlaybackException) {
                loading = false
                error = "播放失败：${playerError.errorCodeName}\n${playerError.message.orEmpty()}"
            }

            override fun onPlaybackStateChanged(playbackState: Int) {
                if (playbackState == Player.STATE_READY) {
                    loading = false
                    error = null
                }
            }
        }
        player?.addListener(listener)
        onDispose {
            player?.removeListener(listener)
            player?.release()
        }
    }

    val ptzSupported = ptzInfo?.supported == true || device?.ptzSupported == true
    val ptzZoom = ptzInfo?.zoom == true || device?.ptzZoom == true
    val ptzAvailable = ptzSupported &&
        credentials != null &&
        (selectedToken != null || device?.vigiOpenApi == true)

    fun ptzMove(pan: Float, tilt: Float, zoom: Float) {
        val d = device ?: return
        val c = credentials ?: return
        val token = selectedToken ?: return
        scope.launch { viewModel.ptzMove(d, c.username, c.password, token, pan, tilt, zoom, includeZoom = ptzZoom) }
    }

    fun ptzStop() {
        val d = device ?: return
        val c = credentials ?: return
        val token = selectedToken ?: return
        scope.launch { viewModel.ptzStop(d, c.username, c.password, token) }
    }

    fun gotoPreset(presetToken: String) {
        val d = device ?: return
        val c = credentials ?: return
        val token = selectedToken ?: return
        scope.launch { viewModel.gotoPreset(d, c.username, c.password, token, presetToken) }
    }

    fun snapshot() {
        val d = device ?: return
        val c = credentials ?: return
        scope.launch {
            snapshotBusy = true
            viewModel.captureSnapshot(d, c.username, c.password, selectedToken)
                .onSuccess { file ->
                    val shared = runCatching { shareSnapshot(context, file) }
                    message = if (shared.isSuccess) {
                        "截图已生成，可保存到相册或分享"
                    } else {
                        "截图已保存：${file.absolutePath}"
                    }
                }
                .onFailure { message = it.message ?: "抓图失败" }
            snapshotBusy = false
        }
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = {
                    Column {
                        Text("实时预览", fontWeight = FontWeight.SemiBold)
                        Text(
                            device?.let { it.displayName + " · " + it.ip }.orEmpty(),
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                        )
                    }
                },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "返回")
                    }
                },
                actions = {
                    IconButton(
                        onClick = {
                            val rtsp = url ?: return@IconButton
                            val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                            clipboard.setPrimaryClip(ClipData.newPlainText("RTSP", rtsp))
                            Toast.makeText(context, "RTSP 地址已复制", Toast.LENGTH_SHORT).show()
                        },
                        enabled = url != null,
                    ) {
                        Icon(Icons.Default.ContentCopy, contentDescription = "复制 RTSP 地址")
                    }
                    if (snapshotBusy) {
                        CircularProgressIndicator(
                            modifier = Modifier
                                .padding(horizontal = 12.dp)
                                .size(20.dp),
                            strokeWidth = 2.dp,
                        )
                    } else {
                        IconButton(
                            onClick = { snapshot() },
                            enabled = credentials != null && device?.onvifXAddr != null,
                        ) {
                            Icon(Icons.Default.CameraAlt, contentDescription = "抓图")
                        }
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = MaterialTheme.colorScheme.surface,
                ),
            )
        },
    ) { padding ->
        Box(
            Modifier
                .padding(padding)
                .fillMaxSize()
                .background(Color.Black),
        ) {
            if (player != null) {
                AndroidView(
                    factory = { ctx ->
                        PlayerView(ctx).apply {
                            useController = true
                            this.player = player
                        }
                    },
                    update = { view -> view.player = player },
                    modifier = Modifier.fillMaxSize(),
                )
            } else if (error == null) {
                Icon(
                    Icons.Default.PlayArrow,
                    contentDescription = null,
                    tint = Color.White.copy(alpha = 0.35f),
                    modifier = Modifier
                        .align(Alignment.Center)
                        .size(64.dp),
                )
            }

            if (profiles.size > 1) {
                Row(
                    modifier = Modifier
                        .align(Alignment.TopCenter)
                        .horizontalScroll(rememberScrollState())
                        .padding(8.dp),
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    profiles.forEach { profile ->
                        FilterChip(
                            selected = profile.token == selectedToken,
                            onClick = { selectedToken = profile.token },
                            label = {
                                Text(
                                    profile.name.ifBlank {
                                        profile.resolutionLabel.ifBlank { profile.encoding.ifBlank { profile.token } }
                                    },
                                )
                            },
                        )
                    }
                }
            }

            if (loading) {
                CircularProgressIndicator(
                    color = Color.White,
                    modifier = Modifier.align(Alignment.Center),
                )
            }

            error?.let { text ->
                Surface(
                    color = Color.Black.copy(alpha = 0.82f),
                    modifier = Modifier
                        .align(Alignment.Center)
                        .padding(24.dp),
                ) {
                    Column(
                        Modifier.padding(20.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        Text(
                            text,
                            color = Color.White,
                            style = MaterialTheme.typography.bodyMedium,
                            textAlign = TextAlign.Center,
                        )
                        Text(
                            "若一直黑屏，请在摄像机 Web 端把主码流编码改为 H.264，\n或改用子码流后重试。",
                            color = Color.White.copy(alpha = 0.7f),
                            style = MaterialTheme.typography.bodySmall,
                            textAlign = TextAlign.Center,
                        )
                        Button(onClick = { attempt += 1 }) {
                            Text("重试")
                        }
                    }
                }
            }

            if (ptzAvailable) {
                PtzPad(
                    modifier = Modifier
                        .align(Alignment.BottomEnd)
                        .padding(end = 12.dp, bottom = 52.dp),
                    showZoom = ptzZoom,
                    onMove = ::ptzMove,
                    onStop = ::ptzStop,
                )
            }

            if (presets.isNotEmpty() && ptzAvailable) {
                Row(
                    modifier = Modifier
                        .align(Alignment.BottomStart)
                        .horizontalScroll(rememberScrollState())
                        .padding(start = 8.dp, bottom = 48.dp),
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    presets.forEach { preset ->
                        AssistChip(
                            onClick = { gotoPreset(preset.token) },
                            label = {
                                Text(preset.name.ifBlank { "预置 ${preset.token}" })
                            },
                        )
                    }
                }
            }

            if (player != null) {
                Surface(
                    color = Color.Black.copy(alpha = 0.45f),
                    modifier = Modifier
                        .align(Alignment.BottomCenter)
                        .fillMaxWidth(),
                ) {
                    Text(
                        maskCredentials(url.orEmpty()),
                        color = Color.White.copy(alpha = 0.85f),
                        style = MaterialTheme.typography.labelSmall,
                        maxLines = 1,
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                    )
                }
            }

            if (url == null && !loading && error == null) {
                Text(
                    "正在准备预览…",
                    color = Color.White,
                    modifier = Modifier.align(Alignment.Center),
                )
            }
        }
    }

    if (credentials == null && device != null) {
        CredentialsDialog(
            title = "预览需要设备凭据",
            initialUsername = viewModel.defaultUsername(),
            onDismiss = onBack,
            onConfirm = { username, password ->
                viewModel.saveCredentials(device, username, password)
                credentials = Credentials(username, password)
            },
        )
    }

    message?.let {
        InfoDialog(message = it, onDismiss = { message = null })
    }
}

@Composable
private fun PtzPad(
    modifier: Modifier = Modifier,
    showZoom: Boolean,
    onMove: (Float, Float, Float) -> Unit,
    onStop: () -> Unit,
) {
    Column(
        modifier = modifier,
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        PtzButton("▲", onPress = { onMove(0f, 0.5f, 0f) }, onRelease = onStop)
        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            PtzButton("◀", onPress = { onMove(-0.5f, 0f, 0f) }, onRelease = onStop)
            if (showZoom) {
                PtzButton("＋", onPress = { onMove(0f, 0f, 0.5f) }, onRelease = onStop)
            }
            PtzButton("▶", onPress = { onMove(0.5f, 0f, 0f) }, onRelease = onStop)
        }
        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            if (showZoom) {
                PtzButton("－", onPress = { onMove(0f, 0f, -0.5f) }, onRelease = onStop)
            }
            PtzButton("▼", onPress = { onMove(0f, -0.5f, 0f) }, onRelease = onStop)
        }
    }
}

@Composable
private fun PtzButton(
    label: String,
    onPress: () -> Unit,
    onRelease: () -> Unit,
) {
    val interaction = remember { MutableInteractionSource() }
    val pressed by interaction.collectIsPressedAsState()
    var wasPressed by remember { mutableStateOf(false) }

    LaunchedEffect(pressed) {
        if (pressed) {
            wasPressed = true
            onPress()
        } else if (wasPressed) {
            wasPressed = false
            onRelease()
        }
    }

    Box(
        Modifier
            .size(42.dp)
            .clip(CircleShape)
            .background(Color.Black.copy(alpha = 0.55f))
            .clickable(interactionSource = interaction, indication = null, onClick = {}),
        contentAlignment = Alignment.Center,
    ) {
        Text(label, color = Color.White, style = MaterialTheme.typography.titleMedium)
    }
}

private fun shareSnapshot(context: Context, file: File) {
    val uri = FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", file)
    val intent = Intent(Intent.ACTION_SEND).apply {
        type = "image/jpeg"
        putExtra(Intent.EXTRA_STREAM, uri)
        clipData = ClipData.newRawUri("snapshot", uri)
        addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
    }
    context.startActivity(Intent.createChooser(intent, "保存或分享截图"))
}

/** 展示 RTSP 地址时隐藏密码。 */
private fun maskCredentials(url: String): String =
    url.replace(Regex("//[^/@]+@"), "//***:***@")
