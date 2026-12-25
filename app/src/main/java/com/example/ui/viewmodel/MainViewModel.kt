package com.example.ui.viewmodel

import android.app.Application
import android.graphics.Bitmap
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.EliteScannerApp
import com.example.data.local.AppPreferences
import com.example.data.local.CctvCameraEntity
import com.example.data.local.CloudSyncQueueEntity
import com.example.data.local.DepartmentEntity
import com.example.data.local.DeviceEntity
import com.example.data.local.HotelAssetEntity
import com.example.data.local.MaintenanceLogEntity
import com.example.data.local.ReportEntity
import com.example.data.local.ScanHistoryDeviceEntity
import com.example.data.local.ScanSessionEntity
import com.example.data.local.SecurityFindingEntity
import com.example.data.local.TopologyEdgeEntity
import com.example.network.LatencyStats
import com.example.network.LiveNetworkInfo
import com.example.network.NetworkToolsEngine
import com.example.network.PortScanResult
import com.example.network.ScanProgress
import com.example.network.SpeedTestResult
import com.example.network.SubnetCalculation
import com.example.reports.ReportGenerator
import com.example.scanner.DeviceNotifier
import com.example.scanner.ScheduledScanWorker
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import org.json.JSONObject
import java.io.File
import java.net.InetAddress
import java.net.InetSocketAddress
import java.net.Socket

enum class NetworkToolType(val title: String, val subtitle: String, val category: String) {
    PING("Ping", "Test reachability & RTT", "Diagnostics"),
    PORT_SCAN("Port Scanner", "Inspect open TCP ports", "Security"),
    TRACEROUTE("Traceroute", "Map network hops", "Diagnostics"),
    DNS_LOOKUP("DNS Lookup", "Resolve domain records", "DNS"),
    REVERSE_DNS("Reverse DNS", "Lookup PTR hostname", "DNS"),
    PUBLIC_IP("Public IP", "Check WAN IP & ISP", "Network"),
    SPEED_TEST("Speed Test", "HTTPS download speed", "Performance"),
    SUBNET_CALC("Subnet Calc", "CIDR masks & ranges", "Engineering"),
    WAKE_ON_LAN("Wake-on-LAN", "Send UDP magic packet", "Management"),
    GATEWAY_INFO("Gateway Check", "Router IP & admin ports", "Network"),
    LATENCY_TEST("Latency Test", "Jitter, min/avg/max RTT", "Performance"),
    WIFI_INFO("Wi-Fi Info", "SSID, band, RSSI, speed", "Network"),
    HOSTNAME_LOOKUP("Hostname Lookup", "Forward / PTR lookup", "DNS"),
}

data class ToolUiState(
    val selectedTool: NetworkToolType = NetworkToolType.PING,
    val isRunning: Boolean = false,
    val outputText: String = "",
    val portResults: List<PortScanResult> = emptyList(),
    val subnetResult: SubnetCalculation? = null,
    val speedResult: SpeedTestResult? = null,
    val latencyStats: LatencyStats? = null,
    val error: String? = null,
)

class MainViewModel(application: Application) : AndroidViewModel(application) {
    private val container = (application as EliteScannerApp).container
    private val repository = container.repository
    private val prefsManager = container.preferencesManager
    private val toolsEngine = container.networkToolsEngine
    private val reportGenerator = container.reportGenerator

    val preferences: StateFlow<AppPreferences> = prefsManager.preferencesFlow
        .stateIn(viewModelScope, SharingStarted.Eagerly, AppPreferences())

    val devices: StateFlow<List<DeviceEntity>> = repository.devices
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val scanSessions: StateFlow<List<ScanSessionEntity>> = repository.scanSessions
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val departments: StateFlow<List<DepartmentEntity>> = repository.departments
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val assets: StateFlow<List<HotelAssetEntity>> = repository.assets
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val allMaintenanceLogs: StateFlow<List<MaintenanceLogEntity>> = repository.allMaintenanceLogs
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val cctvCameras: StateFlow<List<CctvCameraEntity>> = repository.cctvCameras
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val securityFindings: StateFlow<List<SecurityFindingEntity>> = repository.securityFindings
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val topologyEdges: StateFlow<List<TopologyEdgeEntity>> = repository.topologyEdges
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val reports: StateFlow<List<ReportEntity>> = repository.reports
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val cloudSyncQueue: StateFlow<List<CloudSyncQueueEntity>> = repository.cloudSyncQueue
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    private val _liveNetwork = MutableStateFlow(repository.readLiveNetworkInfo())
    val liveNetwork: StateFlow<LiveNetworkInfo> = _liveNetwork.asStateFlow()

    private val _scanProgress = MutableStateFlow(ScanProgress())
    val scanProgress: StateFlow<ScanProgress> = _scanProgress.asStateFlow()

    private val _toolState = MutableStateFlow(ToolUiState())
    val toolState: StateFlow<ToolUiState> = _toolState.asStateFlow()

    private val _toastMessage = MutableStateFlow<String?>(null)
    val toastMessage: StateFlow<String?> = _toastMessage.asStateFlow()

    private val _isAuditing = MutableStateFlow(false)
    val isAuditing: StateFlow<Boolean> = _isAuditing.asStateFlow()

    private val _isCheckingCctv = MutableStateFlow(false)
    val isCheckingCctv: StateFlow<Boolean> = _isCheckingCctv.asStateFlow()

    private val _backupFiles = MutableStateFlow<List<File>>(reportGenerator.listBackups())
    val backupFiles: StateFlow<List<File>> = _backupFiles.asStateFlow()

    private val _currentScanDevices = MutableStateFlow<List<DeviceEntity>>(emptyList())
    val currentScanDevices: StateFlow<List<DeviceEntity>> = _currentScanDevices.asStateFlow()

    private val _selectedHistorySession = MutableStateFlow<ScanSessionEntity?>(null)
    val selectedHistorySession: StateFlow<ScanSessionEntity?> = _selectedHistorySession.asStateFlow()

    private val _historyDevices = MutableStateFlow<List<ScanHistoryDeviceEntity>>(emptyList())
    val historyDevices: StateFlow<List<ScanHistoryDeviceEntity>> = _historyDevices.asStateFlow()

    private var scanJob: Job? = null
    private var historyJob: Job? = null
    private var toolJob: Job? = null
    private var cachedPublicIp: String = "Not checked"
    private var cachedIsp: String = ""

    init {
        refreshNetworkInfo(fetchPublicIp = true)
        loadLatestCompletedScan()
    }

    private fun loadLatestCompletedScan() {
        viewModelScope.launch(Dispatchers.IO) {
            val latest = repository.getLatestCompletedSession()
            if (latest != null) {
                val list = repository.getDevicesBySessionSnapshot(latest.id)
                _currentScanDevices.value = sortDevicesForDisplay(list)
            }
        }
    }

    private fun sortDevicesForDisplay(list: List<DeviceEntity>): List<DeviceEntity> {
        return list.sortedWith(
            compareByDescending<DeviceEntity> { it.isGateway }
                .thenByDescending { it.isLocalDevice }
                .thenBy { com.example.network.NetworkInfoProvider.ipToLong(it.ipAddress) ?: Long.MAX_VALUE }
        )
    }

    fun openHistorySession(session: ScanSessionEntity) {
        _selectedHistorySession.value = session
        historyJob?.cancel()
        historyJob = viewModelScope.launch(Dispatchers.IO) {
            repository.observeScanHistoryDevices(session.id).collect { list ->
                _historyDevices.value = list.sortedWith(
                    compareByDescending<ScanHistoryDeviceEntity> { it.isGateway }
                        .thenByDescending { it.isLocalDevice }
                        .thenBy { com.example.network.NetworkInfoProvider.ipToLong(it.ipAddress) ?: Long.MAX_VALUE }
                )
            }
        }
    }

    fun clearSelectedHistorySession() {
        historyJob?.cancel()
        historyJob = null
        _selectedHistorySession.value = null
        _historyDevices.value = emptyList()
    }

    fun deleteHistorySession(sessionId: Long) {
        viewModelScope.launch(Dispatchers.IO) {
            repository.deleteScanSession(sessionId)
            if (_selectedHistorySession.value?.id == sessionId) {
                clearSelectedHistorySession()
            }
            _toastMessage.value = "Scan history entry deleted"
        }
    }

    fun clearToast() {
        _toastMessage.value = null
    }

    fun postMessage(msg: String) {
        _toastMessage.value = msg
    }

    fun refreshNetworkInfo(fetchPublicIp: Boolean = false) {
        _liveNetwork.value = repository.readLiveNetworkInfo(cachedPublicIp, cachedIsp)
        if (fetchPublicIp) {
            viewModelScope.launch {
                val (ip, isp) = repository.fetchPublicIpDetails()
                cachedPublicIp = ip
                cachedIsp = isp
                _liveNetwork.value = repository.readLiveNetworkInfo(cachedPublicIp, cachedIsp)
            }
        }
    }

    fun startNetworkScan() {
        if (_scanProgress.value.isRunning) return
        refreshNetworkInfo(fetchPublicIp = false)
        // Immediately isolate the current scan view: previous scan devices live in Scan History only
        _currentScanDevices.value = emptyList()
        val prefs = preferences.value
        scanJob = viewModelScope.launch {
            try {
                repository.performLanScan(
                    timeoutMs = prefs.scanTimeoutMs,
                    concurrency = prefs.scanConcurrency,
                    triggerSource = "Manual",
                    onNewDevicesFound = { newOnes ->
                        if (prefs.notifyNewDevices && newOnes.isNotEmpty()) {
                            DeviceNotifier.notifyNewDevices(getApplication(), newOnes)
                        }
                    },
                    onHostPersisted = { _, device ->
                        val current = _currentScanDevices.value
                        val updated = current.filterNot { it.ipAddress == device.ipAddress } + device
                        _currentScanDevices.value = sortDevicesForDisplay(updated)
                    }
                ).collect { progress ->
                    _scanProgress.value = progress
                }
            } catch (e: kotlinx.coroutines.CancellationException) {
                _scanProgress.value = _scanProgress.value.copy(
                    isRunning = false,
                    statusMessage = "Scan stopped by user"
                )
            } catch (e: Throwable) {
                _scanProgress.value = _scanProgress.value.copy(
                    isRunning = false,
                    error = e.localizedMessage ?: "Scan failed",
                    statusMessage = "Scan failed"
                )
            }
        }
    }

    fun stopNetworkScan() {
        scanJob?.cancel()
        scanJob = null
        _scanProgress.value = _scanProgress.value.copy(
            isRunning = false,
            statusMessage = "Scan stopped"
        )
    }

    fun updateDevice(device: DeviceEntity) {
        viewModelScope.launch {
            repository.updateDevice(device)
            val current = _currentScanDevices.value
            if (current.any { it.id == device.id || it.ipAddress == device.ipAddress }) {
                _currentScanDevices.value = sortDevicesForDisplay(
                    current.map { if (it.id == device.id || it.ipAddress == device.ipAddress) device else it }
                )
            }
            _toastMessage.value = "Updated ${device.displayName}"
        }
    }

    fun deleteDevice(id: Long) {
        viewModelScope.launch {
            repository.deleteDevice(id)
            _currentScanDevices.value = _currentScanDevices.value.filterNot { it.id == id }
            _toastMessage.value = "Device removed from inventory"
        }
    }

    fun promoteDeviceToAsset(device: DeviceEntity) {
        viewModelScope.launch {
            val code = "IT-${device.ipAddress.substringAfterLast(".").padStart(3, '0')}-${System.currentTimeMillis() % 1000}"
            repository.upsertAsset(
                HotelAssetEntity(
                    assetCode = code,
                    name = device.displayName,
                    brand = device.vendor,
                    ipAddress = device.ipAddress,
                    macAddress = device.macAddress,
                    deviceType = device.category,
                    department = device.department.ifBlank { "IT Department" },
                    notes = device.notes
                )
            )
            _toastMessage.value = "Added ${device.displayName} to Hotel IT Assets"
        }
    }

    fun promoteDeviceToCctv(device: DeviceEntity) {
        viewModelScope.launch {
            repository.upsertCamera(
                CctvCameraEntity(
                    name = device.displayName,
                    ipAddress = device.ipAddress,
                    macAddress = device.macAddress,
                    deviceRole = if (device.category == "NVR / DVR") "NVR" else "IP Camera",
                    brand = device.vendor,
                    isOnline = device.isOnline,
                    lastLatencyMs = device.responseTimeMs,
                    lastOnlineAt = if (device.isOnline) System.currentTimeMillis() else 0L,
                    lastCheckedAt = System.currentTimeMillis(),
                    notes = device.notes
                )
            )
            _toastMessage.value = "Added ${device.displayName} to CCTV Inventory"
        }
    }

    // Hotel IT Assets
    fun saveAsset(asset: HotelAssetEntity) {
        viewModelScope.launch {
            repository.upsertAsset(asset.copy(updatedAt = System.currentTimeMillis()))
            if (preferences.value.cloudBackupEnabled) {
                repository.enqueueCloudSync("ASSET_CHANGE", "Updated asset ${asset.assetCode} (${asset.name})")
            }
            _toastMessage.value = "Asset ${asset.assetCode} saved"
        }
    }

    fun deleteAsset(asset: HotelAssetEntity) {
        viewModelScope.launch {
            repository.deleteAsset(asset)
            _toastMessage.value = "Deleted ${asset.name}"
        }
    }

    fun addMaintenanceLog(log: MaintenanceLogEntity) {
        viewModelScope.launch {
            repository.addMaintenanceLog(log)
            _toastMessage.value = "Maintenance log recorded"
        }
    }

    fun deleteMaintenanceLog(log: MaintenanceLogEntity) {
        viewModelScope.launch {
            repository.deleteMaintenanceLog(log)
        }
    }

    fun saveDepartment(dept: DepartmentEntity) {
        viewModelScope.launch {
            repository.upsertDepartment(dept)
            _toastMessage.value = "Department '${dept.name}' saved"
        }
    }

    // CCTV Inventory & Real Monitoring
    fun saveCamera(camera: CctvCameraEntity) {
        viewModelScope.launch {
            repository.upsertCamera(camera)
            _toastMessage.value = "Camera '${camera.name}' saved"
        }
    }

    fun deleteCamera(camera: CctvCameraEntity) {
        viewModelScope.launch {
            repository.deleteCamera(camera)
            _toastMessage.value = "Camera removed"
        }
    }

    fun checkAllCamerasAvailability() {
        if (_isCheckingCctv.value) return
        viewModelScope.launch(Dispatchers.IO) {
            _isCheckingCctv.value = true
            try {
                val cams = repository.getCamerasSnapshot()
                cams.forEach { cam ->
                    val start = System.nanoTime()
                    var online = false
                    for (port in listOf(cam.rtspPort, cam.httpPort, 443, 8000)) {
                        if (port !in 1..65535) continue
                        val ok = try {
                            Socket().use { it.connect(InetSocketAddress(cam.ipAddress, port), 500) }
                            true
                        } catch (_: Throwable) {
                            false
                        }
                        if (ok) {
                            online = true
                            break
                        }
                    }
                    if (!online) {
                        online = try {
                            InetAddress.getByName(cam.ipAddress).isReachable(600)
                        } catch (_: Throwable) {
                            false
                        }
                    }
                    val rtt = if (online) ((System.nanoTime() - start) / 1_000_000L).coerceAtLeast(1L) else -1L
                    val now = System.currentTimeMillis()
                    repository.upsertCamera(
                        cam.copy(
                            isOnline = online,
                            lastLatencyMs = rtt,
                            lastOnlineAt = if (online) now else cam.lastOnlineAt,
                            lastCheckedAt = now
                        )
                    )
                }
                _toastMessage.value = "Checked ${cams.size} CCTV device(s)"
            } finally {
                _isCheckingCctv.value = false
            }
        }
    }

    // Security Audit
    fun runSecurityAudit() {
        if (_isAuditing.value) return
        refreshNetworkInfo(fetchPublicIp = false)
        viewModelScope.launch(Dispatchers.IO) {
            _isAuditing.value = true
            try {
                val findings = repository.runAndPersistSecurityAudit(_liveNetwork.value)
                _toastMessage.value = "Audit complete: ${findings.size} finding(s) recorded"
            } finally {
                _isAuditing.value = false
            }
        }
    }

    // Topology
    fun saveTopologyEdge(source: String, target: String, linkType: String, label: String) {
        viewModelScope.launch {
            repository.upsertTopologyEdge(
                TopologyEdgeEntity(
                    sourceNodeId = source,
                    targetNodeId = target,
                    linkType = linkType,
                    label = label
                )
            )
            _toastMessage.value = "Topology link saved"
        }
    }

    fun deleteTopologyEdge(id: Long) {
        viewModelScope.launch {
            repository.deleteTopologyEdge(id)
        }
    }

    fun exportTopologyBitmap(bitmap: Bitmap) {
        viewModelScope.launch(Dispatchers.IO) {
            val prefs = preferences.value
            val report = reportGenerator.saveTopologyPng(bitmap, prefs.hotelName, prefs.generatedBy)
            repository.insertReport(report)
            _toastMessage.value = "Topology map exported to Reports (PNG)"
        }
    }

    // Network Tools Runner
    fun selectTool(tool: NetworkToolType) {
        toolJob?.cancel()
        _toolState.value = ToolUiState(selectedTool = tool)
    }

    fun cancelTool() {
        toolJob?.cancel()
        toolJob = null
        _toolState.value = _toolState.value.copy(
            isRunning = false,
            outputText = _toolState.value.outputText.ifBlank { "Stopped by user." }
        )
    }

    fun runTool(
        tool: NetworkToolType,
        target: String = "",
        secondary: String = "",
        portPreset: String = "Common",
    ) {
        toolJob?.cancel()
        toolJob = viewModelScope.launch {
            _toolState.value = ToolUiState(selectedTool = tool, isRunning = true)
            val fallbackHost = _liveNetwork.value.gatewayIp.takeIf { it != "Unavailable" } ?: "8.8.8.8"
            try {
                when (tool) {
                    NetworkToolType.PING -> {
                        val effectiveTarget = target.trim().takeIf { it.isNotBlank() && it != "Unavailable" } ?: fallbackHost
                        val out = toolsEngine.runPing(effectiveTarget, secondary.toIntOrNull() ?: 4)
                        _toolState.value = _toolState.value.copy(isRunning = false, outputText = out)
                    }
                    NetworkToolType.PORT_SCAN -> {
                        val effectiveTarget = target.trim().takeIf { it.isNotBlank() && it != "Unavailable" } ?: fallbackHost
                        val ports = when (portPreset) {
                            "CCTV" -> NetworkToolsEngine.CCTV_PORTS
                            "Custom" -> parseCustomPorts(secondary)
                            else -> NetworkToolsEngine.COMMON_PORTS
                        }
                        if (ports.isEmpty()) {
                            _toolState.value = _toolState.value.copy(isRunning = false, error = "Enter valid ports (e.g. 22,80,443 or 80-90).")
                            return@launch
                        }
                        val results = toolsEngine.scanPorts(effectiveTarget, ports)
                        val openCount = results.count { it.isOpen }
                        val closedCount = results.count { it.state == "CLOSED" }
                        val filteredCount = results.count { it.state == "FILTERED" }
                        _toolState.value = _toolState.value.copy(
                            isRunning = false,
                            portResults = results,
                            outputText = "Scanned ${results.size} port(s) on $effectiveTarget — $openCount open, $closedCount closed (RST), $filteredCount filtered."
                        )
                    }
                    NetworkToolType.TRACEROUTE -> {
                        val effectiveTarget = target.trim().takeIf { it.isNotBlank() && it != "Unavailable" } ?: "8.8.8.8"
                        val out = toolsEngine.runTraceroute(effectiveTarget, secondary.toIntOrNull() ?: 12)
                        _toolState.value = _toolState.value.copy(isRunning = false, outputText = out)
                    }
                    NetworkToolType.DNS_LOOKUP -> {
                        val out = toolsEngine.dnsLookup(target.trim().ifBlank { "google.com" })
                        _toolState.value = _toolState.value.copy(isRunning = false, outputText = out)
                    }
                    NetworkToolType.REVERSE_DNS -> {
                        val effectiveTarget = target.trim().takeIf { it.isNotBlank() && it != "Unavailable" } ?: fallbackHost
                        val out = toolsEngine.reverseDnsLookup(effectiveTarget)
                        _toolState.value = _toolState.value.copy(isRunning = false, outputText = out)
                    }
                    NetworkToolType.PUBLIC_IP -> {
                        val out = toolsEngine.checkPublicIp()
                        refreshNetworkInfo(fetchPublicIp = true)
                        _toolState.value = _toolState.value.copy(isRunning = false, outputText = out)
                    }
                    NetworkToolType.SPEED_TEST -> {
                        val res = toolsEngine.runSpeedTest()
                        _toolState.value = _toolState.value.copy(isRunning = false, speedResult = res, outputText = res.note)
                    }
                    NetworkToolType.SUBNET_CALC -> {
                        val parts = target.trim().split("/")
                        val ip = parts.firstOrNull()?.takeIf { it.isNotBlank() && it != "Unavailable" }
                            ?: _liveNetwork.value.localIp.takeIf { it != "Unavailable" }
                            ?: "192.168.1.1"
                        val prefix = parts.getOrNull(1)?.toIntOrNull() ?: secondary.toIntOrNull() ?: _liveNetwork.value.prefixLength
                        val calc = toolsEngine.calculateSubnet(ip, prefix)
                        if (calc == null) {
                            _toolState.value = _toolState.value.copy(isRunning = false, error = "Enter valid IPv4/CIDR (e.g. 192.168.1.10/24).")
                        } else {
                            _toolState.value = _toolState.value.copy(isRunning = false, subnetResult = calc)
                        }
                    }
                    NetworkToolType.WAKE_ON_LAN -> {
                        val out = toolsEngine.sendWakeOnLan(target, secondary.ifBlank { "255.255.255.255" })
                        _toolState.value = _toolState.value.copy(isRunning = false, outputText = out)
                    }
                    NetworkToolType.GATEWAY_INFO -> {
                        val out = toolsEngine.detectGatewayDetails()
                        _toolState.value = _toolState.value.copy(isRunning = false, outputText = out)
                    }
                    NetworkToolType.LATENCY_TEST -> {
                        val effectiveTarget = target.trim().takeIf { it.isNotBlank() && it != "Unavailable" } ?: fallbackHost
                        val stats = toolsEngine.runLatencyTest(effectiveTarget, secondary.toIntOrNull() ?: 8)
                        _toolState.value = _toolState.value.copy(isRunning = false, latencyStats = stats)
                    }
                    NetworkToolType.WIFI_INFO -> {
                        val out = toolsEngine.readWifiReport()
                        _toolState.value = _toolState.value.copy(isRunning = false, outputText = out)
                    }
                    NetworkToolType.HOSTNAME_LOOKUP -> {
                        val effectiveTarget = target.trim().takeIf { it.isNotBlank() && it != "Unavailable" } ?: fallbackHost
                        val out = toolsEngine.hostnameLookup(effectiveTarget)
                        _toolState.value = _toolState.value.copy(isRunning = false, outputText = out)
                    }
                }
            } catch (e: kotlinx.coroutines.CancellationException) {
                throw e
            } catch (e: Throwable) {
                _toolState.value = _toolState.value.copy(isRunning = false, error = e.localizedMessage ?: "Tool execution error")
            }
        }
    }

    private fun parseCustomPorts(input: String): List<Int> {
        val result = mutableListOf<Int>()
        input.split(",").forEach { token ->
            val t = token.trim()
            if (t.contains("-")) {
                val bounds = t.split("-").mapNotNull { it.trim().toIntOrNull() }
                if (bounds.size == 2 && bounds[0] in 1..65535 && bounds[1] in bounds[0]..65535) {
                    val end = bounds[1].coerceAtMost(bounds[0] + 64)
                    for (p in bounds[0]..end) result.add(p)
                }
            } else {
                t.toIntOrNull()?.takeIf { it in 1..65535 }?.let { result.add(it) }
            }
        }
        return result.distinct().take(128)
    }

    // Reports
    fun generateReport(reportType: String, format: String) {
        viewModelScope.launch(Dispatchers.IO) {
            try {
                val prefs = preferences.value
                val table = ReportGenerator.buildReportTable(
                    type = reportType,
                    devices = repository.getDevicesSnapshot(),
                    assets = repository.getAssetsSnapshot(),
                    cameras = repository.getCamerasSnapshot(),
                    findings = repository.getFindingsSnapshot(),
                    logs = repository.getLogsSnapshot(),
                    edges = repository.getEdgesSnapshot(),
                )
                val report = reportGenerator.generateReportFile(table, format, prefs.hotelName, prefs.generatedBy)
                repository.insertReport(report)
                _toastMessage.value = "Generated $format: ${report.reportType}"
            } catch (e: Throwable) {
                _toastMessage.value = "Export failed: ${e.localizedMessage ?: "Error"}"
            }
        }
    }

    fun shareReport(report: ReportEntity) {
        try {
            reportGenerator.shareFile(report.filePath, reportGenerator.mimeTypeForFormat(report.format))
        } catch (e: Throwable) {
            _toastMessage.value = "Could not share file: ${e.localizedMessage}"
        }
    }

    fun deleteReport(report: ReportEntity) {
        viewModelScope.launch(Dispatchers.IO) {
            File(report.filePath).delete()
            repository.deleteReport(report)
            _toastMessage.value = "Report deleted"
        }
    }

    // Offline JSON Backup & Restore
    fun createOfflineBackup() {
        viewModelScope.launch(Dispatchers.IO) {
            try {
                val file = reportGenerator.exportJsonBackup(
                    hotelName = preferences.value.hotelName,
                    devices = repository.getDevicesSnapshot(),
                    assets = repository.getAssetsSnapshot(),
                    departments = repository.getDepartmentsSnapshot(),
                    cameras = repository.getCamerasSnapshot(),
                    logs = repository.getLogsSnapshot(),
                    edges = repository.getEdgesSnapshot(),
                )
                _backupFiles.value = reportGenerator.listBackups()
                if (preferences.value.cloudBackupEnabled) {
                    repository.enqueueCloudSync("FULL_BACKUP", "Local snapshot ${file.name}")
                }
                _toastMessage.value = "Backup saved: ${file.name}"
            } catch (e: Throwable) {
                _toastMessage.value = "Backup failed: ${e.localizedMessage}"
            }
        }
    }

    fun shareBackup(file: File) {
        try {
            reportGenerator.shareFile(file.absolutePath, "application/json")
        } catch (e: Throwable) {
            _toastMessage.value = "Share failed: ${e.localizedMessage}"
        }
    }

    fun restoreFromBackup(file: File) {
        viewModelScope.launch(Dispatchers.IO) {
            try {
                val root = JSONObject(file.readText())
                root.optJSONArray("departments")?.let { arr ->
                    for (i in 0 until arr.length()) {
                        val o = arr.getJSONObject(i)
                        repository.upsertDepartment(
                            DepartmentEntity(
                                name = o.getString("name"),
                                floorRange = o.optString("floorRange"),
                                description = o.optString("description"),
                                isDefault = false
                            )
                        )
                    }
                }
                root.optJSONArray("assets")?.let { arr ->
                    for (i in 0 until arr.length()) {
                        val o = arr.getJSONObject(i)
                        repository.upsertAsset(
                            HotelAssetEntity(
                                assetCode = o.getString("assetCode"),
                                name = o.getString("name"),
                                brand = o.optString("brand"),
                                model = o.optString("model"),
                                serialNumber = o.optString("serialNumber"),
                                ipAddress = o.optString("ipAddress"),
                                macAddress = o.optString("macAddress"),
                                deviceType = o.optString("deviceType", "Unknown"),
                                department = o.optString("department", "IT Department"),
                                floor = o.optString("floor"),
                                room = o.optString("room"),
                                purchaseDate = o.optString("purchaseDate"),
                                installationDate = o.optString("installationDate"),
                                warrantyExpiry = o.optString("warrantyExpiry"),
                                vendor = o.optString("vendor"),
                                notes = o.optString("notes"),
                            )
                        )
                    }
                }
                root.optJSONArray("cameras")?.let { arr ->
                    for (i in 0 until arr.length()) {
                        val o = arr.getJSONObject(i)
                        repository.upsertCamera(
                            CctvCameraEntity(
                                name = o.getString("name"),
                                ipAddress = o.getString("ipAddress"),
                                macAddress = o.optString("macAddress"),
                                deviceRole = o.optString("deviceRole", "IP Camera"),
                                floor = o.optString("floor"),
                                location = o.optString("location"),
                                brand = o.optString("brand"),
                                rtspPort = o.optInt("rtspPort", 554),
                                httpPort = o.optInt("httpPort", 80),
                                notes = o.optString("notes"),
                            )
                        )
                    }
                }
                root.optJSONArray("edges")?.let { arr ->
                    for (i in 0 until arr.length()) {
                        val o = arr.getJSONObject(i)
                        repository.saveTopologyEdgeCompat(o)
                    }
                }
                _toastMessage.value = "Restored backup: ${file.name}"
            } catch (e: Throwable) {
                _toastMessage.value = "Restore failed: ${e.localizedMessage}"
            }
        }
    }

    private suspend fun com.example.data.repository.NetworkRepository.saveTopologyEdgeCompat(o: JSONObject) {
        upsertTopologyEdge(
            TopologyEdgeEntity(
                sourceNodeId = o.getString("sourceNodeId"),
                targetNodeId = o.getString("targetNodeId"),
                linkType = o.optString("linkType", "Manual"),
                label = o.optString("label"),
            )
        )
    }

    // Settings
    fun toggleDarkTheme(dark: Boolean) {
        viewModelScope.launch { prefsManager.setDarkTheme(dark) }
    }

    fun updateHotelName(name: String) {
        viewModelScope.launch {
            prefsManager.setHotelName(name)
            _toastMessage.value = "Hotel name updated"
        }
    }

    fun updateGeneratedBy(name: String) {
        viewModelScope.launch { prefsManager.setGeneratedBy(name) }
    }

    fun updateAutoScanInterval(minutes: Int) {
        viewModelScope.launch {
            prefsManager.setAutoScanInterval(minutes)
            ScheduledScanWorker.schedule(getApplication(), minutes)
            _toastMessage.value = if (minutes <= 0) "Scheduled scans disabled" else "Scheduled scan every ${minutes}m"
        }
    }

    fun toggleNotifyNewDevices(enabled: Boolean) {
        viewModelScope.launch { prefsManager.setNotifyNewDevices(enabled) }
    }

    fun toggleCloudBackup(enabled: Boolean) {
        viewModelScope.launch {
            prefsManager.setCloudBackupEnabled(enabled)
            if (enabled) {
                repository.enqueueCloudSync("QUEUE_INIT", "Offline queue enabled — configure Firebase/S3 backend to sync.")
            }
        }
    }

    fun queueManualCloudSync() {
        viewModelScope.launch {
            repository.enqueueCloudSync("FULL_BACKUP", "Queued snapshot awaiting optional cloud endpoint link")
            _toastMessage.value = "Added to offline sync queue (configure cloud backend to upload)"
        }
    }

    fun removeCloudQueueItem(item: CloudSyncQueueEntity) {
        viewModelScope.launch { repository.deleteCloudSyncItem(item.id) }
    }

    fun updateScanTimeout(ms: Int) {
        viewModelScope.launch { prefsManager.setScanTimeoutMs(ms) }
    }
}
