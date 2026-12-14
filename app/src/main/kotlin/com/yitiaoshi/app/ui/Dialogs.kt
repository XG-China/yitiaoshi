package com.yitiaoshi.app.ui

import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import com.yitiaoshi.core.model.Device
import com.yitiaoshi.core.model.NetworkConfig
import com.yitiaoshi.core.model.Vendor
import com.yitiaoshi.core.batch.IpPlanner
import com.yitiaoshi.core.scan.HostPingResult
import com.yitiaoshi.core.util.Ip
import com.yitiaoshi.core.util.IpRange
import kotlinx.coroutines.launch

@Composable
fun CredentialsDialog(
    initialUsername: String = "admin",
    title: String = "设备认证",
    onDismiss: () -> Unit,
    onConfirm: (String, String) -> Unit,
) {
    var username by remember { mutableStateOf(initialUsername) }
    var password by remember { mutableStateOf("") }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = {
            Column {
                Text(
                    "填写摄像机的 Web 登录账号，ONVIF 和 RTSP 预览都用这组凭据。",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Spacer(Modifier.height(12.dp))
                OutlinedTextField(
                    value = username,
                    onValueChange = { username = it },
                    label = { Text("用户名") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
                Spacer(Modifier.height(8.dp))
                OutlinedTextField(
                    value = password,
                    onValueChange = { password = it },
                    label = { Text("密码") },
                    singleLine = true,
                    visualTransformation = PasswordVisualTransformation(),
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
                    modifier = Modifier.fillMaxWidth(),
                )
            }
        },
        confirmButton = {
            TextButton(
                enabled = username.isNotBlank(),
                onClick = { onConfirm(username.trim(), password) },
            ) { Text("确定") }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("取消") }
        },
    )
}

@Composable
fun NetworkConfigDialog(
    device: Device,
    busy: Boolean,
    onDismiss: () -> Unit,
    onSubmit: (NetworkConfig, String) -> Unit,
) {
    val initial = device.network
    var dhcp by remember { mutableStateOf(initial?.dhcp ?: false) }
    var ip by remember { mutableStateOf(initial?.ip?.ifBlank { device.ip } ?: device.ip) }
    var netmask by remember { mutableStateOf(initial?.netmask?.ifBlank { "255.255.255.0" } ?: "255.255.255.0") }
    var gateway by remember { mutableStateOf(initial?.gateway.orEmpty()) }
    var devicePassword by remember { mutableStateOf("") }

    val needsPassword = device.vendor == Vendor.HIKVISION
    val ipInvalid = ip.isNotBlank() && !Ip.isValid(ip)
    val maskInvalid = !dhcp && !Ip.isValid(netmask)
    val gatewayInvalid = gateway.isNotBlank() && !Ip.isValid(gateway)
    val canSubmit = !busy && Ip.isValid(ip) && (dhcp || Ip.isValid(netmask)) && !gatewayInvalid

    AlertDialog(
        onDismissRequest = { if (!busy) onDismiss() },
        title = { Text("修改网络参数") },
        text = {
            Column(
                Modifier
                    .heightIn(max = 460.dp)
                    .verticalScroll(rememberScrollState()),
            ) {
                Text(
                    device.displayName + "  ·  " + device.ip,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Spacer(Modifier.height(12.dp))

                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text("自动获取 IP（DHCP）", modifier = Modifier.weight(1f))
                    Switch(checked = dhcp, onCheckedChange = { dhcp = it }, enabled = !busy)
                }
                Spacer(Modifier.height(8.dp))

                OutlinedTextField(
                    value = ip,
                    onValueChange = { ip = it.trim() },
                    label = { Text("IP 地址") },
                    isError = ipInvalid,
                    supportingText = if (ipInvalid) ({ Text("请输入合法 IPv4 地址") }) else null,
                    singleLine = true,
                    enabled = !busy,
                    modifier = Modifier.fillMaxWidth(),
                )
                Spacer(Modifier.height(8.dp))
                OutlinedTextField(
                    value = netmask,
                    onValueChange = { netmask = it.trim() },
                    label = { Text("子网掩码") },
                    isError = maskInvalid,
                    singleLine = true,
                    enabled = !busy && !dhcp,
                    modifier = Modifier.fillMaxWidth(),
                )
                Spacer(Modifier.height(8.dp))
                OutlinedTextField(
                    value = gateway,
                    onValueChange = { gateway = it.trim() },
                    label = { Text("默认网关") },
                    isError = gatewayInvalid,
                    supportingText = if (gatewayInvalid) ({ Text("请输入合法 IPv4 地址") }) else null,
                    singleLine = true,
                    enabled = !busy && !dhcp,
                    modifier = Modifier.fillMaxWidth(),
                )

                if (needsPassword) {
                    Spacer(Modifier.height(8.dp))
                    OutlinedTextField(
                        value = devicePassword,
                        onValueChange = { devicePassword = it },
                        label = { Text("设备密码（SADP 下发时校验）") },
                        visualTransformation = PasswordVisualTransformation(),
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
                        singleLine = true,
                        enabled = !busy,
                        modifier = Modifier.fillMaxWidth(),
                    )
                }

                Spacer(Modifier.height(12.dp))
                Text(
                    "下发后设备会切换 IP，当前连接会中断，请回到列表重新搜索。",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        },
        confirmButton = {
            TextButton(
                enabled = canSubmit,
                onClick = {
                    onSubmit(
                        NetworkConfig(
                            dhcp = dhcp,
                            ip = ip,
                            netmask = netmask.ifBlank { "255.255.255.0" },
                            gateway = gateway,
                        ),
                        devicePassword,
                    )
                },
            ) { Text(if (busy) "下发中…" else "下发") }
        },
        dismissButton = {
            TextButton(enabled = !busy, onClick = onDismiss) { Text("取消") }
        },
    )
}

@Composable
fun ActivateDialog(
    device: Device,
    busy: Boolean,
    onDismiss: () -> Unit,
    onSubmit: (String) -> Unit,
) {
    var password by remember { mutableStateOf("") }
    var confirm by remember { mutableStateOf("") }
    val mismatch = confirm.isNotEmpty() && password != confirm
    val canSubmit = !busy && password.length in 8..16 && password == confirm

    AlertDialog(
        onDismissRequest = { if (!busy) onDismiss() },
        title = { Text("激活设备") },
        text = {
            Column {
                Text(
                    "${device.ip} 尚未激活，激活后需要用新密码登录。",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Spacer(Modifier.height(12.dp))
                OutlinedTextField(
                    value = password,
                    onValueChange = { password = it },
                    label = { Text("新密码（8-16 位，至少两类字符）") },
                    visualTransformation = PasswordVisualTransformation(),
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
                    singleLine = true,
                    enabled = !busy,
                    modifier = Modifier.fillMaxWidth(),
                )
                Spacer(Modifier.height(8.dp))
                OutlinedTextField(
                    value = confirm,
                    onValueChange = { confirm = it },
                    label = { Text("确认密码") },
                    isError = mismatch,
                    supportingText = if (mismatch) ({ Text("两次输入不一致") }) else null,
                    visualTransformation = PasswordVisualTransformation(),
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
                    singleLine = true,
                    enabled = !busy,
                    modifier = Modifier.fillMaxWidth(),
                )
            }
        },
        confirmButton = {
            TextButton(enabled = canSubmit, onClick = { onSubmit(password) }) {
                Text(if (busy) "激活中…" else "激活")
            }
        },
        dismissButton = {
            TextButton(enabled = !busy, onClick = onDismiss) { Text("取消") }
        },
    )
}

@Composable
fun InfoDialog(message: String, onDismiss: () -> Unit) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("提示") },
        text = { Text(message) },
        confirmButton = { TextButton(onClick = onDismiss) { Text("知道了") } },
    )
}

@Composable
fun SubnetScanDialog(
    defaultTarget: String = "192.168.0.0/24",
    onDismiss: () -> Unit,
    onStart: (target: String, username: String, password: String) -> Unit,
) {
    var target by remember { mutableStateOf(defaultTarget) }
    var username by remember { mutableStateOf("") }
    var password by remember { mutableStateOf("") }
    var error by remember { mutableStateOf<String?>(null) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("跨网段搜索") },
        text = {
            Column(
                Modifier
                    .heightIn(max = 480.dp)
                    .verticalScroll(rememberScrollState()),
            ) {
                Text(
                    "组播和广播不跨三层，这里会向目标地址逐个发单播探针。手机需要能路由到该网段。",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Spacer(Modifier.height(12.dp))

                OutlinedTextField(
                    value = target,
                    onValueChange = {
                        target = it
                        error = null
                    },
                    label = { Text("目标网段（可填多个）") },
                    placeholder = { Text("192.168.1.0/24, 192.168.2.0/24") },
                    minLines = 2,
                    maxLines = 4,
                    isError = error != null,
                    modifier = Modifier.fillMaxWidth(),
                )
                if (error != null) {
                    Spacer(Modifier.height(4.dp))
                    Text(
                        error.orEmpty(),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.error,
                    )
                }
                Spacer(Modifier.height(4.dp))
                Text(
                    "支持多个 CIDR / IP 范围，用逗号、空格或换行分隔，合计最多 4096 个地址",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                TextButton(
                    onClick = {
                        target = defaultTarget
                        error = null
                    },
                ) {
                    Text("填入手机当前网段（$defaultTarget）")
                }

                Spacer(Modifier.height(16.dp))
                Text("ONVIF 账号（可选）", style = MaterialTheme.typography.labelMedium)
                Spacer(Modifier.height(6.dp))
                OutlinedTextField(
                    value = username,
                    onValueChange = { username = it },
                    label = { Text("用户名") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
                Spacer(Modifier.height(8.dp))
                OutlinedTextField(
                    value = password,
                    onValueChange = { password = it },
                    label = { Text("密码") },
                    singleLine = true,
                    visualTransformation = PasswordVisualTransformation(),
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
                    modifier = Modifier.fillMaxWidth(),
                )
                Spacer(Modifier.height(6.dp))
                Text(
                    "填写账号可自动补全型号、序列号、固件；不填则只做端口探测和 HTTP 指纹。",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        },
        confirmButton = {
            TextButton(
                onClick = {
                    IpRange.parseMany(target)
                        .onSuccess { onStart(target.trim(), username, password) }
                        .onFailure { error = it.message ?: "网段格式不正确" }
                },
            ) { Text("开始扫描") }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("取消") }
        },
    )
}

/**
 * 批量改 IP：选好地址规划后逐个通过 SADP 下发，带进度和逐条结果。
 */
@Composable
fun BatchIpDialog(
    devices: List<Device>,
    batch: BatchState?,
    errorMessage: String? = null,
    occupiedIps: Set<String> = emptySet(),
    onDismiss: () -> Unit,
    onCancelRun: () -> Unit,
    onApply: (
        assignments: List<IpPlanner.Assignment>,
        netmask: String,
        gateway: String,
        dhcp: Boolean,
        password: String,
        useSavedCredentials: Boolean,
    ) -> Unit,
    onRescan: () -> Unit,
) {
    val firstIp = devices.firstOrNull()?.ip ?: "192.168.1.64"
    var sequential by remember { mutableStateOf(true) }
    var startIp by remember { mutableStateOf(defaultStartIp(firstIp)) }
    var cidr by remember { mutableStateOf(defaultCidr(firstIp)) }
    var netmask by remember { mutableStateOf("255.255.255.0") }
    var gateway by remember { mutableStateOf("") }
    var dhcp by remember { mutableStateOf(false) }
    var password by remember { mutableStateOf("") }
    var useSavedCredentials by remember { mutableStateOf(false) }

    val plan = remember(sequential, startIp, cidr, netmask, gateway, devices, occupiedIps) {
        when {
            devices.isEmpty() -> Result.failure(IllegalArgumentException("请先选择设备"))
            sequential -> IpPlanner.sequential(devices, startIp, netmask, gateway, occupiedIps)
            else -> IpPlanner.preserveHost(devices, cidr, netmask, gateway, occupiedIps)
        }
    }
    val assignments = plan.getOrNull()
    val planError = plan.exceptionOrNull()?.message
    val running = batch?.running == true

    AlertDialog(
        onDismissRequest = { if (!running) onDismiss() },
        title = { Text(if (batch == null) "批量改 IP" else "批量下发结果") },
        text = {
            Column(
                Modifier
                    .heightIn(max = 520.dp)
                    .verticalScroll(rememberScrollState()),
            ) {
                if (batch != null) {
                    BatchProgressView(batch, errorMessage)
                } else {
                    Text(
                        "共 ${devices.size} 台设备，统一使用下面这组参数，逐个下发，可随时停止。",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Spacer(Modifier.height(12.dp))

                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        FilterChip(
                            selected = sequential,
                            onClick = { sequential = true },
                            label = { Text("顺序分配") },
                        )
                        FilterChip(
                            selected = !sequential,
                            onClick = { sequential = false },
                            label = { Text("保持主机位") },
                        )
                    }
                    Spacer(Modifier.height(10.dp))

                    if (sequential) {
                        OutlinedTextField(
                            value = startIp,
                            onValueChange = { startIp = it.trim() },
                            label = { Text("起始 IP") },
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth(),
                        )
                    } else {
                        OutlinedTextField(
                            value = cidr,
                            onValueChange = { cidr = it.trim() },
                            label = { Text("新网段（CIDR，如 192.168.0.0/24）") },
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth(),
                        )
                    }
                    Spacer(Modifier.height(8.dp))

                    OutlinedTextField(
                        value = netmask,
                        onValueChange = { netmask = it.trim() },
                        label = { Text("子网掩码") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth(),
                    )
                    Spacer(Modifier.height(8.dp))

                    OutlinedTextField(
                        value = gateway,
                        onValueChange = { gateway = it.trim() },
                        label = { Text("默认网关（可留空）") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth(),
                    )
                    Spacer(Modifier.height(4.dp))

                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text("自动获取 IP（DHCP）", modifier = Modifier.weight(1f))
                        Switch(checked = dhcp, onCheckedChange = { dhcp = it })
                    }
                    Spacer(Modifier.height(4.dp))

                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text("逐台使用已保存密码", modifier = Modifier.weight(1f))
                        Switch(
                            checked = useSavedCredentials,
                            onCheckedChange = { useSavedCredentials = it },
                        )
                    }
                    Spacer(Modifier.height(4.dp))

                    OutlinedTextField(
                        value = password,
                        onValueChange = { password = it },
                        label = { Text("设备密码（全部设备统一）") },
                        singleLine = true,
                        enabled = !useSavedCredentials,
                        visualTransformation = PasswordVisualTransformation(),
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
                        modifier = Modifier.fillMaxWidth(),
                    )
                    if (useSavedCredentials) {
                        Spacer(Modifier.height(4.dp))
                        Text(
                            "将使用每台设备在 App 里保存过的密码；有设备未保存时会提示。",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }

                    Spacer(Modifier.height(12.dp))
                    Text(
                        "地址预览",
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Spacer(Modifier.height(4.dp))

                    if (planError != null) {
                        Text(
                            planError,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.error,
                        )
                    } else {
                        assignments?.take(6)?.forEach { assignment ->
                            Text(
                                "${assignment.device.ip}  →  ${assignment.newIp}",
                                style = MaterialTheme.typography.bodySmall,
                            )
                        }
                        if ((assignments?.size ?: 0) > 6) {
                            Text(
                                "… 共 ${assignments?.size} 台",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }

                    Spacer(Modifier.height(10.dp))
                    Text(
                        "仅支持已获取 MAC 的海康设备；下发后设备会切换到新 IP，请重新搜索核对。",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )

                    if (errorMessage != null) {
                        Spacer(Modifier.height(8.dp))
                        Text(
                            errorMessage,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.error,
                        )
                    }
                }
            }
        },
        confirmButton = {
            when {
                batch == null -> TextButton(
                    enabled = assignments != null &&
                        devices.isNotEmpty() &&
                        (useSavedCredentials || password.isNotBlank()),
                    onClick = {
                        if (assignments != null) {
                            onApply(assignments, netmask, gateway, dhcp, password, useSavedCredentials)
                        }
                    },
                ) { Text("开始下发") }

                running -> TextButton(onClick = onCancelRun) { Text("停止") }

                else -> TextButton(onClick = onRescan) { Text("重新搜索") }
            }
        },
        dismissButton = if (running) {
            null
        } else {
            {
                TextButton(onClick = onDismiss) {
                    Text(if (batch == null) "取消" else "关闭")
                }
            }
        },
    )
}

@Composable
private fun BatchProgressView(batch: BatchState, errorMessage: String?) {
    if (batch.running) {
        Text(
            "正在下发 ${batch.done} / ${batch.total}",
            style = MaterialTheme.typography.bodyMedium,
        )
        Spacer(Modifier.height(6.dp))
        LinearProgressIndicator(
            progress = { if (batch.total == 0) 0f else batch.done.toFloat() / batch.total },
            modifier = Modifier.fillMaxWidth(),
        )
        if (batch.current.isNotBlank()) {
            Spacer(Modifier.height(4.dp))
            Text(
                "当前：${batch.current}",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    } else {
        val success = batch.results.count { it.success }
        val failed = batch.results.size - success
        Text(
            buildString {
                append("完成：成功 $success 台")
                if (failed > 0) append("，未成功 $failed 台")
            },
            style = MaterialTheme.typography.bodyMedium,
        )
        if (batch.results.isEmpty() && errorMessage != null) {
            Spacer(Modifier.height(6.dp))
            Text(
                errorMessage,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.error,
            )
        }
    }

    Spacer(Modifier.height(10.dp))
    batch.results.takeLast(30).forEach { result ->
        Row(
            Modifier
                .fillMaxWidth()
                .padding(vertical = 3.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                if (result.success) "✓" else "✕",
                color = if (result.success) Color(0xFF1B6B3A) else MaterialTheme.colorScheme.error,
                style = MaterialTheme.typography.bodyMedium,
            )
            Spacer(Modifier.width(8.dp))
            Text(
                if (result.newIp.isBlank()) result.ip else "${result.ip} → ${result.newIp}",
                style = MaterialTheme.typography.bodySmall,
                modifier = Modifier.weight(1f),
            )
            Text(
                result.message,
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
    if (batch.results.size > 30) {
        Text(
            "仅显示最近 30 条",
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

private fun defaultStartIp(ip: String): String {
    val parts = ip.split('.')
    return if (parts.size == 4) "${parts[0]}.${parts[1]}.${parts[2]}.100" else "192.168.1.100"
}

private fun defaultCidr(ip: String): String {
    val parts = ip.split('.')
    return if (parts.size == 4) "${parts[0]}.${parts[1]}.${parts[2]}.0/24" else "192.168.0.0/24"
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun ManualAddDialog(
    initialUsername: String,
    onDismiss: () -> Unit,
    onAdd: (ip: String, username: String, password: String, vendor: Vendor?) -> Unit,
) {
    var ip by remember { mutableStateOf("") }
    var username by remember { mutableStateOf(initialUsername) }
    var password by remember { mutableStateOf("") }
    var vendor by remember { mutableStateOf<Vendor?>(null) }
    var error by remember { mutableStateOf<String?>(null) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("手动添加设备") },
        text = {
            Column(
                Modifier
                    .heightIn(max = 460.dp)
                    .verticalScroll(rememberScrollState()),
            ) {
                Text(
                    "适用于关闭了组播或 ONVIF 的摄像头（如 TP-LINK Tapo）。会探测 80/443/554/2020 等端口并识别厂商。",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Spacer(Modifier.height(12.dp))
                OutlinedTextField(
                    value = ip,
                    onValueChange = {
                        ip = it.trim()
                        error = null
                    },
                    label = { Text("IP 地址") },
                    placeholder = { Text("192.168.1.50") },
                    singleLine = true,
                    isError = error != null,
                    modifier = Modifier.fillMaxWidth(),
                )
                if (error != null) {
                    Spacer(Modifier.height(4.dp))
                    Text(
                        error.orEmpty(),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.error,
                    )
                }
                Spacer(Modifier.height(10.dp))

                Text(
                    "厂商",
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Spacer(Modifier.height(4.dp))
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    FilterChip(
                        selected = vendor == null,
                        onClick = { vendor = null },
                        label = { Text("自动识别") },
                    )
                    FilterChip(
                        selected = vendor == Vendor.HIKVISION,
                        onClick = { vendor = Vendor.HIKVISION },
                        label = { Text("海康") },
                    )
                    FilterChip(
                        selected = vendor == Vendor.DAHUA,
                        onClick = { vendor = Vendor.DAHUA },
                        label = { Text("大华") },
                    )
                    FilterChip(
                        selected = vendor == Vendor.TPLINK,
                        onClick = { vendor = Vendor.TPLINK },
                        label = { Text("TP-LINK") },
                    )
                }
                Spacer(Modifier.height(10.dp))

                OutlinedTextField(
                    value = username,
                    onValueChange = { username = it },
                    label = { Text("用户名（可选）") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
                Spacer(Modifier.height(8.dp))
                OutlinedTextField(
                    value = password,
                    onValueChange = { password = it },
                    label = { Text("密码（可选）") },
                    visualTransformation = PasswordVisualTransformation(),
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
                Spacer(Modifier.height(8.dp))
                Text(
                    "填写账号可以在添加时通过 ONVIF 补全型号、序列号；TP-LINK 的账号是 App 里创建的「摄像头账户」。",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        },
        confirmButton = {
            TextButton(
                onClick = {
                    if (!Ip.isValid(ip)) {
                        error = "请输入合法 IPv4 地址"
                    } else {
                        onAdd(ip, username, password, vendor)
                    }
                },
            ) { Text("添加") }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("取消") }
        },
    )
}

@Composable
fun NoteDialog(
    initial: String,
    onDismiss: () -> Unit,
    onSave: (String) -> Unit,
) {
    var note by remember { mutableStateOf(initial) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("设备备注") },
        text = {
            Column {
                OutlinedTextField(
                    value = note,
                    onValueChange = { if (it.length <= 100) note = it },
                    label = { Text("备注") },
                    placeholder = { Text("例如：东门入口 / 3 号立杆") },
                    supportingText = { Text("${note.length}/100") },
                    minLines = 3,
                    maxLines = 5,
                    modifier = Modifier.fillMaxWidth(),
                )
            }
        },
        confirmButton = {
            TextButton(onClick = { onSave(note) }) { Text("保存") }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("取消") }
        },
    )
}

@Composable
fun BatchActivateDialog(
    devices: List<Device>,
    batch: BatchState?,
    errorMessage: String? = null,
    onDismiss: () -> Unit,
    onCancelRun: () -> Unit,
    onApply: (password: String) -> Unit,
    onRescan: () -> Unit,
) {
    var password by remember { mutableStateOf("") }
    var confirm by remember { mutableStateOf("") }
    val mismatch = confirm.isNotEmpty() && password != confirm
    val running = batch?.running == true
    val types = listOf(
        password.any(Char::isDigit),
        password.any(Char::isLowerCase),
        password.any(Char::isUpperCase),
        password.any { !it.isLetterOrDigit() },
    ).count { it }
    val valid = password.length in 8..16 && types >= 2 && password == confirm

    AlertDialog(
        onDismissRequest = { if (!running) onDismiss() },
        title = { Text(if (batch == null) "批量激活" else "批量激活结果") },
        text = {
            Column(
                Modifier
                    .heightIn(max = 520.dp)
                    .verticalScroll(rememberScrollState()),
            ) {
                if (batch != null) {
                    BatchProgressView(batch, errorMessage)
                } else {
                    Text(
                        "共 ${devices.size} 台未激活设备。全部使用同一个初始密码，激活后请及时修改。",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Spacer(Modifier.height(12.dp))
                    OutlinedTextField(
                        value = password,
                        onValueChange = { password = it },
                        label = { Text("初始密码（8-16 位，至少两类字符）") },
                        isError = password.isNotEmpty() && (password.length !in 8..16 || types < 2),
                        supportingText = if (password.isNotEmpty() && (password.length !in 8..16 || types < 2)) {
                            { Text("需 8-16 位，且包含数字/大小写字母/符号中的至少两类") }
                        } else {
                            null
                        },
                        visualTransformation = PasswordVisualTransformation(),
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth(),
                    )
                    Spacer(Modifier.height(8.dp))
                    OutlinedTextField(
                        value = confirm,
                        onValueChange = { confirm = it },
                        label = { Text("确认密码") },
                        isError = mismatch,
                        supportingText = if (mismatch) {
                            { Text("两次输入不一致") }
                        } else {
                            null
                        },
                        visualTransformation = PasswordVisualTransformation(),
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth(),
                    )
                    Spacer(Modifier.height(10.dp))
                    Text(
                        "激活指令通过海康 SADP 下发，可跨网段单播（取决于固件）。",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )

                    if (errorMessage != null) {
                        Spacer(Modifier.height(8.dp))
                        Text(
                            errorMessage,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.error,
                        )
                    }
                }
            }
        },
        confirmButton = {
            when {
                batch == null -> TextButton(
                    enabled = valid && devices.isNotEmpty(),
                    onClick = { onApply(password) },
                ) { Text("开始激活") }

                running -> TextButton(onClick = onCancelRun) { Text("停止") }

                else -> TextButton(onClick = onRescan) { Text("重新搜索") }
            }
        },
        dismissButton = if (running) {
            null
        } else {
            {
                TextButton(onClick = onDismiss) {
                    Text(if (batch == null) "取消" else "关闭")
                }
            }
        },
    )
}

@Composable
fun BatchSimpleDialog(
    title: String,
    description: String,
    confirmLabel: String,
    devices: List<Device>,
    batch: BatchState?,
    errorMessage: String? = null,
    onDismiss: () -> Unit,
    onCancelRun: () -> Unit,
    onApply: () -> Unit,
) {
    val running = batch?.running == true
    AlertDialog(
        onDismissRequest = { if (!running) onDismiss() },
        title = { Text(if (batch == null) title else "${title}结果") },
        text = {
            Column(
                Modifier
                    .heightIn(max = 520.dp)
                    .verticalScroll(rememberScrollState()),
            ) {
                if (batch != null) {
                    BatchProgressView(batch, errorMessage)
                } else {
                    Text(
                        description,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Spacer(Modifier.height(10.dp))
                    Text("共 ${devices.size} 台设备", style = MaterialTheme.typography.bodyMedium)
                    if (errorMessage != null) {
                        Spacer(Modifier.height(8.dp))
                        Text(
                            errorMessage,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.error,
                        )
                    }
                }
            }
        },
        confirmButton = {
            when {
                batch == null -> TextButton(
                    enabled = devices.isNotEmpty(),
                    onClick = onApply,
                ) { Text(confirmLabel) }

                running -> TextButton(onClick = onCancelRun) { Text("停止") }

                else -> TextButton(onClick = onDismiss) { Text("关闭") }
            }
        },
        dismissButton = if (batch == null) {
            {
                TextButton(onClick = onDismiss) { Text("取消") }
            }
        } else {
            null
        },
    )
}

@Composable
fun PingToolDialog(
    initialTarget: String,
    onDismiss: () -> Unit,
    onPing: suspend (String) -> Result<HostPingResult>,
) {
    var target by remember { mutableStateOf(initialTarget) }
    var running by remember { mutableStateOf(false) }
    var result by remember { mutableStateOf<HostPingResult?>(null) }
    var error by remember { mutableStateOf<String?>(null) }
    val scope = rememberCoroutineScope()

    fun start() {
        if (running) return
        scope.launch {
            running = true
            error = null
            result = null
            onPing(target)
                .onSuccess { result = it }
                .onFailure { error = it.message ?: "Ping 失败" }
            running = false
        }
    }

    AlertDialog(
        onDismissRequest = { if (!running) onDismiss() },
        title = { Text("Ping 测试") },
        text = {
            Column(
                Modifier
                    .heightIn(max = 520.dp)
                    .verticalScroll(rememberScrollState()),
            ) {
                Text(
                    "输入任意 IPv4 / IPv6 / 域名。优先使用 ICMP Ping，系统不允许时自动改用 TCP。",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Spacer(Modifier.height(10.dp))
                OutlinedTextField(
                    value = target,
                    onValueChange = {
                        target = it
                        error = null
                    },
                    label = { Text("IP 或域名") },
                    placeholder = { Text("192.168.1.1 或 www.baidu.com") },
                    singleLine = true,
                    enabled = !running,
                    modifier = Modifier.fillMaxWidth(),
                )
                if (running) {
                    Spacer(Modifier.height(12.dp))
                    LinearProgressIndicator(Modifier.fillMaxWidth())
                }
                error?.let {
                    Spacer(Modifier.height(8.dp))
                    Text(
                        it,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.error,
                    )
                }
                result?.let { r ->
                    Spacer(Modifier.height(12.dp))
                    HorizontalDivider(color = MaterialTheme.colorScheme.surfaceVariant)
                    Spacer(Modifier.height(10.dp))
                    PingRow("目标", r.target)
                    PingRow("发送 / 收到", "${r.sent} / ${r.received}")
                    PingRow("丢包率", "${r.lossPercent}%")
                    if (r.received > 0) {
                        PingRow("延迟", "最小 ${r.minMs} ms · 平均 ${r.avgMs} ms · 最大 ${r.maxMs} ms")
                    } else {
                        PingRow("延迟", "无响应")
                    }
                    if (r.times.isNotEmpty()) {
                        PingRow("每次", r.times.joinToString(" / ") { "$it ms" })
                    }
                    if (r.note.isNotBlank()) {
                        Spacer(Modifier.height(6.dp))
                        Text(
                            r.note,
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
            }
        },
        confirmButton = {
            TextButton(
                enabled = !running && target.isNotBlank(),
                onClick = { start() },
            ) {
                Text(if (result == null) "开始 Ping" else "再测一次")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss, enabled = !running) {
                Text(if (result == null) "取消" else "关闭")
            }
        },
    )
}

@Composable
private fun PingRow(label: String, value: String) {
    Row(Modifier.padding(vertical = 3.dp)) {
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
}
