package com.yitiaoshi.app.ui

import androidx.compose.foundation.background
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
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowLeft
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CenterAlignedTopAppBar
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.yitiaoshi.core.scan.HostPing
import java.net.Inet6Address
import java.net.InetAddress
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.withContext

private val ToolRed = Color(0xFFF84B3D)
private val ToolFill = Color(0xFFF6F7FB)
private val ToolText = Color(0xFF171717)
private val ToolSecondary = Color(0xFF666666)
private val ConsoleBg = Color(0xFF11161C)
private val ConsoleText = Color(0xFFD7E0EA)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun PingToolScreen(
    onBack: () -> Unit,
) {
    var target by rememberSaveable { mutableStateOf("") }
    var running by remember { mutableStateOf(false) }
    var resolved by remember { mutableStateOf("") }
    var family by remember { mutableStateOf("") }
    var error by remember { mutableStateOf<String?>(null) }
    var lines by remember { mutableStateOf<List<String>>(emptyList()) }
    var sent by remember { mutableIntStateOf(0) }
    var received by remember { mutableIntStateOf(0) }
    var latencies by remember { mutableStateOf<List<Long>>(emptyList()) }

    val consoleState = rememberLazyListState()
    LaunchedEffect(lines.size) {
        if (lines.isNotEmpty()) consoleState.scrollToItem(lines.lastIndex)
    }

    LaunchedEffect(running, target) {
        if (!running) return@LaunchedEffect
        val clean = target.trim()
        if (clean.isEmpty()) {
            running = false
            return@LaunchedEffect
        }

        val address = withContext(Dispatchers.IO) {
            runCatching { InetAddress.getByName(clean) }.getOrNull()
        }
        if (address == null) {
            error = "域名解析失败"
            running = false
            return@LaunchedEffect
        }

        val ip = address.hostAddress.orEmpty()
        val isV6 = address is Inet6Address
        resolved = ip
        family = if (isV6) "IPv6" else "IPv4"
        error = null
        sent = 0
        received = 0
        latencies = emptyList()
        lines = listOf("PING $clean ($ip) 56 data bytes")

        var sequence = 0
        while (isActive && running) {
            sequence++
            val latency = withContext(Dispatchers.IO) { HostPing.pingOnce(ip, 1) }
            sent = sequence
            if (latency != null) {
                received = received + 1
                latencies = (latencies + latency).takeLast(500)
                lines = (lines + "来自 $ip 的回复: seq=$sequence time=${latency}ms").takeLast(300)
            } else {
                lines = (lines + "请求超时: seq=$sequence").takeLast(300)
            }
            delay(900)
        }
    }

    val loss = if (sent == 0) 0 else (((sent - received) * 100.0) / sent).toInt()
    val min = latencies.minOrNull() ?: 0L
    val max = latencies.maxOrNull() ?: 0L
    val avg = if (latencies.isEmpty()) 0L else latencies.average().toLong()

    Scaffold(
        containerColor = Color.White,
        topBar = {
            CenterAlignedTopAppBar(
                title = {
                    Text(
                        "Ping 测试",
                        fontSize = 20.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = ToolText,
                    )
                },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(
                            Icons.AutoMirrored.Filled.KeyboardArrowLeft,
                            contentDescription = "返回",
                            tint = ToolText,
                            modifier = Modifier.size(30.dp),
                        )
                    }
                },
                colors = TopAppBarDefaults.centerAlignedTopAppBarColors(containerColor = ToolFill),
            )
        },
    ) { padding ->
        Column(
            Modifier
                .padding(padding)
                .fillMaxSize()
                .background(Color.White)
                .padding(horizontal = 16.dp),
        ) {
            Spacer(Modifier.height(12.dp))
            Text(
                "支持 IPv4、IPv6 和域名；连续 Ping，直到手动停止。系统不允许 ICMP 时自动退回 TCP。",
                fontSize = 12.sp,
                color = ToolSecondary,
            )
            Spacer(Modifier.height(10.dp))
            OutlinedTextField(
                value = target,
                onValueChange = {
                    target = it
                    error = null
                },
                label = { Text("IP / 域名") },
                placeholder = { Text("192.168.1.1、::1、example.com") },
                singleLine = true,
                enabled = !running,
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri),
                modifier = Modifier.fillMaxWidth(),
            )
            Spacer(Modifier.height(10.dp))
            Button(
                onClick = {
                    if (running) {
                        running = false
                    } else {
                        if (target.isBlank()) {
                            error = "请输入 IP 或域名"
                        } else {
                            running = true
                        }
                    }
                },
                modifier = Modifier
                    .fillMaxWidth()
                    .height(40.dp),
                shape = RoundedCornerShape(6.dp),
                colors = ButtonDefaults.buttonColors(
                    containerColor = ToolRed,
                    contentColor = Color.White,
                ),
                contentPadding = PaddingValues(0.dp),
            ) {
                Text(
                    when {
                        running -> "停止 Ping"
                        lines.isNotEmpty() -> "重新 Ping"
                        else -> "开始 Ping"
                    },
                    fontSize = 17.sp,
                    fontWeight = FontWeight.SemiBold,
                )
            }

            error?.let {
                Spacer(Modifier.height(8.dp))
                Text(it, fontSize = 12.sp, color = ToolRed)
            }

            if (resolved.isNotBlank()) {
                Spacer(Modifier.height(12.dp))
                Column(
                    Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(6.dp))
                        .background(ToolFill)
                        .padding(horizontal = 14.dp, vertical = 10.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    ToolInfoRow("目标", target.trim())
                    ToolInfoRow("解析地址", "$resolved  ($family)")
                    if (sent > 0) {
                        ToolInfoRow("发送 / 收到", "$sent / $received")
                        ToolInfoRow("丢包率", "$loss%")
                        ToolInfoRow(
                            "延迟",
                            if (received > 0) {
                                "最小 ${min}ms · 平均 ${avg}ms · 最大 ${max}ms"
                            } else {
                                "无响应"
                            },
                        )
                    }
                }
            }

            Spacer(Modifier.height(12.dp))
            Row(
                Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    "输出",
                    fontSize = 15.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = ToolText,
                )
                Spacer(Modifier.weight(1f))
                TextButton(
                    enabled = !running && lines.isNotEmpty(),
                    onClick = {
                        lines = emptyList()
                        sent = 0
                        received = 0
                        latencies = emptyList()
                        resolved = ""
                        family = ""
                        error = null
                    },
                ) { Text("清空") }
            }

            Box(
                Modifier
                    .fillMaxWidth()
                    .weight(1f)
                    .clip(RoundedCornerShape(8.dp))
                    .background(ConsoleBg)
                    .padding(12.dp),
            ) {
                if (lines.isEmpty()) {
                    Text(
                        "输入地址后点击开始 Ping",
                        fontSize = 12.sp,
                        color = ConsoleText.copy(alpha = 0.55f),
                        fontFamily = FontFamily.Monospace,
                    )
                } else {
                    LazyColumn(state = consoleState) {
                        items(lines) { line ->
                            Text(
                                line,
                                fontSize = 12.sp,
                                lineHeight = 18.sp,
                                color = ConsoleText,
                                fontFamily = FontFamily.Monospace,
                            )
                        }
                    }
                }
            }
            Spacer(Modifier.height(12.dp))
        }
    }
}

@Composable
private fun ToolInfoRow(label: String, value: String) {
    Row {
        Text(
            label,
            fontSize = 12.sp,
            color = ToolSecondary,
            modifier = Modifier.size(width = 76.dp, height = 18.dp),
        )
        Text(
            value,
            fontSize = 13.sp,
            color = ToolText,
            modifier = Modifier.weight(1f),
        )
    }
}
