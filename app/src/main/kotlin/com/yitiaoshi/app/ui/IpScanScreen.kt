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
import com.yitiaoshi.core.scan.IpScanResult
import com.yitiaoshi.core.util.Ip
import java.util.Locale

private val ScanRed = Color(0xFFF84B3D)
private val OnlineColor = Color(0xFF10C1D1)
private val OfflineColor = Color(0xFFD6D7DC)
private val UnscannedColor = Color(0xFFF6F7FB)
private val OnlineText = Color.White
private val OfflineText = Color(0xFF333333)
private val UnscannedText = Color(0xFFAAAAAA)
private val FillColor = Color(0xFFF6F7FB)
private val DividerColor = Color(0xFFEEEEEE)
private val TextPrimary = Color(0xFF171717)
private val TextSecondary = Color(0xFF666666)

private const val MAX_OCTET = 255
private const val ROWS_PER_SUBNET = 26
private const val ITEMS_PER_SUBNET = ROWS_PER_SUBNET + 1
private const val LARGE_SCAN_WARNING = 4096L

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun IpScanScreen(
    viewModel: MainViewModel,
    onBack: () -> Unit,
) {
    val state by viewModel.ipScan.collectAsState()
    val (defaultStart, defaultEnd) = remember { viewModel.suggestedIpRange() }

    var start by rememberSaveable { mutableStateOf(defaultStart) }
    var end by rememberSaveable { mutableStateOf(defaultEnd) }
    var selected by remember { mutableStateOf<IpScanResult?>(null) }
    var message by remember { mutableStateOf<String?>(null) }
    var pendingRange by remember { mutableStateOf<Pair<String, String>?>(null) }

    val hasScanned = state.total > 0
    val requestedCount = remember(start, end) { rangeCount(start, end) }

    val gridStart = Ip.toLong(state.startIp)
    val gridEnd = Ip.toLong(state.endIp)
    val validGrid = gridStart != null && gridEnd != null && gridEnd >= gridStart
    val firstSubnet = if (validGrid) gridStart!! and 0xFFFFFF00L else 0L
    val lastSubnet = if (validGrid) gridEnd!! and 0xFFFFFF00L else -1L
    val subnetCount = if (validGrid) (((lastSubnet - firstSubnet) / 256) + 1).toInt() else 0

    Scaffold(
        containerColor = Color.White,
        topBar = {
            CenterAlignedTopAppBar(
                title = {
                    Text(
                        "IP 扫描",
                        fontSize = 20.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = TextPrimary,
                    )
                },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(
                            Icons.AutoMirrored.Filled.KeyboardArrowLeft,
                            contentDescription = "返回",
                            tint = TextPrimary,
                            modifier = Modifier.size(30.dp),
                        )
                    }
                },
                colors = TopAppBarDefaults.centerAlignedTopAppBarColors(
                    containerColor = FillColor,
                ),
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
                IpFieldRow(
                    label = "起始 IP",
                    value = start,
                    onValueChange = { start = it },
                )
                Spacer(Modifier.height(24.dp))
                IpFieldRow(
                    label = "结束 IP",
                    value = end,
                    onValueChange = { end = it },
                )

                if (start.isBlank() || end.isBlank()) {
                    Spacer(Modifier.height(8.dp))
                    Text(
                        "未检测到当前局域网，请手动填写起止 IP",
                        fontSize = 12.sp,
                        color = TextSecondary,
                    )
                }

                Spacer(Modifier.height(28.dp))

                Button(
                    onClick = {
                        when {
                            state.scanning -> viewModel.cancelIpScan()
                            requestedCount > LARGE_SCAN_WARNING -> pendingRange = start to end
                            else -> viewModel.startIpScan(start, end)
                        }
                    },
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(40.dp),
                    shape = RoundedCornerShape(6.dp),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = ScanRed,
                        contentColor = Color.White,
                    ),
                    contentPadding = PaddingValues(0.dp),
                ) {
                    Text(
                        when {
                            state.scanning -> "停止扫描"
                            !hasScanned -> "开始扫描"
                            else -> "重新扫描"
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
                        color = ScanRed,
                        trackColor = FillColor,
                    )
                    Spacer(Modifier.height(4.dp))
                    Text(
                        "已扫描 ${state.done} / ${state.total}",
                        fontSize = 12.sp,
                        color = TextSecondary,
                    )
                }

                state.error?.let { error ->
                    Spacer(Modifier.height(8.dp))
                    Text(
                        error,
                        fontSize = 12.sp,
                        color = ScanRed,
                    )
                }

                Spacer(Modifier.height(16.dp))
            }

            if (!hasScanned) {
                HorizontalDivider(color = DividerColor)
                Box(
                    Modifier
                        .fillMaxWidth()
                        .weight(1f)
                        .background(FillColor),
                )
            } else {
                HorizontalDivider(color = DividerColor)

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
                        color = TextPrimary,
                    )
                    Spacer(Modifier.height(14.dp))
                    Box(
                        Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(6.dp))
                            .background(FillColor)
                            .padding(vertical = 10.dp),
                        contentAlignment = Alignment.Center,
                    ) {
                        Text(
                            "在线总数：${state.onlineCount}",
                            fontSize = 19.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = TextPrimary,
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
                                .background(ScanRed),
                        )
                        Spacer(Modifier.width(6.dp))
                        Text(
                            "图形视图",
                            fontSize = 16.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = TextPrimary,
                        )
                        Spacer(Modifier.weight(1f))
                        LegendItem(OnlineColor, "在线")
                        Spacer(Modifier.width(12.dp))
                        LegendItem(OfflineColor, "空闲")
                        Spacer(Modifier.width(12.dp))
                        LegendItem(UnscannedColor, "未扫描")
                    }
                    Spacer(Modifier.height(12.dp))
                }

                if (subnetCount <= 0) {
                    Text(
                        "输入起止 IP 后点击重新扫描",
                        fontSize = 14.sp,
                        color = TextSecondary,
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
                        items(
                            count = subnetCount * ITEMS_PER_SUBNET,
                            key = { it },
                        ) { itemIndex ->
                            val subnetIndex = itemIndex / ITEMS_PER_SUBNET
                            val within = itemIndex % ITEMS_PER_SUBNET
                            val subnet = firstSubnet + subnetIndex * 256L
                            val base = Ip.fromLong(subnet).substringBeforeLast('.')

                            if (within == 0) {
                                SectionHeader(
                                    base = base,
                                    online = state.subnetOnline[base] ?: 0,
                                )
                            } else {
                                val firstOctet = (within - 1) * 10 + 1
                                val lastOctet = minOf(within * 10, MAX_OCTET)
                                IpRow(
                                    base = base,
                                    octets = firstOctet..lastOctet,
                                    state = state,
                                    onSelect = { selected = it },
                                )
                            }
                        }
                    }
                }
            }
        }
    }

    pendingRange?.let { (rangeStart, rangeEnd) ->
        AlertDialog(
            onDismissRequest = { pendingRange = null },
            title = { Text("扫描大范围") },
            text = {
                Text(
                    "该范围包含 ${"%,d".format(requestedCount)} 个地址，" +
                        "扫描可能需要较长时间，期间可随时停止。确定开始？",
                )
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        pendingRange = null
                        viewModel.startIpScan(rangeStart, rangeEnd)
                    },
                ) { Text("开始扫描") }
            },
            dismissButton = {
                TextButton(onClick = { pendingRange = null }) { Text("取消") }
            },
        )
    }

    selected?.let { result ->
        AlertDialog(
            onDismissRequest = { selected = null },
            title = { Text(result.ip) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text("状态：在线")
                    Text("开放端口：${result.openPorts.joinToString(" / ")}")
                    Text("探测耗时：${result.latencyMs} ms")
                    Text(
                        "添加到设备列表后会自动探测协议和厂商。",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        viewModel.addScannedDevice(result.ip)
                        selected = null
                        message = "已加入设备列表，返回列表查看"
                    },
                ) { Text("添加到设备列表") }
            },
            dismissButton = {
                TextButton(onClick = { selected = null }) { Text("关闭") }
            },
        )
    }

    message?.let {
        InfoDialog(message = it, onDismiss = { message = null })
    }
}

@Composable
private fun IpFieldRow(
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
            color = TextPrimary,
            modifier = Modifier.width(80.dp),
        )
        Spacer(Modifier.weight(1f))
        Row(
            modifier = Modifier
                .width(152.dp)
                .height(30.dp)
                .clip(RoundedCornerShape(4.dp))
                .background(FillColor)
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
                            digits.toInt() > MAX_OCTET -> MAX_OCTET.toString()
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
                    cursorBrush = SolidColor(ScanRed),
                    decorationBox = { innerTextField ->
                        Box(contentAlignment = Alignment.Center) {
                            if (octet.isEmpty()) {
                                Text(
                                    "0",
                                    fontSize = 16.sp,
                                    color = Color(0xFFBDBDBD),
                                )
                            }
                            innerTextField()
                        }
                    },
                )
                if (index < 3) {
                    Text(
                        ".",
                        fontSize = 16.sp,
                        color = Color(0xFF999999),
                    )
                }
            }
        }
    }
}

/** 把 "10.0.2.1" 拆成固定的四段，缺省段补空串。 */
private fun String.toOctets(): List<String> {
    val parts = split('.').take(4).toMutableList()
    while (parts.size < 4) parts.add("")
    return parts
}

private fun rangeCount(start: String, end: String): Long {
    val from = Ip.toLong(start) ?: return 0L
    val to = Ip.toLong(end) ?: return 0L
    return if (to >= from) to - from + 1 else 0L
}

private fun ipLatencyLabel(ms: Long): String = when {
    ms < 1 -> "<1ms"
    ms < 1000 -> "${ms}ms"
    else -> String.format(Locale.US, "%.1fs", ms / 1000.0)
}

@Composable
private fun LegendItem(color: Color, label: String) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Box(
            Modifier
                .size(11.dp)
                .clip(RoundedCornerShape(3.dp))
                .background(color),
        )
        Spacer(Modifier.width(5.dp))
        Text(label, fontSize = 13.sp, color = TextPrimary)
    }
}

@Composable
private fun SectionHeader(base: String, online: Int) {
    Row(
        Modifier
            .fillMaxWidth()
            .padding(start = 16.dp, end = 16.dp, top = 2.dp, bottom = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            "IP 地址: $base.X",
            fontSize = 14.sp,
            fontWeight = FontWeight.Medium,
            color = TextPrimary,
        )
        Spacer(Modifier.weight(1f))
        Text(
            "在线数: $online",
            fontSize = 14.sp,
            fontWeight = FontWeight.Medium,
            color = TextPrimary,
        )
    }
}

@Composable
private fun IpRow(
    base: String,
    octets: IntRange,
    state: IpScanUiState,
    onSelect: (IpScanResult) -> Unit,
) {
    Row(
        Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 2.dp),
        horizontalArrangement = Arrangement.spacedBy(3.dp),
    ) {
        repeat(10) { index ->
            val octet = octets.first + index
            if (octet > octets.last) {
                Spacer(Modifier.weight(1f))
            } else {
                val ip = "$base.$octet"
                val result = state.online[ip]
                val scanned = state.isScanned(ip)
                val background = when {
                    result != null -> OnlineColor
                    scanned -> OfflineColor
                    else -> UnscannedColor
                }
                val textColor = when {
                    result != null -> OnlineText
                    scanned -> OfflineText
                    else -> UnscannedText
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
                        if (result != null) {
                            Text(
                                ipLatencyLabel(result.latencyMs),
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
