package com.yitiaoshi.app.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowLeft
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CenterAlignedTopAppBar
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.yitiaoshi.core.scan.PingHost
import com.yitiaoshi.core.util.Ip
import java.util.Locale

private val PingRed = Color(0xFFF84B3D)
private val PingOnline = Color(0xFF10C1D1)
private val PingOffline = Color(0xFFD6D7DC)
private val PingUnscanned = Color(0xFFF6F7FB)
private val PingFill = Color(0xFFF6F7FB)
private val PingDivider = Color(0xFFEEEEEE)
private val PingText = Color(0xFF171717)
private val PingTextSecondary = Color(0xFF666666)

private data class PingSection(
    val base: String,
    val online: Int,
    val rows: List<List<Int>>,
)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun PingScanScreen(
    viewModel: MainViewModel,
    onBack: () -> Unit,
) {
    val state by viewModel.pingScan.collectAsState()
    val (defaultStart, defaultEnd) = remember { viewModel.suggestedIpRange() }

    var start by rememberSaveable { mutableStateOf(defaultStart) }
    var end by rememberSaveable { mutableStateOf(defaultEnd) }
    var selected by remember { mutableStateOf<PingHost?>(null) }

    val hasScanned = state.total > 0
    val sections = remember(state.startIp, state.endIp, state.results) {
        buildPingSections(state.startIp, state.endIp, state.results)
    }

    Scaffold(
        containerColor = Color.White,
        topBar = {
            CenterAlignedTopAppBar(
                title = {
                    Text(
                        "Ping 工具",
                        fontSize = 20.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = PingText,
                    )
                },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(
                            Icons.AutoMirrored.Filled.KeyboardArrowLeft,
                            contentDescription = "返回",
                            tint = PingText,
                            modifier = Modifier.size(30.dp),
                        )
                    }
                },
                colors = TopAppBarDefaults.centerAlignedTopAppBarColors(containerColor = PingFill),
            )
        },
    ) { padding ->
        Column(
            Modifier
                .padding(padding)
                .fillMaxSize()
                .background(Color.White),
        ) {
            Column(
                Modifier
                    .fillMaxWidth()
                    .padding(start = 16.dp, end = 16.dp, top = 12.dp),
            ) {
                PingFieldRow(
                    label = "起始 IP",
                    value = start,
                    onValueChange = { start = it },
                )
                Spacer(Modifier.height(24.dp))
                PingFieldRow(
                    label = "结束 IP",
                    value = end,
                    onValueChange = { end = it },
                )

                if (start.isBlank() || end.isBlank()) {
                    Spacer(Modifier.height(8.dp))
                    Text(
                        "未检测到当前局域网，请手动填写起止 IP",
                        fontSize = 12.sp,
                        color = PingTextSecondary,
                    )
                }

                Spacer(Modifier.height(28.dp))

                Button(
                    onClick = {
                        if (state.scanning) {
                            viewModel.cancelPingScan()
                        } else {
                            viewModel.startPingScan(start, end)
                        }
                    },
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(40.dp),
                    shape = RoundedCornerShape(6.dp),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = PingRed,
                        contentColor = Color.White,
                    ),
                    contentPadding = PaddingValues(0.dp),
                ) {
                    Text(
                        when {
                            state.scanning -> "停止 Ping"
                            !hasScanned -> "开始 Ping"
                            else -> "重新 Ping"
                        },
                        fontSize = 17.sp,
                        fontWeight = FontWeight.SemiBold,
                    )
                }

                if (state.scanning) {
                    Spacer(Modifier.height(10.dp))
                    LinearProgressIndicator(
                        progress = { state.progress },
                        modifier = Modifier.fillMaxWidth(),
                        color = PingRed,
                        trackColor = PingFill,
                    )
                    Spacer(Modifier.height(4.dp))
                    Text(
                        "已 Ping ${state.done} / ${state.total}",
                        fontSize = 12.sp,
                        color = PingTextSecondary,
                    )
                }

                state.error?.let { error ->
                    Spacer(Modifier.height(8.dp))
                    Text(error, fontSize = 12.sp, color = PingRed)
                }

                Spacer(Modifier.height(16.dp))
            }

            if (!hasScanned) {
                HorizontalDivider(color = PingDivider)
                Box(
                    Modifier
                        .fillMaxWidth()
                        .weight(1f)
                        .background(PingFill),
                )
            } else {
                HorizontalDivider(color = PingDivider)

                Column(
                    Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp),
                ) {
                    Spacer(Modifier.height(8.dp))
                    Text(
                        "扫描结果",
                        fontSize = 17.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = PingText,
                    )
                    Spacer(Modifier.height(14.dp))
                    Box(
                        Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(6.dp))
                            .background(PingFill)
                            .padding(vertical = 10.dp),
                        contentAlignment = Alignment.Center,
                    ) {
                        Text(
                            "在线总数：${state.onlineCount}",
                            fontSize = 19.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = PingText,
                        )
                    }
                    Spacer(Modifier.height(22.dp))

                    Row(
                        Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Box(
                            Modifier
                                .width(3.dp)
                                .height(15.dp)
                                .clip(RoundedCornerShape(2.dp))
                                .background(PingRed),
                        )
                        Spacer(Modifier.width(6.dp))
                        Text(
                            "图形视图",
                            fontSize = 16.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = PingText,
                        )
                        Spacer(Modifier.weight(1f))
                        PingLegend(PingOnline, "在线")
                        Spacer(Modifier.width(12.dp))
                        PingLegend(PingOffline, "离线")
                        Spacer(Modifier.width(12.dp))
                        PingLegend(PingUnscanned, "未 Ping")
                    }
                    Spacer(Modifier.height(12.dp))
                }

                if (sections.isEmpty()) {
                    Text(
                        "输入起止 IP 后点击开始 Ping",
                        fontSize = 14.sp,
                        color = PingTextSecondary,
                        textAlign = TextAlign.Center,
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(32.dp),
                    )
                } else {
                    LazyColumn(
                        modifier = Modifier.weight(1f),
                        contentPadding = PaddingValues(bottom = 24.dp),
                    ) {
                        sections.forEach { section ->
                            item(key = "h-${section.base}") {
                                PingSectionHeader(section)
                            }
                            items(
                                items = section.rows,
                                key = { row -> "r-${section.base}-${row.firstOrNull() ?: 0}" },
                            ) { row ->
                                PingRow(
                                    base = section.base,
                                    octets = row,
                                    results = state.results,
                                    onSelect = { selected = it },
                                )
                            }
                            item(key = "s-${section.base}") {
                                Spacer(Modifier.height(10.dp))
                            }
                        }
                    }
                }
            }
        }
    }

    selected?.let { host ->
        AlertDialog(
            onDismissRequest = { selected = null },
            title = { Text(host.ip) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text(if (host.online) "状态：在线" else "状态：离线")
                    if (host.online) {
                        Text("延迟：${host.latencyMs} ms")
                    }
                    Text(
                        "Ping 只做存活探测，不会修改设备。",
                        fontSize = 12.sp,
                        color = PingTextSecondary,
                    )
                }
            },
            confirmButton = {
                TextButton(onClick = { selected = null }) { Text("关闭") }
            },
        )
    }
}

@Composable
private fun PingFieldRow(
    label: String,
    value: String,
    onValueChange: (String) -> Unit,
) {
    val octets = remember(value) { value.toOctets() }
    val focusRequesters = remember { List(4) { FocusRequester() } }

    Row(verticalAlignment = Alignment.CenterVertically) {
        Text(
            label,
            fontSize = 17.sp,
            fontWeight = FontWeight.SemiBold,
            color = PingText,
            modifier = Modifier.width(80.dp),
        )
        Spacer(Modifier.weight(1f))
        Row(
            modifier = Modifier
                .width(152.dp)
                .height(30.dp)
                .clip(RoundedCornerShape(4.dp))
                .background(PingFill)
                .padding(horizontal = 5.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            octets.forEachIndexed { index, octet ->
                BasicTextField(
                    value = octet,
                    onValueChange = { raw ->
                        val digits = raw.filter(Char::isDigit).take(3)
                        val safe = when {
                            digits.isEmpty() -> ""
                            digits.toInt() > 255 -> "255"
                            else -> digits
                        }
                        val updated = octets.toMutableList().apply { set(index, safe) }
                        onValueChange(updated.joinToString("."))
                        if (index < 3 && (safe.length == 3 || raw.contains('.'))) {
                            focusRequesters[index + 1].requestFocus()
                        }
                    },
                    modifier = Modifier
                        .weight(1f)
                        .focusRequester(focusRequesters[index])
                        .onPreviewKeyEvent { event ->
                            if (event.type == KeyEventType.KeyDown &&
                                event.key == Key.Backspace &&
                                octet.isEmpty() &&
                                index > 0
                            ) {
                                focusRequesters[index - 1].requestFocus()
                                true
                            } else {
                                false
                            }
                        },
                    singleLine = true,
                    textStyle = MaterialTheme.typography.bodyLarge.copy(
                        textAlign = TextAlign.Center,
                        color = Color(0xFF333333),
                    ),
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    cursorBrush = SolidColor(PingRed),
                    decorationBox = { innerTextField ->
                        Box(contentAlignment = Alignment.Center) {
                            if (octet.isEmpty()) {
                                Text("0", fontSize = 16.sp, color = Color(0xFFBDBDBD))
                            }
                            innerTextField()
                        }
                    },
                )
                if (index < 3) {
                    Text(".", fontSize = 16.sp, color = Color(0xFF999999))
                }
            }
        }
    }
}

private fun String.toOctets(): List<String> {
    val parts = split('.').take(4).toMutableList()
    while (parts.size < 4) parts.add("")
    return parts
}

@Composable
private fun PingLegend(color: Color, label: String) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Box(
            Modifier
                .size(11.dp)
                .clip(RoundedCornerShape(3.dp))
                .background(color),
        )
        Spacer(Modifier.width(5.dp))
        Text(label, fontSize = 13.sp, color = PingText)
    }
}

@Composable
private fun PingSectionHeader(section: PingSection) {
    Row(
        Modifier
            .fillMaxWidth()
            .padding(start = 16.dp, end = 16.dp, top = 2.dp, bottom = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            "IP 地址: ${section.base}.X",
            fontSize = 14.sp,
            fontWeight = FontWeight.Medium,
            color = PingText,
        )
        Spacer(Modifier.weight(1f))
        Text(
            "在线数: ${section.online}",
            fontSize = 14.sp,
            fontWeight = FontWeight.Medium,
            color = PingText,
        )
    }
}

@Composable
private fun PingRow(
    base: String,
    octets: List<Int>,
    results: Map<String, PingHost>,
    onSelect: (PingHost) -> Unit,
) {
    Row(
        Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 2.dp),
        horizontalArrangement = Arrangement.spacedBy(3.dp),
    ) {
        repeat(10) { index ->
            val octet = octets.getOrNull(index)
            if (octet == null) {
                Spacer(Modifier.weight(1f))
            } else {
                val result = results["$base.$octet"]
                val background = when {
                    result == null -> PingUnscanned
                    result.online -> PingOnline
                    else -> PingOffline
                }
                val textColor = when {
                    result == null -> Color(0xFFAAAAAA)
                    result.online -> Color.White
                    else -> Color(0xFF333333)
                }

                Box(
                    Modifier
                        .weight(1f)
                        .aspectRatio(1f)
                        .clip(RoundedCornerShape(3.dp))
                        .background(background)
                        .clickable(enabled = result != null) {
                            result?.let(onSelect)
                        },
                    contentAlignment = Alignment.Center,
                ) {
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.Center,
                    ) {
                        Text(
                            octet.toString(),
                            color = textColor,
                            fontSize = 12.sp,
                            lineHeight = 12.sp,
                        )
                        if (result?.online == true) {
                            Text(
                                pingLatencyLabel(result.latencyMs),
                                color = Color.White.copy(alpha = 0.92f),
                                fontSize = 8.sp,
                                lineHeight = 9.sp,
                            )
                        }
                    }
                }
            }
        }
    }
}

private fun pingLatencyLabel(ms: Long): String = when {
    ms < 1 -> "<1ms"
    ms < 1000 -> "${ms}ms"
    else -> String.format(Locale.US, "%.1fs", ms / 1000.0)
}

private fun buildPingSections(
    startIp: String,
    endIp: String,
    results: Map<String, PingHost>,
): List<PingSection> {
    val start = Ip.toLong(startIp) ?: return emptyList()
    val end = Ip.toLong(endIp) ?: return emptyList()
    if (end < start) return emptyList()

    val sections = ArrayList<PingSection>()
    var subnet = start and 0xFFFFFF00L
    val lastSubnet = end and 0xFFFFFF00L

    while (subnet <= lastSubnet) {
        val base = Ip.fromLong(subnet).substringBeforeLast('.')
        var online = 0
        for (octet in 1..255) {
            val value = subnet + octet
            if (value in start..end && results["$base.$octet"]?.online == true) {
                online++
            }
        }
        sections.add(
            PingSection(
                base = base,
                online = online,
                rows = (1..255).chunked(10),
            ),
        )
        subnet += 256
    }
    return sections
}
