package com.example.ui.navigation

import android.Manifest
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Build
import androidx.compose.material.icons.filled.Business
import androidx.compose.material.icons.filled.Dashboard
import androidx.compose.material.icons.filled.Description
import androidx.compose.material.icons.filled.Radar
import androidx.compose.material.icons.outlined.Build
import androidx.compose.material.icons.outlined.Business
import androidx.compose.material.icons.outlined.Dashboard
import androidx.compose.material.icons.outlined.Description
import androidx.compose.material.icons.outlined.Radar
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationBarItemDefaults
import androidx.compose.material3.NavigationRail
import androidx.compose.material3.NavigationRailItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.ui.dashboard.DashboardScreen
import com.example.ui.hotel.HotelItScreen
import com.example.ui.reports.ReportsScreen
import com.example.ui.scanner.ScannerScreen
import com.example.ui.subscreens.ScanHistoryScreen
import com.example.ui.subscreens.SecurityAuditScreen
import com.example.ui.subscreens.SettingsScreen
import com.example.ui.subscreens.TopologyScreen
import com.example.ui.tools.ToolsScreen
import com.example.ui.viewmodel.MainViewModel
import com.example.ui.viewmodel.NetworkToolType

enum class MainTab(
    val label: String,
    val selectedIcon: ImageVector,
    val unselectedIcon: ImageVector,
) {
    DASHBOARD("Dashboard", Icons.Filled.Dashboard, Icons.Outlined.Dashboard),
    SCANNER("Scanner", Icons.Filled.Radar, Icons.Outlined.Radar),
    HOTEL_IT("Hotel IT", Icons.Filled.Business, Icons.Outlined.Business),
    TOOLS("Tools", Icons.Filled.Build, Icons.Outlined.Build),
    REPORTS("Reports", Icons.Filled.Description, Icons.Outlined.Description),
}

enum class SubScreen { NONE, SECURITY_AUDIT, TOPOLOGY, SETTINGS, SCAN_HISTORY }

@Composable
fun EliteScannerAppShell(viewModel: MainViewModel) {
    val prefs by viewModel.preferences.collectAsStateWithLifecycle()
    val liveNetwork by viewModel.liveNetwork.collectAsStateWithLifecycle()
    val devices by viewModel.devices.collectAsStateWithLifecycle()
    val currentScanDevices by viewModel.currentScanDevices.collectAsStateWithLifecycle()
    val selectedHistorySession by viewModel.selectedHistorySession.collectAsStateWithLifecycle()
    val historyDevices by viewModel.historyDevices.collectAsStateWithLifecycle()
    val scanSessions by viewModel.scanSessions.collectAsStateWithLifecycle()
    val scanProgress by viewModel.scanProgress.collectAsStateWithLifecycle()
    val departments by viewModel.departments.collectAsStateWithLifecycle()
    val assets by viewModel.assets.collectAsStateWithLifecycle()
    val maintenanceLogs by viewModel.allMaintenanceLogs.collectAsStateWithLifecycle()
    val cameras by viewModel.cctvCameras.collectAsStateWithLifecycle()
    val findings by viewModel.securityFindings.collectAsStateWithLifecycle()
    val edges by viewModel.topologyEdges.collectAsStateWithLifecycle()
    val reports by viewModel.reports.collectAsStateWithLifecycle()
    val toolState by viewModel.toolState.collectAsStateWithLifecycle()
    val isAuditing by viewModel.isAuditing.collectAsStateWithLifecycle()
    val isCheckingCctv by viewModel.isCheckingCctv.collectAsStateWithLifecycle()
    val backupFiles by viewModel.backupFiles.collectAsStateWithLifecycle()
    val cloudQueue by viewModel.cloudSyncQueue.collectAsStateWithLifecycle()
    val toastMessage by viewModel.toastMessage.collectAsStateWithLifecycle()

    var currentTab by remember { mutableStateOf(MainTab.DASHBOARD) }
    var subScreen by remember { mutableStateOf(SubScreen.NONE) }
    var scannerInitialQuery by remember { mutableStateOf("") }
    var hotelInitialTab by remember { mutableIntStateOf(0) }
    var toolPrefillTarget by remember { mutableStateOf("") }

    val snackbarHostState = remember { SnackbarHostState() }

    LaunchedEffect(toastMessage) {
        val msg = toastMessage ?: return@LaunchedEffect
        snackbarHostState.showSnackbar(msg)
        viewModel.clearToast()
    }

    val permissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestMultiplePermissions()
    ) { _ ->
        viewModel.refreshNetworkInfo(fetchPublicIp = false)
    }

    val requestLocationAndWifiPermissions = {
        val list = mutableListOf(
            Manifest.permission.ACCESS_FINE_LOCATION,
            Manifest.permission.ACCESS_COARSE_LOCATION,
        )
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            list.add(Manifest.permission.NEARBY_WIFI_DEVICES)
            list.add(Manifest.permission.POST_NOTIFICATIONS)
        }
        permissionLauncher.launch(list.toTypedArray())
    }

    BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
        val useRail = maxWidth >= 600.dp

        Scaffold(
            snackbarHost = { SnackbarHost(snackbarHostState) },
            contentWindowInsets = WindowInsets.safeDrawing,
            containerColor = MaterialTheme.colorScheme.background,
            bottomBar = {
                if (!useRail && subScreen == SubScreen.NONE) {
                    NavigationBar(
                        containerColor = MaterialTheme.colorScheme.surface,
                        tonalElevation = 2.dp
                    ) {
                        MainTab.entries.forEach { tab ->
                            val selected = currentTab == tab
                            NavigationBarItem(
                                selected = selected,
                                onClick = { currentTab = tab },
                                icon = {
                                    Icon(
                                        imageVector = if (selected) tab.selectedIcon else tab.unselectedIcon,
                                        contentDescription = tab.label
                                    )
                                },
                                label = { Text(tab.label, maxLines = 1, overflow = TextOverflow.Ellipsis) },
                                colors = NavigationBarItemDefaults.colors(
                                    selectedIconColor = MaterialTheme.colorScheme.primary,
                                    selectedTextColor = MaterialTheme.colorScheme.primary,
                                    indicatorColor = MaterialTheme.colorScheme.primaryContainer
                                ),
                                modifier = Modifier.testTag("nav_${tab.name.lowercase()}")
                            )
                        }
                    }
                }
            }
        ) { innerPadding ->
            Row(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(innerPadding)
            ) {
                if (useRail && subScreen == SubScreen.NONE) {
                    NavigationRail(containerColor = MaterialTheme.colorScheme.surface) {
                        MainTab.entries.forEach { tab ->
                            val selected = currentTab == tab
                            NavigationRailItem(
                                selected = selected,
                                onClick = { currentTab = tab },
                                icon = {
                                    Icon(
                                        imageVector = if (selected) tab.selectedIcon else tab.unselectedIcon,
                                        contentDescription = tab.label
                                    )
                                },
                                label = { Text(tab.label) },
                                modifier = Modifier.testTag("rail_${tab.name.lowercase()}")
                            )
                        }
                    }
                }

                Box(modifier = Modifier.weight(1f).fillMaxSize()) {
                    when (subScreen) {
                        SubScreen.SECURITY_AUDIT -> SecurityAuditScreen(
                            findings = findings,
                            isAuditing = isAuditing,
                            onRunAudit = viewModel::runSecurityAudit,
                            onExportPdf = { viewModel.generateReport("Network Security Audit", "PDF") },
                            onBack = { subScreen = SubScreen.NONE }
                        )
                        SubScreen.TOPOLOGY -> TopologyScreen(
                            liveNetwork = liveNetwork,
                            devices = devices,
                            customEdges = edges,
                            onAddEdge = viewModel::saveTopologyEdge,
                            onExportBitmap = viewModel::exportTopologyBitmap,
                            onBack = { subScreen = SubScreen.NONE }
                        )
                        SubScreen.SETTINGS -> SettingsScreen(
                            preferences = prefs,
                            backupFiles = backupFiles,
                            cloudQueue = cloudQueue,
                            onToggleDarkTheme = viewModel::toggleDarkTheme,
                            onUpdateHotelName = viewModel::updateHotelName,
                            onUpdateGeneratedBy = viewModel::updateGeneratedBy,
                            onUpdateAutoScanInterval = viewModel::updateAutoScanInterval,
                            onToggleNotifyNewDevices = viewModel::toggleNotifyNewDevices,
                            onToggleCloudBackup = viewModel::toggleCloudBackup,
                            onQueueCloudSync = viewModel::queueManualCloudSync,
                            onDeleteCloudQueueItem = viewModel::removeCloudQueueItem,
                            onUpdateScanTimeout = viewModel::updateScanTimeout,
                            onCreateOfflineBackup = viewModel::createOfflineBackup,
                            onShareBackup = viewModel::shareBackup,
                            onRestoreBackup = viewModel::restoreFromBackup,
                            onBack = { subScreen = SubScreen.NONE }
                        )
                        SubScreen.SCAN_HISTORY -> ScanHistoryScreen(
                            sessions = scanSessions,
                            selectedSession = selectedHistorySession,
                            historyDevices = historyDevices,
                            onSelectSession = viewModel::openHistorySession,
                            onClearSelectedSession = viewModel::clearSelectedHistorySession,
                            onDeleteSession = viewModel::deleteHistorySession,
                            onBack = {
                                viewModel.clearSelectedHistorySession()
                                subScreen = SubScreen.NONE
                            }
                        )
                        SubScreen.NONE -> when (currentTab) {
                            MainTab.DASHBOARD -> DashboardScreen(
                                hotelName = prefs.hotelName,
                                liveNetwork = liveNetwork,
                                devices = currentScanDevices,
                                scanSessions = scanSessions,
                                scanProgress = scanProgress,
                                onStartScan = viewModel::startNetworkScan,
                                onStopScan = viewModel::stopNetworkScan,
                                onRefreshNetwork = { viewModel.refreshNetworkInfo(fetchPublicIp = true) },
                                onRequestLocationPermission = requestLocationAndWifiPermissions,
                                onOpenScannerWithQuery = { q ->
                                    scannerInitialQuery = q
                                    currentTab = MainTab.SCANNER
                                },
                                onNavigateSecurityAudit = { subScreen = SubScreen.SECURITY_AUDIT },
                                onNavigateTopology = { subScreen = SubScreen.TOPOLOGY },
                                onNavigateCctv = {
                                    hotelInitialTab = 2
                                    currentTab = MainTab.HOTEL_IT
                                },
                                onNavigateSettings = { subScreen = SubScreen.SETTINGS },
                                onOpenScanHistory = { session ->
                                    if (session != null) {
                                        viewModel.openHistorySession(session)
                                    } else {
                                        viewModel.clearSelectedHistorySession()
                                    }
                                    subScreen = SubScreen.SCAN_HISTORY
                                }
                            )
                            MainTab.SCANNER -> ScannerScreen(
                                liveNetwork = liveNetwork,
                                devices = currentScanDevices,
                                departments = departments,
                                scanProgress = scanProgress,
                                initialQuery = scannerInitialQuery,
                                onStartScan = viewModel::startNetworkScan,
                                onStopScan = viewModel::stopNetworkScan,
                                onUpdateDevice = viewModel::updateDevice,
                                onDeleteDevice = viewModel::deleteDevice,
                                onPromoteToAsset = viewModel::promoteDeviceToAsset,
                                onPromoteToCctv = viewModel::promoteDeviceToCctv,
                                onLaunchToolForHost = { tool: NetworkToolType, target: String ->
                                    toolPrefillTarget = target
                                    viewModel.selectTool(tool)
                                    currentTab = MainTab.TOOLS
                                },
                                onOpenHistory = {
                                    viewModel.clearSelectedHistorySession()
                                    subScreen = SubScreen.SCAN_HISTORY
                                }
                            )
                            MainTab.HOTEL_IT -> HotelItScreen(
                                assets = assets,
                                departments = departments,
                                devices = devices,
                                cameras = cameras,
                                maintenanceLogs = maintenanceLogs,
                                isCheckingCctv = isCheckingCctv,
                                initialTab = hotelInitialTab,
                                onSaveAsset = viewModel::saveAsset,
                                onDeleteAsset = viewModel::deleteAsset,
                                onAddMaintenanceLog = viewModel::addMaintenanceLog,
                                onDeleteMaintenanceLog = viewModel::deleteMaintenanceLog,
                                onSaveDepartment = viewModel::saveDepartment,
                                onSaveCamera = viewModel::saveCamera,
                                onDeleteCamera = viewModel::deleteCamera,
                                onCheckAllCameras = viewModel::checkAllCamerasAvailability,
                                onExportAssetReport = { fmt -> viewModel.generateReport("Hotel IT Asset Report", fmt) },
                                onExportCctvReport = { fmt -> viewModel.generateReport("CCTV Inventory Report", fmt) }
                            )
                            MainTab.TOOLS -> ToolsScreen(
                                liveNetwork = liveNetwork,
                                toolState = toolState,
                                prefillTarget = toolPrefillTarget,
                                onSelectTool = { tool ->
                                    toolPrefillTarget = ""
                                    viewModel.selectTool(tool)
                                },
                                onRunTool = viewModel::runTool,
                                onCancelTool = viewModel::cancelTool
                            )
                            MainTab.REPORTS -> ReportsScreen(
                                hotelName = prefs.hotelName,
                                generatedBy = prefs.generatedBy,
                                reports = reports,
                                onGenerateReport = viewModel::generateReport,
                                onShareReport = viewModel::shareReport,
                                onDeleteReport = viewModel::deleteReport
                            )
                        }
                    }
                }
            }
        }
    }
}
