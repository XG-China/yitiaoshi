package com.yitiaoshi.app.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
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
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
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

private val OnlineColor = Color(0xFF12B5B0)
private val OfflineColor = Color(0xFFD9DDE3)
private val UnscannedColor = Color(0xFFF0F2F5)
private val OnlineText = Color.White
private val OfflineText = Color(0xFF44546A)
private val UnscannedText = Color(0xFF9AA5B1)

private data class SubnetSection(
    val base: String,
    val online: Int,
    val rows: List<List<Int>>,
)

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

    LaunchedEffect(Unit) {
        if (!state.scanning && state.total == 0) {
            viewModel.startIpScan(defaultStart, defaultEnd)
        }
    }

    val sections = remember(state.startIp, state.endIp, state.results) {
        buildSections(state.startIp, state.endIp, state.results)
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("IP 扫描", fontWeight = FontWeight.SemiBold) },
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
                .fillMaxSize(),
        ) {
            Column(Modifier.padding(16.dp)) {
                IpFieldRow(
                    label = "起始 IP",
                    value = start,
                    onValueChange = { start = it },
                )
                Spacer(Modifier.height(10.dp))
                IpFieldRow(
                    label = "结束 IP",
                    value = end,
                    onValueChange = { end = it },
                )
                Spacer(Modifier.height(14.dp))

                Button(
                    onClick = {
                        if (state.scanning) {
                            viewModel.cancelIpScan()
                        } else {
                            viewModel.startIpScan(start, end)
                        }
                    },
                    modifier = Modifier.fillMaxWidth(),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = MaterialTheme.colorScheme.error,
                    ),
                ) {
                    Text(if (state.scanning) "停止扫描" else "重新扫描")
                }

                if (state.scanning) {
                    Spacer(Modifier.height(10.dp))
                    LinearProgressIndicator(
                        progress = { state.progress },
                        modifier = Modifier.fillMaxWidth(),
                    )
                    Spacer(Modifier.height(4.dp))
                    Text(
                        "已扫描 ${state.done} / ${state.total}",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }

                state.error?.let { error ->
                    Spacer(Modifier.height(8.dp))
                    Text(
                        error,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.error,
                    )
                }
            }

            Card(
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant),
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp),
            ) {
                Column(
                    Modifier
                        .fillMaxWidth()
                        .padding(vertical = 14.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    Text(
                        "扫描结果",
                        style = MaterialTheme.typography.titleSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Spacer(Modifier.height(2.dp))
                    Text(
                        "在线总数：${state.onlineCount}",
                        style = MaterialTheme.typography.headlineSmall,
                        fontWeight = FontWeight.SemiBold,
                    )
                }
            }

            Row(
                Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 12.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(18.dp),
            ) {
                LegendItem(OnlineColor, "在线")
                LegendItem(OfflineColor, "空闲")
                LegendItem(UnscannedColor, "未扫描")
            }

            HorizontalDivider(color = MaterialTheme.colorScheme.surfaceVariant)

            if (sections.isEmpty()) {
                Text(
                    "输入起止 IP 后点击重新扫描",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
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
                            SectionHeader(section)
                        }
                        items(
                            items = section.rows,
                            key = { row -> "r-${section.base}-${row.firstOrNull() ?: 0}" },
                        ) { row ->
                            IpRow(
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
            style = MaterialTheme.typography.bodyMedium,
            modifier = Modifier.width(76.dp),
        )
        Row(
            modifier = Modifier
                .weight(1f)
                .height(52.dp)
                .border(
                    width = 1.dp,
                    color = MaterialTheme.colorScheme.outline,
                    shape = RoundedCornerShape(4.dp),
                )
                .padding(horizontal = 8.dp),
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
                    textStyle = MaterialTheme.typography.bodyMedium.copy(
                        textAlign = TextAlign.Center,
                        color = MaterialTheme.colorScheme.onSurface,
                    ),
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    cursorBrush = SolidColor(MaterialTheme.colorScheme.primary),
                    decorationBox = { innerTextField ->
                        Box(contentAlignment = Alignment.Center) {
                            if (octet.isEmpty()) {
                                Text(
                                    "0",
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.35f),
                                )
                            }
                            innerTextField()
                        }
                    },
                )
                if (index < 3) {
                    Text(
                        ".",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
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

@Composable
private fun LegendItem(color: Color, label: String) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Box(
            Modifier
                .size(12.dp)
                .clip(RoundedCornerShape(3.dp))
                .background(color),
        )
        Spacer(Modifier.width(6.dp))
        Text(label, style = MaterialTheme.typography.labelMedium)
    }
}

@Composable
private fun SectionHeader(section: SubnetSection) {
    Row(
        Modifier
            .fillMaxWidth()
            .padding(start = 16.dp, end = 16.dp, top = 10.dp, bottom = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            "IP 地址: ${section.base}.X",
            style = MaterialTheme.typography.bodySmall,
            fontWeight = FontWeight.Medium,
        )
        Spacer(Modifier.weight(1f))
        Text(
            "在线数: ${section.online}",
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

@Composable
private fun IpRow(
    base: String,
    octets: List<Int>,
    results: Map<String, IpScanResult>,
    onSelect: (IpScanResult) -> Unit,
) {
    Row(
        Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 2.dp),
        horizontalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        repeat(10) { index ->
            val octet = octets.getOrNull(index)
            if (octet == null) {
                Spacer(Modifier.weight(1f))
            } else {
                val result = results["$base.$octet"]
                val background = when {
                    result == null -> UnscannedColor
                    result.online -> OnlineColor
                    else -> OfflineColor
                }
                val textColor = when {
                    result == null -> UnscannedText
                    result.online -> OnlineText
                    else -> OfflineText
                }

                Box(
                    Modifier
                        .weight(1f)
                        .aspectRatio(1f)
                        .clip(RoundedCornerShape(4.dp))
                        .background(background)
                        .clickable(enabled = result?.online == true) {
                            result?.let(onSelect)
                        },
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        octet.toString(),
                        color = textColor,
                        fontSize = 11.sp,
                    )
                }
            }
        }
    }
}

private fun buildSections(
    startIp: String,
    endIp: String,
    results: Map<String, IpScanResult>,
): List<SubnetSection> {
    val start = Ip.toLong(startIp) ?: return emptyList()
    val end = Ip.toLong(endIp) ?: return emptyList()
    if (end < start) return emptyList()

    val sections = ArrayList<SubnetSection>()
    var subnet = start and 0xFFFFFF00L
    val lastSubnet = end and 0xFFFFFF00L

    while (subnet <= lastSubnet) {
        val base = Ip.fromLong(subnet).substringBeforeLast('.')
        var online = 0
        for (octet in 1..254) {
            val value = subnet + octet
            if (value in start..end && results["$base.$octet"]?.online == true) {
                online++
            }
        }
        sections.add(
            SubnetSection(
                base = base,
                online = online,
                rows = (1..254).chunked(10),
            ),
        )
        subnet += 256
    }
    return sections
}
