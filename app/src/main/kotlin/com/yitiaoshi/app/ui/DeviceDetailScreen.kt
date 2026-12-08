package com.yitiaoshi.app.ui

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.OpenInBrowser
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Speed
import androidx.compose.material.icons.filled.Star
import androidx.compose.material.icons.filled.StarBorder
import androidx.compose.material.icons.filled.Videocam
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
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
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.yitiaoshi.app.data.Credentials
import com.yitiaoshi.core.hik.StorageInfo
import com.yitiaoshi.core.model.Device
import com.yitiaoshi.core.model.Vendor
import com.yitiaoshi.core.onvif.OnvifProfile
import java.util.Locale
import kotlinx.coroutines.launch

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun DeviceDetailScreen(
    viewModel: MainViewModel,
    state: MainUiState,
    deviceId: String?,
    onBack: () -> Unit,
    onPreview: () -> Unit,
) {
    val device = state.devices.firstOrNull { it.id == deviceId }
    val context = LocalContext.current
    val scope = rememberCoroutineScope()

    var showCredentials by remember { mutableStateOf(false) }
    var pendingAction by remember { mutableStateOf<(() -> Unit)?>(null) }
    var showNetwork by remember { mutableStateOf(false) }
    var showActivate by remember { mutableStateOf(false) }
    var showNote by remember { mutableStateOf(false) }
    var busy by remember { mutableStateOf(false) }
    var message by remember { mutableStateOf<String?>(null) }
    var profiles by remember { mutableStateOf<List<OnvifProfile>>(emptyList()) }
    var storage by remember { mutableStateOf<StorageInfo?>(null) }
    var mediaLoaded by remember { mutableStateOf(false) }

    LaunchedEffect(device?.id) {
        val current = device ?: return@LaunchedEffect
        val creds = viewModel.credentialsFor(current)
        if (creds == null) {
            mediaLoaded = true
            return@LaunchedEffect
        }
        if (current.hasOnvif) {
            viewModel.loadProfiles(current, creds.username, creds.password)
                .onSuccess { profiles = it }
        }
        if (current.vendor == Vendor.HIKVISION) {
            viewModel.loadStorage(current, creds.username, creds.password)
                .onSuccess { storage = it }
        }
        mediaLoaded = true
    }

    val requireCredentials: (() -> Unit) -> Unit = { action ->
        if (device != null && viewModel.credentialsFor(device) != null) {
            action()
        } else {
            pendingAction = action
            showCredentials = true
        }
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("设备详情", fontWeight = FontWeight.SemiBold) },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "返回")
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = MaterialTheme.colorScheme.surface,
                ),
            )
        },
    ) { padding ->
        if (device == null) {
            Column(
                Modifier
                    .padding(padding)
                    .fillMaxSize(),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.Center,
            ) {
                Text("设备已不在列表中")
                Spacer(Modifier.height(8.dp))
                Text(
                    "请返回列表重新搜索",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            return@Scaffold
        }

        Column(
            Modifier
                .padding(padding)
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            if (busy) LinearProgressIndicator(Modifier.fillMaxWidth())

            DeviceHeader(device, onToggleFavorite = { viewModel.toggleFavorite(device) })

            InfoCard(device)

            MediaInfoCard(
                profiles = profiles,
                storage = storage,
                loaded = mediaLoaded,
                credentialsSaved = device?.let { viewModel.credentialsFor(it) != null } == true,
                vendor = device.vendor,
            )

            OutlinedButton(
                onClick = { showNote = true },
                modifier = Modifier.fillMaxWidth(),
            ) {
                Icon(Icons.Default.Edit, contentDescription = null)
                Spacer(Modifier.width(8.dp))
                Text(
                    if (device.note.isBlank()) "添加备注" else "备注：${device.note}",
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }

            Button(
                onClick = { requireCredentials { onPreview() } },
                modifier = Modifier.fillMaxWidth(),
            ) {
                Icon(Icons.Default.Videocam, contentDescription = null)
                Spacer(Modifier.width(8.dp))
                Text("实时预览")
            }

            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                OutlinedButton(
                    onClick = { requireCredentials { showNetwork = true } },
                    modifier = Modifier.weight(1f),
                ) {
                    Icon(Icons.Default.Edit, contentDescription = null)
                    Spacer(Modifier.width(6.dp))
                    Text("修改网络")
                }
                OutlinedButton(
                    onClick = { showActivate = true },
                    modifier = Modifier.weight(1f),
                    enabled = device.activated == false && device.vendor == Vendor.HIKVISION,
                ) {
                    Icon(Icons.Default.Lock, contentDescription = null)
                    Spacer(Modifier.width(6.dp))
                    Text("激活设备")
                }
            }

            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                OutlinedButton(
                    onClick = {
                        requireCredentials {
                            scope.launch {
                                val creds = viewModel.credentialsFor(device) ?: return@launch
                                busy = true
                                val result = viewModel.refreshDevice(device, creds.username, creds.password)
                                result.onSuccess { updated ->
                                    if (updated.hasOnvif) {
                                        viewModel.loadProfiles(updated, creds.username, creds.password)
                                            .onSuccess { profiles = it }
                                    }
                                    if (updated.vendor == Vendor.HIKVISION) {
                                        viewModel.loadStorage(updated, creds.username, creds.password)
                                            .onSuccess { storage = it }
                                    }
                                    mediaLoaded = true
                                    message = "设备信息已更新"
                                }.onFailure { message = it.message ?: "读取设备信息失败" }
                                busy = false
                            }
                        }
                    },
                    modifier = Modifier.weight(1f),
                ) {
                    Icon(Icons.Default.Refresh, contentDescription = null)
                    Spacer(Modifier.width(6.dp))
                    Text("刷新信息")
                }
                OutlinedButton(
                    onClick = { openWeb(context, device.webUrl) },
                    modifier = Modifier.weight(1f),
                ) {
                    Icon(Icons.Default.OpenInBrowser, contentDescription = null)
                    Spacer(Modifier.width(6.dp))
                    Text("Web 管理")
                }
            }

            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                OutlinedButton(
                    onClick = {
                        scope.launch {
                            busy = true
                            viewModel.pingDevice(device)
                                .onSuccess { result ->
                                    message = buildString {
                                        append("目标：${result.host}\n")
                                        append("发送 ${result.sent} 次，收到 ${result.received} 次\n")
                                        append("丢包率：${result.lossPercent}%\n")
                                        if (result.received > 0) {
                                            append("延迟：最小 ${result.minMs} ms / 平均 ${result.avgMs} ms / 最大 ${result.maxMs} ms")
                                        } else {
                                            append("设备无响应")
                                        }
                                    }
                                }
                                .onFailure { message = it.message ?: "网络测试失败" }
                            busy = false
                        }
                    },
                    modifier = Modifier.weight(1f),
                ) {
                    Icon(Icons.Default.Speed, contentDescription = null)
                    Spacer(Modifier.width(6.dp))
                    Text("网络测试")
                }
                OutlinedButton(
                    onClick = {
                        requireCredentials {
                            scope.launch {
                                val creds = viewModel.credentialsFor(device) ?: return@launch
                                busy = true
                                viewModel.resolveRtspUri(device, creds.username, creds.password)
                                    .onSuccess { url ->
                                        val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                                        clipboard.setPrimaryClip(ClipData.newPlainText("RTSP", url))
                                        message = "RTSP 地址已复制"
                                    }
                                    .onFailure { message = it.message ?: "获取 RTSP 地址失败" }
                                busy = false
                            }
                        }
                    },
                    modifier = Modifier.weight(1f),
                ) {
                    Icon(Icons.Default.ContentCopy, contentDescription = null)
                    Spacer(Modifier.width(6.dp))
                    Text("复制 RTSP")
                }
            }

            Text(
                when {
                    device.activated == false -> "设备尚未激活。海康设备可直接用 SADP 激活；其他品牌请先通过厂商工具初始化。"
                    device.vendor == Vendor.HIKVISION && device.mac.isNotBlank() -> "网络参数通过海康 SADP 下发，修改后设备会切换到新 IP。"
                    device.hasOnvif -> "网络参数通过 ONVIF SetNetworkInterfaces 下发，要求设备已开启 ONVIF 并授权。"
                    else -> "该设备未提供可用的配置通道，建议先用 Web 页面开启 ONVIF。"
                },
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }

    if (showCredentials && device != null) {
        CredentialsDialog(
            initialUsername = viewModel.defaultUsername(),
            onDismiss = {
                showCredentials = false
                pendingAction = null
            },
            onConfirm = { username, password ->
                viewModel.saveCredentials(device, username, password)
                showCredentials = false
                val action = pendingAction
                pendingAction = null
                action?.invoke()
            },
        )
    }

    if (showNetwork && device != null) {
        NetworkConfigDialog(
            device = device,
            busy = busy,
            onDismiss = { if (!busy) showNetwork = false },
            onSubmit = { config, devicePassword ->
                val creds = viewModel.credentialsFor(device) ?: Credentials("admin", "")
                scope.launch {
                    busy = true
                    val result = viewModel.applyNetwork(
                        device = device,
                        username = creds.username,
                        password = creds.password,
                        config = config,
                        devicePassword = devicePassword,
                    )
                    busy = false
                    result.onSuccess {
                        showNetwork = false
                        message = it
                    }.onFailure {
                        message = it.message ?: "网络参数下发失败"
                    }
                }
            },
        )
    }

    if (showActivate && device != null) {
        ActivateDialog(
            device = device,
            busy = busy,
            onDismiss = { if (!busy) showActivate = false },
            onSubmit = { password ->
                scope.launch {
                    busy = true
                    val result = viewModel.activateDevice(device, password)
                    busy = false
                    result.onSuccess {
                        showActivate = false
                        viewModel.saveCredentials(device, "admin", password)
                        message = it
                    }.onFailure {
                        message = it.message ?: "激活失败"
                    }
                }
            },
        )
    }

    message?.let {
        InfoDialog(message = it, onDismiss = { message = null })
    }

    if (showNote && device != null) {
        NoteDialog(
            initial = device.note,
            onDismiss = { showNote = false },
            onSave = { note ->
                viewModel.setNote(device, note)
                showNote = false
                message = "备注已保存"
            },
        )
    }
}

@Composable
private fun DeviceHeader(device: Device, onToggleFavorite: () -> Unit) {
    Card(
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        elevation = CardDefaults.cardElevation(defaultElevation = 1.dp),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Row(Modifier.padding(16.dp), verticalAlignment = Alignment.CenterVertically) {
            VendorBadge(device.vendor)
            Spacer(Modifier.width(14.dp))
            Column(Modifier.weight(1f)) {
                Text(
                    device.displayName,
                    style = MaterialTheme.typography.titleLarge,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
                Spacer(Modifier.height(4.dp))
                Text(
                    device.ip,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Spacer(Modifier.height(8.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    Tag(device.vendor.label)
                    ActivationTag(device.activated)
                }
            }
            IconButton(onClick = onToggleFavorite) {
                Icon(
                    if (device.favorite) Icons.Default.Star else Icons.Default.StarBorder,
                    contentDescription = if (device.favorite) "取消收藏" else "收藏",
                    tint = if (device.favorite) {
                        androidx.compose.ui.graphics.Color(0xFFF2A600)
                    } else {
                        MaterialTheme.colorScheme.onSurfaceVariant
                    },
                )
            }
        }
    }
}

@Composable
private fun InfoCard(device: Device) {
    Card(
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        elevation = CardDefaults.cardElevation(defaultElevation = 1.dp),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(Modifier.padding(16.dp)) {
            InfoRow("IP 地址", device.ip)
            InfoRow("MAC 地址", device.mac.ifBlank { "未知" })
            InfoRow("型号", device.model.ifBlank { "未知" })
            InfoRow("固件版本", device.firmware.ifBlank { "未知" })
            InfoRow("序列号", device.serial.ifBlank { "未知" })
            InfoRow("端口", "HTTP ${device.httpPort} · SDK ${device.sdkPort} · RTSP ${device.rtspPort}")
            InfoRow(
                "云台",
                when {
                    device.ptzSupported && device.ptzZoom -> "支持（含变倍）"
                    device.ptzSupported -> "支持"
                    else -> "未检测到"
                },
            )
            InfoRow("发现协议", device.sources.sortedBy { it.ordinal }.joinToString(" / ") { it.label })
            if (device.vigiOpenApi) {
                InfoRow("VIGI OpenAPI", "已启用 · 端口 ${device.openApiPort.takeIf { it > 0 } ?: 20443}")
            }
            device.network?.let {
                InfoRow("网络配置", if (it.dhcp) "DHCP" else "${it.ip} / ${it.netmask}")
                if (it.gateway.isNotBlank()) InfoRow("默认网关", it.gateway)
            }
            device.onvifXAddr?.let { InfoRow("ONVIF 地址", it) }
        }
    }
}

@Composable
private fun MediaInfoCard(
    profiles: List<OnvifProfile>,
    storage: StorageInfo?,
    loaded: Boolean,
    credentialsSaved: Boolean,
    vendor: Vendor,
) {
    Card(
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        elevation = CardDefaults.cardElevation(defaultElevation = 1.dp),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(Modifier.padding(16.dp)) {
            Text("媒体与存储", style = MaterialTheme.typography.titleMedium)
            Spacer(Modifier.height(8.dp))

            if (profiles.isEmpty()) {
                Text(
                    when {
                        !loaded -> "正在读取码流信息…"
                        !credentialsSaved -> "保存设备密码后可读取码流信息"
                        else -> "未获取到码流信息（设备可能未开启 ONVIF）"
                    },
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            } else {
                profiles.forEachIndexed { index, profile ->
                    Text(
                        profile.name.ifBlank { if (index == 0) "主码流" else "子码流 ${index + 1}" },
                        style = MaterialTheme.typography.bodyMedium,
                        fontWeight = FontWeight.Medium,
                    )
                    Text(
                        profileSummary(profile),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    if (index < profiles.lastIndex) Spacer(Modifier.height(8.dp))
                }
            }

            Spacer(Modifier.height(10.dp))
            HorizontalDivider(color = MaterialTheme.colorScheme.surfaceVariant)
            Spacer(Modifier.height(10.dp))
            Text(
                "SD 卡 / 存储",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Spacer(Modifier.height(2.dp))
            Text(
                when {
                    storage != null -> storageSummary(storage)
                    !loaded -> "正在读取…"
                    !credentialsSaved -> "保存设备密码后可读取"
                    vendor != Vendor.HIKVISION -> "该品牌暂不支持读取存储信息"
                    else -> "未获取（设备不支持或未插卡）"
                },
                style = MaterialTheme.typography.bodyMedium,
            )
        }
    }
}

private fun profileSummary(profile: OnvifProfile): String {
    val parts = mutableListOf<String>()
    profile.resolutionLabel.takeIf { it.isNotBlank() }?.let { parts.add(it) }
    profile.encoding.takeIf { it.isNotBlank() }?.let { parts.add(it) }
    if (profile.fps > 0) parts.add("${profile.fps} fps")
    if (profile.bitrateKbps > 0) parts.add("${profile.bitrateKbps} kbps")
    return parts.joinToString(" · ").ifBlank { "参数未获取" }
}

private fun storageSummary(storage: StorageInfo): String {
    val status = when (storage.status.lowercase(Locale.US)) {
        "ok", "normal" -> "正常"
        "error", "abnormal" -> "异常"
        else -> storage.status
    }
    val total = String.format(Locale.US, "%.1f GB", storage.totalGb)
    val free = String.format(Locale.US, "%.1f GB", storage.freeGb)
    val disks = if (storage.disks > 1) " · ${storage.disks} 块" else ""
    return "$status · 可用 $free / 共 $total$disks"
}

@Composable
private fun InfoRow(label: String, value: String) {
    Row(
        Modifier
            .fillMaxWidth()
            .padding(vertical = 6.dp),
    ) {
        Text(
            label,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.width(84.dp),
        )
        Text(
            value,
            style = MaterialTheme.typography.bodyMedium,
            modifier = Modifier.weight(1f),
        )
    }
    HorizontalDivider(color = MaterialTheme.colorScheme.surfaceVariant)
}

private fun openWeb(context: Context, url: String) {
    runCatching {
        context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url)))
    }
}
