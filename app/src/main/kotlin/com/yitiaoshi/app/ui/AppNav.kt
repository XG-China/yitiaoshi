package com.yitiaoshi.app.ui

import android.net.Uri
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.rememberNavController
import com.yitiaoshi.app.BuildConfig

object Routes {
    const val LIST = "list"
    const val DETAIL = "detail/{deviceId}"
    const val PREVIEW = "preview/{deviceId}"
    const val SETTINGS = "settings"
    const val IP_SCAN = "ipscan"
    const val PING_SCAN = "pingscan"
    const val PING_TOOL = "pingtool"

    fun detail(deviceId: String): String = "detail/${Uri.encode(deviceId)}"
    fun preview(deviceId: String): String = "preview/${Uri.encode(deviceId)}"
}

@Composable
fun AppNav(demo: Boolean = false) {
    val viewModel: MainViewModel = viewModel()
    val state by viewModel.state.collectAsState()
    val navController = rememberNavController()
    var showSubnetDialog by rememberSaveable { mutableStateOf(false) }
    var showBatchDialog by rememberSaveable { mutableStateOf(false) }
    var showBatchActivateDialog by rememberSaveable { mutableStateOf(false) }
    var showBatchTimeSyncDialog by rememberSaveable { mutableStateOf(false) }
    var showBatchRebootDialog by rememberSaveable { mutableStateOf(false) }
    var showAddDialog by rememberSaveable { mutableStateOf(false) }

    LaunchedEffect(demo) {
        if (demo && BuildConfig.DEBUG) {
            viewModel.loadDemoData()
        }
    }

    NavHost(navController = navController, startDestination = Routes.LIST) {
        composable(Routes.LIST) {
            DeviceListScreen(
                state = state,
                onScan = viewModel::scan,
                onSubnetScan = { showSubnetDialog = true },
                onCancelSubnetScan = viewModel::cancelSubnetScan,
                onEnterSelection = viewModel::enterSelection,
                onExitSelection = viewModel::exitSelection,
                onToggleSelection = viewModel::toggleSelection,
                onSelectAll = viewModel::selectAll,
                onBatch = { if (state.selected.isNotEmpty()) showBatchDialog = true },
                onBatchActivate = {
                    val activatable = state.devices.any {
                        it.ip in state.selected && it.activated == false && it.supportsSadpBatch
                    }
                    if (activatable) showBatchActivateDialog = true
                },
                onBatchTimeSync = {
                    if (state.selected.isNotEmpty()) showBatchTimeSyncDialog = true
                },
                onBatchReboot = {
                    if (state.selected.isNotEmpty()) showBatchRebootDialog = true
                },
                onOpenSettings = { navController.navigate(Routes.SETTINGS) },
                onManualAdd = { showAddDialog = true },
                onToggleFavorite = viewModel::toggleFavorite,
                onDeviceClick = { device -> navController.navigate(Routes.detail(device.id)) },
            )
        }

        composable(Routes.DETAIL) { entry ->
            val deviceId = entry.arguments?.getString("deviceId")?.let(Uri::decode)
            DeviceDetailScreen(
                viewModel = viewModel,
                state = state,
                deviceId = deviceId,
                onBack = { navController.popBackStack() },
                onPreview = {
                    if (deviceId != null) navController.navigate(Routes.preview(deviceId))
                },
            )
        }

        composable(Routes.PREVIEW) { entry ->
            val deviceId = entry.arguments?.getString("deviceId")?.let(Uri::decode)
            PreviewScreen(
                viewModel = viewModel,
                state = state,
                deviceId = deviceId,
                onBack = { navController.popBackStack() },
            )
        }

        composable(Routes.SETTINGS) {
            SettingsScreen(
                viewModel = viewModel,
                state = state,
                onOpenIpScan = { navController.navigate(Routes.IP_SCAN) },
                onOpenPingScan = { navController.navigate(Routes.PING_SCAN) },
                onOpenPingTool = { navController.navigate(Routes.PING_TOOL) },
                onBack = { navController.popBackStack() },
            )
        }

        composable(Routes.IP_SCAN) {
            IpScanScreen(
                viewModel = viewModel,
                onBack = { navController.popBackStack() },
            )
        }

        composable(Routes.PING_SCAN) {
            PingScanScreen(
                viewModel = viewModel,
                onBack = { navController.popBackStack() },
            )
        }

        composable(Routes.PING_TOOL) {
            PingToolScreen(
                onBack = { navController.popBackStack() },
            )
        }
    }

    if (showSubnetDialog) {
        SubnetScanDialog(
            defaultTarget = viewModel.suggestedSubnet(),
            onDismiss = { showSubnetDialog = false },
            onStart = { target, username, password ->
                showSubnetDialog = false
                viewModel.scanSubnet(target, username, password)
            },
        )
    }

    if (showAddDialog) {
        ManualAddDialog(
            initialUsername = viewModel.defaultUsername(),
            onDismiss = { showAddDialog = false },
            onAdd = { ip, username, password, vendor ->
                showAddDialog = false
                viewModel.addDeviceByIp(ip, username, password, vendor)
            },
        )
    }

    if (showBatchDialog || state.batch?.kind == BatchKind.IP) {
        val selectedIps = state.selected
        BatchIpDialog(
            devices = state.devices.filter { it.ip in selectedIps && it.supportsSadpBatch },
            batch = state.batch,
            errorMessage = state.error,
            occupiedIps = state.devices.filter { it.ip !in selectedIps }.map { it.ip }.toSet(),
            onDismiss = {
                if (state.batch?.running != true) {
                    showBatchDialog = false
                    viewModel.clearBatch()
                }
            },
            onCancelRun = viewModel::cancelBatch,
            onApply = { assignments, netmask, gateway, dhcp, password, useSavedCredentials ->
                viewModel.applyBatch(
                    assignments = assignments,
                    netmask = netmask,
                    gateway = gateway,
                    dhcp = dhcp,
                    password = password,
                    useSavedCredentials = useSavedCredentials,
                )
            },
            onRescan = {
                showBatchDialog = false
                viewModel.clearBatch()
                viewModel.exitSelection()
                viewModel.scan()
            },
        )
    }

    if (showBatchActivateDialog || state.batch?.kind == BatchKind.ACTIVATE) {
        val targets = state.devices.filter {
            it.ip in state.selected && it.activated == false && it.supportsSadpBatch
        }
        BatchActivateDialog(
            devices = targets,
            batch = state.batch,
            errorMessage = state.error,
            onDismiss = {
                if (state.batch?.running != true) {
                    showBatchActivateDialog = false
                    viewModel.clearBatch()
                }
            },
            onCancelRun = viewModel::cancelBatch,
            onApply = { password -> viewModel.applyBatchActivate(targets, password) },
            onRescan = {
                showBatchActivateDialog = false
                viewModel.clearBatch()
                viewModel.exitSelection()
                viewModel.scan()
            },
        )
    }

    if (showBatchTimeSyncDialog || state.batch?.kind == BatchKind.TIME_SYNC) {
        val targets = state.devices.filter { it.ip in state.selected }
        BatchSimpleDialog(
            title = "批量校时",
            description = "把所选设备的系统时间校准为手机当前时间（UTC）。设备需要已开启 ONVIF 并保存过密码。",
            confirmLabel = "开始校时",
            devices = targets,
            batch = state.batch,
            errorMessage = state.error,
            onDismiss = {
                if (state.batch?.running != true) {
                    showBatchTimeSyncDialog = false
                    viewModel.clearBatch()
                }
            },
            onCancelRun = viewModel::cancelBatch,
            onApply = { viewModel.applyBatchTimeSync(targets) },
        )
    }

    if (showBatchRebootDialog || state.batch?.kind == BatchKind.REBOOT) {
        val targets = state.devices.filter { it.ip in state.selected }
        BatchSimpleDialog(
            title = "批量重启",
            description = "通过 ONVIF 向所选设备发送重启指令，设备会短暂离线。设备需要已开启 ONVIF 并保存过密码。",
            confirmLabel = "开始重启",
            devices = targets,
            batch = state.batch,
            errorMessage = state.error,
            onDismiss = {
                if (state.batch?.running != true) {
                    showBatchRebootDialog = false
                    viewModel.clearBatch()
                }
            },
            onCancelRun = viewModel::cancelBatch,
            onApply = { viewModel.applyBatchReboot(targets) },
        )
    }
}
