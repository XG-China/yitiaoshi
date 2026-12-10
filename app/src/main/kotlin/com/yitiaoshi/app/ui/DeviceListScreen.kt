package com.yitiaoshi.app.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Checklist
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Computer
import androidx.compose.material.icons.filled.DevicesOther
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Language
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.PhoneAndroid
import androidx.compose.material.icons.filled.Print
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Router
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Star
import androidx.compose.material.icons.filled.StarBorder
import androidx.compose.material.icons.filled.Storage
import androidx.compose.material.icons.filled.Tv
import androidx.compose.material.icons.filled.Videocam
import androidx.compose.material.icons.filled.Wifi
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExtendedFloatingActionButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalLocale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.yitiaoshi.core.model.Device
import com.yitiaoshi.core.model.Vendor
import com.yitiaoshi.core.util.Ip
import java.text.SimpleDateFormat
import java.util.Date

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun DeviceListScreen(
    state: MainUiState,
    onScan: () -> Unit,
    onSubnetScan: () -> Unit,
    onCancelSubnetScan: () -> Unit,
    onEnterSelection: () -> Unit,
    onExitSelection: () -> Unit,
    onToggleSelection: (String) -> Unit,
    onSelectAll: () -> Unit,
    onBatch: () -> Unit,
    onBatchActivate: () -> Unit,
    onBatchTimeSync: () -> Unit,
    onBatchReboot: () -> Unit,
    onOpenSettings: () -> Unit,
    onManualAdd: () -> Unit,
    onToggleFavorite: (Device) -> Unit,
    onDeviceClick: (Device) -> Unit,
) {
    var query by rememberSaveable { mutableStateOf("") }
    var favoritesOnly by rememberSaveable { mutableStateOf(false) }
    var showMoreActions by remember { mutableStateOf(false) }
    var selectedHost by remember { mutableStateOf<LanHost?>(null) }

    val ipSortKeys = remember(state.devices) {
        state.devices.associate { it.ip to (Ip.toLong(it.ip) ?: Long.MAX_VALUE) }
    }
    val visibleDevices = remember(state.devices, ipSortKeys, query, favoritesOnly) {
        state.devices
            .asSequence()
            .filter { device ->
                val matchFavorite = !favoritesOnly || device.favorite
                val matchQuery = query.isBlank() ||
                    device.ip.contains(query, ignoreCase = true) ||
                    device.mac.contains(query, ignoreCase = true) ||
                    device.model.contains(query, ignoreCase = true) ||
                    device.name.contains(query, ignoreCase = true) ||
                    device.note.contains(query, ignoreCase = true)
                matchFavorite && matchQuery
            }
            .sortedWith(
                compareBy<Device> { ipSortKeys[it.ip] ?: Long.MAX_VALUE }
                    .thenBy { it.ip },
            )
            .toList()
    }

    val visibleHosts = remember(state.hosts, query, favoritesOnly) {
        if (favoritesOnly) {
            emptyList()
        } else {
            state.hosts.filter { host ->
                query.isBlank() ||
                    host.ip.contains(query, ignoreCase = true) ||
                    host.type.contains(query, ignoreCase = true)
            }
        }
    }

    val listState = rememberLazyListState()
    LaunchedEffect(query) {
        if (query.isBlank()) return@LaunchedEffect
        val cameraTarget = visibleDevices.indexOfFirst { device ->
            device.ip.contains(query, ignoreCase = true)
        }
        if (cameraTarget >= 0) {
            listState.scrollToItem(cameraTarget)
            return@LaunchedEffect
        }
        val hostTarget = visibleHosts.indexOfFirst { host ->
            host.ip.contains(query, ignoreCase = true)
        }
        if (hostTarget >= 0) {
            listState.scrollToItem(visibleDevices.size + 1 + hostTarget)
        }
    }

    val hasBatchable = state.devices.any { it.supportsSadpBatch || it.hasOnvif }
    val selectedActivatable = state.devices.any {
        it.ip in state.selected && it.activated == false && it.supportsSadpBatch
    }
    val selectedSadpCount = state.devices.count { it.ip in state.selected && it.supportsSadpBatch }

    Scaffold(
        topBar = {
            if (state.selectionMode) {
                TopAppBar(
                    title = { Text("已选 ${state.selected.size} 台", fontWeight = FontWeight.SemiBold) },
                    navigationIcon = {
                        IconButton(onClick = onExitSelection) {
                            Icon(Icons.Default.Close, contentDescription = "退出多选")
                        }
                    },
                    actions = {
                        TextButton(onClick = onSelectAll) { Text("全选") }
                        IconButton(onClick = onBatchActivate, enabled = selectedActivatable) {
                            Icon(Icons.Default.Lock, contentDescription = "批量激活")
                        }
                        Box {
                            IconButton(
                                onClick = { showMoreActions = true },
                                enabled = state.selected.isNotEmpty(),
                            ) {
                                Icon(Icons.Default.MoreVert, contentDescription = "更多批量操作")
                            }
                            DropdownMenu(
                                expanded = showMoreActions,
                                onDismissRequest = { showMoreActions = false },
                            ) {
                                DropdownMenuItem(
                                    text = { Text("批量校时") },
                                    onClick = {
                                        showMoreActions = false
                                        onBatchTimeSync()
                                    },
                                )
                                DropdownMenuItem(
                                    text = { Text("批量重启") },
                                    onClick = {
                                        showMoreActions = false
                                        onBatchReboot()
                                    },
                                )
                            }
                        }
                    },
                    colors = TopAppBarDefaults.topAppBarColors(
                        containerColor = MaterialTheme.colorScheme.surface,
                    ),
                )
            } else {
                TopAppBar(
                    title = {
                        Column {
                            Text("易调试", fontWeight = FontWeight.SemiBold)
                            Text(
                                "局域网设备发现与调试",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    },
                    actions = {
                        IconButton(
                            onClick = onEnterSelection,
                            enabled = !state.scanning && !state.subnetScanning && hasBatchable,
                        ) {
                            Icon(Icons.Default.Checklist, contentDescription = "批量操作")
                        }
                        IconButton(
                            onClick = onSubnetScan,
                            enabled = !state.scanning && !state.subnetScanning,
                        ) {
                            Icon(Icons.Default.Router, contentDescription = "跨网段搜索")
                        }
                        IconButton(
                            onClick = onScan,
                            enabled = !state.scanning && !state.subnetScanning,
                        ) {
                            Icon(Icons.Default.Refresh, contentDescription = "重新搜索")
                        }
                        IconButton(onClick = onManualAdd) {
                            Icon(Icons.Default.Add, contentDescription = "手动添加设备")
                        }
                        IconButton(onClick = onOpenSettings) {
                            Icon(Icons.Default.Settings, contentDescription = "设置")
                        }
                    },
                    colors = TopAppBarDefaults.topAppBarColors(
                        containerColor = MaterialTheme.colorScheme.surface,
                    ),
                )
            }
        },
        floatingActionButton = {
            when {
                state.selectionMode && selectedSadpCount > 0 -> {
                    ExtendedFloatingActionButton(
                        onClick = onBatch,
                        icon = { Icon(Icons.Default.Edit, contentDescription = null) },
                        text = { Text("批量改 IP ($selectedSadpCount)") },
                    )
                }

                !state.selectionMode -> {
                    ExtendedFloatingActionButton(
                        onClick = { if (!state.subnetScanning) onScan() },
                        icon = { Icon(Icons.Default.Search, contentDescription = null) },
                        text = { Text(if (state.devices.isEmpty()) "搜索设备" else "重新搜索") },
                    )
                }
            }
        },
    ) { padding ->
        Column(
            Modifier
                .padding(padding)
                .fillMaxSize(),
        ) {
            if (state.scanning) {
                LinearProgressIndicator(Modifier.fillMaxWidth())
            }

            SummaryBar(state)

            if (state.hostScanning) {
                Row(
                    Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 2.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        "正在识别局域网其他设备…",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Spacer(Modifier.weight(1f))
                    Text(
                        "${state.hostDone} / ${state.hostTotal}",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }

            if (state.subnetScanning) {
                SubnetProgress(state, onCancelSubnetScan)
            }

            if (state.selectionMode) {
                Text(
                    "可勾选支持 SADP / ONVIF 的设备；改 IP 需海康 MAC，校时/重启需 ONVIF 和已保存密码",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 4.dp),
                )
            } else if (state.devices.isNotEmpty()) {
                Row(
                    Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    OutlinedTextField(
                        value = query,
                        onValueChange = { query = it },
                        placeholder = { Text("搜索 IP / 型号 / 备注") },
                        leadingIcon = { Icon(Icons.Default.Search, contentDescription = null) },
                        singleLine = true,
                        textStyle = MaterialTheme.typography.bodySmall,
                        modifier = Modifier.weight(1f),
                    )
                    FilterChip(
                        selected = favoritesOnly,
                        onClick = { favoritesOnly = !favoritesOnly },
                        label = { Text("收藏") },
                        leadingIcon = {
                            Icon(Icons.Default.Star, contentDescription = null, modifier = Modifier.size(16.dp))
                        },
                    )
                }
            }

            state.error?.takeIf { state.devices.isNotEmpty() }?.let { message ->
                Text(
                    message,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.error,
                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 4.dp),
                )
            }

            if (state.devices.isEmpty() && visibleHosts.isNotEmpty()) {
                Text(
                    "未发现摄像头，以下是局域网中的其他设备",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 4.dp),
                )
            }

            val hasAnyVisible = visibleDevices.isNotEmpty() || visibleHosts.isNotEmpty()
            when {
                state.devices.isEmpty() && !hasAnyVisible && !state.hostScanning ->
                    EmptyState(scanning = state.scanning, error = state.error)

                !hasAnyVisible && !state.hostScanning -> Text(
                    "没有匹配的设备",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(32.dp),
                    textAlign = TextAlign.Center,
                )

                else -> LazyColumn(
                    state = listState,
                    contentPadding = PaddingValues(
                        start = 16.dp,
                        end = 16.dp,
                        top = 8.dp,
                        bottom = 96.dp,
                    ),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    items(visibleDevices, key = { "camera-${it.id}" }) { device ->
                        DeviceCard(
                            device = device,
                            selectionMode = state.selectionMode,
                            selected = device.ip in state.selected,
                            selectable = device.supportsSadpBatch || device.hasOnvif,
                            onToggleFavorite = { onToggleFavorite(device) },
                            onClick = {
                                if (state.selectionMode) {
                                    if (device.supportsSadpBatch || device.hasOnvif) {
                                        onToggleSelection(device.ip)
                                    }
                                } else {
                                    onDeviceClick(device)
                                }
                            },
                        )
                    }

                    if (state.hostScanning || visibleHosts.isNotEmpty()) {
                        item(key = "hosts-header") {
                            HostSectionHeader(
                                scanning = state.hostScanning,
                                done = state.hostDone,
                                total = state.hostTotal,
                                count = visibleHosts.size,
                            )
                        }
                        items(visibleHosts, key = { "host-${it.ip}" }) { host ->
                            HostCard(host = host, onClick = { selectedHost = host })
                        }
                    }
                }
            }
        }
    }

    selectedHost?.let { host ->
        HostDetailDialog(host = host, onDismiss = { selectedHost = null })
    }
}

@Composable
private fun HostSectionHeader(
    scanning: Boolean,
    done: Int,
    total: Int,
    count: Int,
) {
    Column(
        Modifier
            .fillMaxWidth()
            .padding(top = 10.dp, bottom = 2.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                "其他设备",
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.SemiBold,
            )
            if (count > 0) {
                Spacer(Modifier.width(6.dp))
                Text(
                    "$count",
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            Spacer(Modifier.weight(1f))
            if (scanning) {
                Text(
                    "识别中 $done / $total",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
        Text(
            "只读 · 手机 / 路由器 / 打印机等；休眠或禁 ping 的设备可能不显示",
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

@Composable
private fun HostCard(host: LanHost, onClick: () -> Unit) {
    Card(
        onClick = onClick,
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Row(
            Modifier.padding(horizontal = 14.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Box(
                Modifier
                    .size(40.dp)
                    .clip(CircleShape)
                    .background(MaterialTheme.colorScheme.surfaceVariant),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    hostIcon(host.type),
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(22.dp),
                )
            }
            Spacer(Modifier.width(14.dp))
            Column(Modifier.weight(1f)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        host.type,
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.Medium,
                    )
                    Spacer(Modifier.width(6.dp))
                    Text(
                        "只读",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                if (host.name.isNotBlank() || host.model.isNotBlank()) {
                    Text(
                        listOf(host.name, host.model)
                            .filter { it.isNotBlank() }
                            .joinToString(" · "),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                Text(
                    buildString {
                        append(host.ip)
                        if (host.latencyMs > 0) append("  ·  ${host.latencyMs} ms")
                    },
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                if (host.openPorts.isNotEmpty()) {
                    Text(
                        "端口 " + host.openPorts.joinToString(" / "),
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
        }
    }
}

@Composable
private fun HostDetailDialog(host: LanHost, onDismiss: () -> Unit) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(host.type) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                HostInfoLine("IP 地址", host.ip)
                HostInfoLine("类型", host.type)
                HostInfoLine("名称", host.name.ifBlank { "未公开" })
                HostInfoLine("型号", host.model.ifBlank { "未公开" })
                if (host.manufacturer.isNotBlank()) {
                    HostInfoLine("厂商", host.manufacturer)
                }
                HostInfoLine("延迟", if (host.latencyMs > 0) "${host.latencyMs} ms" else "未测")
                HostInfoLine("开放端口", host.openPorts.joinToString(" / ").ifBlank { "无" })
                if (host.isGateway) HostInfoLine("角色", "当前网络网关")
                if (host.isLocal) HostInfoLine("角色", "本机")
                HostInfoLine("MAC 地址", host.mac.ifBlank { "未知（Android 限制读取 ARP）" })
                if (host.model.isBlank()) {
                    Text(
                        "手机、电脑等设备通常不通过局域网公开型号；路由器、电视、NAS、打印机更可能提供。",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                Text(
                    "普通设备只支持查看，不支持修改网络参数。",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) { Text("关闭") }
        },
    )
}

@Composable
private fun HostInfoLine(label: String, value: String) {
    Row {
        Text(
            label,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.width(76.dp),
        )
        Text(
            value,
            style = MaterialTheme.typography.bodyMedium,
            modifier = Modifier.weight(1f),
        )
    }
}

private fun hostIcon(type: String): ImageVector = when {
    type.contains("路由") -> Icons.Default.Router
    type.contains("本机") -> Icons.Default.PhoneAndroid
    type.contains("iPhone") || type.contains("Android") -> Icons.Default.PhoneAndroid
    type.contains("打印") -> Icons.Default.Print
    type.contains("NAS") -> Icons.Default.Storage
    type.contains("电视") -> Icons.Default.Tv
    type.contains("Windows") || type.contains("Linux") || type.contains("服务器") -> Icons.Default.Computer
    type.contains("摄像头") -> Icons.Default.Videocam
    type.contains("Web") -> Icons.Default.Language
    else -> Icons.Default.DevicesOther
}

@Composable
private fun SummaryBar(state: MainUiState) {
    val locale = LocalLocale.current.platformLocale
    Row(
        Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        val hik = state.devices.count { it.vendor == Vendor.HIKVISION }
        val dahua = state.devices.count { it.vendor == Vendor.DAHUA }
        val tpLink = state.devices.count { it.vendor == Vendor.TPLINK }
        val others = state.devices.size - hik - dahua - tpLink
        Text(
            when {
                state.scanning && state.devices.isEmpty() -> "正在搜索局域网设备…"
                state.hostScanning && state.devices.isEmpty() -> "正在识别局域网设备…"
                state.devices.isEmpty() && state.hosts.isEmpty() -> "尚未搜索"
                state.devices.isEmpty() -> "其他设备 ${state.hosts.size} 台"
                else -> "发现 ${state.devices.size} 台设备"
            },
            style = MaterialTheme.typography.bodyMedium,
            fontWeight = FontWeight.Medium,
        )
        if (state.devices.isNotEmpty()) {
            Spacer(Modifier.weight(1f))
            Text(
                buildString {
                    if (hik > 0) append("海康 $hik")
                    if (dahua > 0) append(if (isNotEmpty()) " · " else "").append("大华 $dahua")
                    if (tpLink > 0) append(if (isNotEmpty()) " · " else "").append("TP-LINK $tpLink")
                    if (others > 0) append(if (isNotEmpty()) " · " else "").append("其他 $others")
                },
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        state.lastScanAt?.let {
            Spacer(Modifier.width(10.dp))
            Text(
                SimpleDateFormat("HH:mm:ss", locale).format(Date(it)),
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

@Composable
private fun SubnetProgress(state: MainUiState, onCancel: () -> Unit) {
    Column(
        Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 4.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                "跨网段扫描 ${state.subnetLabel}",
                style = MaterialTheme.typography.bodySmall,
                modifier = Modifier.weight(1f),
            )
            TextButton(onClick = onCancel) { Text("停止") }
        }
        LinearProgressIndicator(
            progress = { state.subnetProgress },
            modifier = Modifier.fillMaxWidth(),
        )
        Text(
            "已扫描 ${(state.subnetProgress * 100).toInt()}% · 已发现 ${state.devices.size} 台",
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

@Composable
private fun EmptyState(scanning: Boolean, error: String?) {
    Column(
        Modifier
            .fillMaxSize()
            .padding(horizontal = 32.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        Box(
            Modifier
                .size(76.dp)
                .clip(CircleShape)
                .background(MaterialTheme.colorScheme.primaryContainer),
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                Icons.Default.Wifi,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onPrimaryContainer,
                modifier = Modifier.size(36.dp),
            )
        }
        Spacer(Modifier.height(18.dp))
        Text(
            if (scanning) "正在搜索…" else "点击右下角开始搜索",
            style = MaterialTheme.typography.titleMedium,
        )
        Spacer(Modifier.height(8.dp))
        Text(
            error ?: "同时使用 ONVIF / 海康 SADP / 大华 DHIP 三种协议扫描，\n能发现未激活或未开启 ONVIF 的设备。",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center,
        )
    }
}

@Composable
private fun DeviceCard(
    device: Device,
    selectionMode: Boolean,
    selected: Boolean,
    selectable: Boolean,
    onToggleFavorite: () -> Unit,
    onClick: () -> Unit,
) {
    Card(
        modifier = Modifier
            .fillMaxWidth()
            .alpha(if (selectionMode && !selectable) 0.45f else 1f)
            .clickable(onClick = onClick),
        colors = CardDefaults.cardColors(
            containerColor = if (selected) {
                MaterialTheme.colorScheme.primaryContainer
            } else {
                MaterialTheme.colorScheme.surface
            },
        ),
        elevation = CardDefaults.cardElevation(defaultElevation = 1.dp),
    ) {
        Row(
            Modifier.padding(14.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            if (selectionMode) {
                Checkbox(
                    checked = selected,
                    onCheckedChange = { onClick() },
                    enabled = selectable,
                )
                Spacer(Modifier.width(6.dp))
            } else {
                VendorBadge(device.vendor)
                Spacer(Modifier.width(12.dp))
            }

            Column(Modifier.weight(1f)) {
                Text(
                    device.displayName,
                    style = MaterialTheme.typography.titleMedium,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Spacer(Modifier.height(3.dp))
                Text(
                    buildString {
                        append(device.ip)
                        if (device.mac.isNotBlank()) append("  ").append(device.mac)
                    },
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                if (device.note.isNotBlank()) {
                    Spacer(Modifier.height(2.dp))
                    Text(
                        device.note,
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.primary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                Spacer(Modifier.height(8.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    Tag(device.vendor.label)
                    if (device.ptzSupported) Tag("云台")
                    Tag("${device.sources.size} 种协议")
                    ActivationTag(device.activated)
                }
            }

            if (!selectionMode) {
                IconButton(onClick = onToggleFavorite) {
                    Icon(
                        if (device.favorite) Icons.Default.Star else Icons.Default.StarBorder,
                        contentDescription = if (device.favorite) "取消收藏" else "收藏",
                        tint = if (device.favorite) Color(0xFFF2A600) else MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        }
    }
}

@Composable
fun VendorBadge(vendor: Vendor) {
    val (label, color) = when (vendor) {
        Vendor.HIKVISION -> "海" to Color(0xFF1E6FD9)
        Vendor.DAHUA -> "大" to Color(0xFFE05B14)
        Vendor.TPLINK -> "TP" to Color(0xFF0F9D9D)
        Vendor.ONVIF -> "O" to Color(0xFF59677A)
        Vendor.OTHER -> "?" to Color(0xFF7A7A7A)
    }
    Box(
        Modifier
            .size(42.dp)
            .clip(CircleShape)
            .background(color),
        contentAlignment = Alignment.Center,
    ) {
        Text(label, color = Color.White, style = MaterialTheme.typography.titleMedium)
    }
}

@Composable
fun Tag(
    text: String,
    background: Color = MaterialTheme.colorScheme.secondaryContainer,
    contentColor: Color = MaterialTheme.colorScheme.onSecondaryContainer,
) {
    Surface(
        color = background,
        contentColor = contentColor,
        shape = RoundedCornerShape(6.dp),
    ) {
        Text(
            text,
            modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
            style = MaterialTheme.typography.labelSmall,
        )
    }
}

@Composable
fun ActivationTag(activated: Boolean?) {
    when (activated) {
        false -> Tag(
            "未激活",
            background = MaterialTheme.colorScheme.errorContainer,
            contentColor = MaterialTheme.colorScheme.onErrorContainer,
        )
        true -> Tag("已激活", background = Color(0xFFDDF2E3), contentColor = Color(0xFF1B6B3A))
        null -> Tag("在线", background = Color(0xFFE8EDF5), contentColor = Color(0xFF43536B))
    }
}
