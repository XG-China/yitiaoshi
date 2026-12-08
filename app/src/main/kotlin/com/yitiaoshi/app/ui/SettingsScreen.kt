package com.yitiaoshi.app.ui

import android.content.Context
import android.net.ConnectivityManager
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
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
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.FileDownload
import androidx.compose.material.icons.filled.Radar
import androidx.compose.material.icons.filled.Save
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.yitiaoshi.app.BuildConfig
import com.yitiaoshi.core.net.NetInterfaces
import kotlinx.coroutines.launch
import java.net.Inet4Address
import java.net.Inet6Address
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SettingsScreen(
    viewModel: MainViewModel,
    state: MainUiState,
    onOpenIpScan: () -> Unit,
    onBack: () -> Unit,
) {
    val scope = rememberCoroutineScope()
    val context = LocalContext.current
    val localNetwork = remember { NetInterfaces.localNetworkInfo() }
    val gateways = remember(localNetwork) {
        localNetwork?.let { info ->
            runCatching {
                val cm = context.getSystemService(Context.CONNECTIVITY_SERVICE) as ConnectivityManager
                var ipv4: String? = null
                var ipv6: String? = null
                for (network in cm.allNetworks) {
                    val link = cm.getLinkProperties(network) ?: continue
                    if (link.interfaceName != info.interfaceName) continue
                    for (route in link.routes) {
                        if (!route.isDefaultRoute) continue
                        val gateway = route.gateway ?: continue
                        if (gateway is Inet4Address && ipv4 == null) ipv4 = gateway.hostAddress
                        if (gateway is Inet6Address && ipv6 == null) ipv6 = gateway.hostAddress
                    }
                }
                Gateways(ipv4, ipv6)
            }.getOrNull()
        }
    }

    var username by remember { mutableStateOf(viewModel.defaultUsername()) }
    var message by remember { mutableStateOf<String?>(null) }
    var confirmClear by remember { mutableStateOf(false) }

    val exportLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.CreateDocument("text/csv"),
    ) { uri ->
        if (uri != null) {
            scope.launch {
                viewModel.exportCsv(uri)
                    .onSuccess { message = "已导出 $it 台设备" }
                    .onFailure { message = it.message ?: "导出失败" }
            }
        }
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("设置", fontWeight = FontWeight.SemiBold) },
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
        Column(
            Modifier
                .padding(padding)
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Card(
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                modifier = Modifier.fillMaxWidth(),
            ) {
                Column(Modifier.padding(16.dp)) {
                    Text("默认账号", style = MaterialTheme.typography.titleMedium)
                    Spacer(Modifier.height(4.dp))
                    Text(
                        "新设备认证时自动填入的用户名，密码仍然逐台输入。",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Spacer(Modifier.height(10.dp))
                    OutlinedTextField(
                        value = username,
                        onValueChange = { username = it },
                        label = { Text("用户名") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth(),
                    )
                    Spacer(Modifier.height(8.dp))
                    Button(
                        onClick = {
                            viewModel.setDefaultUsername(username)
                            message = "默认账号已保存"
                        },
                    ) {
                        Icon(Icons.Default.Save, contentDescription = null)
                        Spacer(Modifier.width(6.dp))
                        Text("保存")
                    }
                }
            }

            Card(
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                modifier = Modifier.fillMaxWidth(),
            ) {
                Column(Modifier.padding(16.dp)) {
                    Text("工程数据", style = MaterialTheme.typography.titleMedium)
                    Spacer(Modifier.height(4.dp))
                    Text(
                        "当前列表共 ${state.devices.size} 台设备，可导出 CSV 交给项目部。",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Spacer(Modifier.height(10.dp))
                    OutlinedButton(
                        onClick = {
                            val name = "易调试设备清单_${
                                SimpleDateFormat("yyyyMMdd_HHmmss", Locale.US).format(Date())
                            }.csv"
                            exportLauncher.launch(name)
                        },
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Icon(Icons.Default.FileDownload, contentDescription = null)
                        Spacer(Modifier.width(6.dp))
                        Text("导出设备清单（CSV）")
                    }
                    Spacer(Modifier.height(8.dp))
                    OutlinedButton(
                        onClick = { confirmClear = true },
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Icon(Icons.Default.Delete, contentDescription = null)
                        Spacer(Modifier.width(6.dp))
                        Text("清除凭据、备注与收藏")
                    }
                }
            }

            Card(
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                modifier = Modifier.fillMaxWidth(),
            ) {
                Column(Modifier.padding(16.dp)) {
                    Text("网络工具", style = MaterialTheme.typography.titleMedium)
                    Spacer(Modifier.height(4.dp))
                    Text(
                        "扫描网段内存活 IP，查看开放端口，并直接加入设备列表。",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Spacer(Modifier.height(10.dp))
                    OutlinedButton(
                        onClick = onOpenIpScan,
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Icon(Icons.Default.Radar, contentDescription = null)
                        Spacer(Modifier.width(6.dp))
                        Text("IP 扫描")
                    }
                }
            }

            Card(
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                modifier = Modifier.fillMaxWidth(),
            ) {
                Column(Modifier.padding(16.dp)) {
                    Text("关于", style = MaterialTheme.typography.titleMedium)
                    Spacer(Modifier.height(10.dp))
                    AboutRow("版本", BuildConfig.VERSION_NAME)
                    HorizontalDivider(color = MaterialTheme.colorScheme.surfaceVariant)
                    AboutRow("设备型号", deviceModel())
                    HorizontalDivider(color = MaterialTheme.colorScheme.surfaceVariant)
                    AboutRow("系统版本", "Android ${Build.VERSION.RELEASE} (API ${Build.VERSION.SDK_INT})")
                    HorizontalDivider(color = MaterialTheme.colorScheme.surfaceVariant)
                    if (localNetwork == null) {
                        AboutRow("本机 IP", "未连接局域网")
                    } else {
                        val ipv4 = localNetwork.ipv4
                        AboutSection("IPv4")
                        if (ipv4 != null) {
                            AboutRow("地址", ipv4.address)
                            HorizontalDivider(color = MaterialTheme.colorScheme.surfaceVariant)
                            AboutRow("子网掩码", "${ipv4.netmask} (/${ipv4.prefixLength})")
                            HorizontalDivider(color = MaterialTheme.colorScheme.surfaceVariant)
                            AboutRow("网关", gateways?.ipv4 ?: "未获取")
                        } else {
                            AboutRow("地址", "未获取")
                        }
                        HorizontalDivider(color = MaterialTheme.colorScheme.surfaceVariant)
                        AboutSection("IPv6")
                        if (localNetwork.ipv6.isEmpty()) {
                            AboutRow("地址", "未获取")
                        } else {
                            AboutRow(
                                "地址",
                                localNetwork.ipv6.joinToString("\n") {
                                    "${it.address}/${it.prefixLength}" +
                                        if (it.linkLocal) "（本地）" else ""
                                },
                            )
                            HorizontalDivider(color = MaterialTheme.colorScheme.surfaceVariant)
                            AboutRow("网关", gateways?.ipv6 ?: "未获取")
                        }
                        HorizontalDivider(color = MaterialTheme.colorScheme.surfaceVariant)
                        AboutRow("网络接口", localNetwork.interfaceName)
                    }
                    HorizontalDivider(color = MaterialTheme.colorScheme.surfaceVariant)
                    AboutRow("支持协议", "ONVIF / 海康 SADP / 大华 DHIP / TP-LINK")
                    HorizontalDivider(color = MaterialTheme.colorScheme.surfaceVariant)
                    AboutRow("数据存储", "全部保存在本机，密码使用 Android Keystore 加密")
                    HorizontalDivider(color = MaterialTheme.colorScheme.surfaceVariant)
                    AboutRow("网络", "只访问局域网设备，不上传任何数据")
                    Spacer(Modifier.height(10.dp))
                    Text(
                        "易调试 v${BuildConfig.VERSION_NAME} · 仅用于调试你拥有或获得授权的设备。",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        }
    }

    if (confirmClear) {
        AlertDialog(
            onDismissRequest = { confirmClear = false },
            title = { Text("确认清除？") },
            text = { Text("将删除所有设备密码、备注和收藏，此操作不可恢复。设备本身不受影响。") },
            confirmButton = {
                TextButton(
                    onClick = {
                        viewModel.clearUserData()
                        username = viewModel.defaultUsername()
                        confirmClear = false
                        message = "已清除本地数据"
                    },
                ) { Text("清除") }
            },
            dismissButton = {
                TextButton(onClick = { confirmClear = false }) { Text("取消") }
            },
        )
    }

    message?.let {
        InfoDialog(message = it, onDismiss = { message = null })
    }
}

@Composable
private fun AboutSection(title: String) {
    Text(
        title,
        style = MaterialTheme.typography.titleSmall,
        fontWeight = FontWeight.SemiBold,
        modifier = Modifier.padding(top = 8.dp, bottom = 2.dp),
    )
}

private data class Gateways(val ipv4: String?, val ipv6: String?)

@Composable
private fun AboutRow(label: String, value: String) {
    Row(Modifier.padding(vertical = 8.dp)) {
        Text(
            label,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.width(76.dp),
        )
        Text(value, style = MaterialTheme.typography.bodyMedium)
    }
}

private fun deviceModel(): String {
    val maker = Build.MANUFACTURER.replaceFirstChar { it.uppercase() }
    val model = Build.MODEL
    return if (model.startsWith(maker, ignoreCase = true)) model else "$maker $model"
}
