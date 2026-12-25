package com.example.data.repository

import com.example.data.local.AppDatabase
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
import com.example.network.DiscoveredHost
import com.example.network.LanScannerEngine
import com.example.network.LiveNetworkInfo
import com.example.network.NetworkInfoProvider
import com.example.network.ScanProgress
import com.example.network.SecurityAuditEngine
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.onEach

class NetworkRepository(
    private val database: AppDatabase,
    private val networkInfoProvider: NetworkInfoProvider,
    private val lanScannerEngine: LanScannerEngine,
    private val securityAuditEngine: SecurityAuditEngine,
) {
    val devices: Flow<List<DeviceEntity>> = database.deviceDao().observeAllDevices()
    val scanSessions: Flow<List<ScanSessionEntity>> = database.scanSessionDao().observeRecentSessions()
    val departments: Flow<List<DepartmentEntity>> = database.departmentDao().observeDepartments()
    val assets: Flow<List<HotelAssetEntity>> = database.hotelAssetDao().observeAssets()
    val allMaintenanceLogs: Flow<List<MaintenanceLogEntity>> = database.maintenanceLogDao().observeAllLogs()
    val cctvCameras: Flow<List<CctvCameraEntity>> = database.cctvDao().observeCameras()
    val securityFindings: Flow<List<SecurityFindingEntity>> = database.securityAuditDao().observeFindings()
    val topologyEdges: Flow<List<TopologyEdgeEntity>> = database.topologyDao().observeEdges()
    val reports: Flow<List<ReportEntity>> = database.reportDao().observeReports()
    val cloudSyncQueue: Flow<List<CloudSyncQueueEntity>> = database.cloudSyncDao().observeQueue()

    fun observeScanHistoryDevices(sessionId: Long): Flow<List<ScanHistoryDeviceEntity>> =
        database.scanHistoryDao().observeDevicesForSession(sessionId)

    suspend fun getHistoryDevicesSnapshot(sessionId: Long): List<ScanHistoryDeviceEntity> =
        database.scanHistoryDao().getDevicesForSessionSnapshot(sessionId)

    suspend fun getLatestCompletedSession(): ScanSessionEntity? =
        database.scanSessionDao().getLatestCompletedSession()

    fun observeDevicesBySession(sessionId: Long): Flow<List<DeviceEntity>> =
        database.deviceDao().observeDevicesBySession(sessionId)

    suspend fun getDevicesBySessionSnapshot(sessionId: Long): List<DeviceEntity> =
        database.deviceDao().getDevicesBySessionSnapshot(sessionId)

    suspend fun deleteScanSession(sessionId: Long) {
        database.scanSessionDao().deleteById(sessionId)
    }

    fun observeMaintenanceForAsset(assetId: Long): Flow<List<MaintenanceLogEntity>> =
        database.maintenanceLogDao().observeLogsForAsset(assetId)

    fun readLiveNetworkInfo(cachedPublicIp: String = "Not checked", cachedIsp: String = ""): LiveNetworkInfo =
        networkInfoProvider.readLiveNetworkInfo(cachedPublicIp, cachedIsp)

    suspend fun fetchPublicIpDetails(): Pair<String, String> = networkInfoProvider.fetchPublicIpDetails()

    /**
     * Executes a real LAN scan, stores an immutable snapshot of every discovered host in
     * scan_history_devices for this session, updates persistent device metadata profiles,
     * records a ScanSession history entry, and returns the live progress Flow.
     */
    fun performLanScan(
        timeoutMs: Int,
        concurrency: Int,
        triggerSource: String = "Manual",
        onNewDevicesFound: ((List<DeviceEntity>) -> Unit)? = null,
        onHostPersisted: ((Long, DeviceEntity) -> Unit)? = null,
    ): Flow<ScanProgress> = flow {
        val info = networkInfoProvider.readLiveNetworkInfo()
        val startTime = System.currentTimeMillis()
        val sessionId = database.scanSessionDao().insertSession(
            ScanSessionEntity(
                startedAt = startTime,
                ssid = info.ssid,
                subnetCidr = info.subnetCidr,
                gatewayIp = info.gatewayIp,
                triggerSource = triggerSource,
                status = "Running"
            )
        )

        emit(
            ScanProgress(
                isRunning = true,
                progress = 0f,
                statusMessage = "Starting LAN scan on ${info.subnetCidr}…",
                activeSessionId = sessionId,
            )
        )

        val discoveredIps = linkedSetOf<String>()
        val sessionDevices = mutableListOf<DeviceEntity>()
        val newlyDetected = mutableListOf<DeviceEntity>()

        lanScannerEngine.scanSubnet(timeoutMs = timeoutMs, concurrency = concurrency)
            .onEach { progress ->
                val host = progress.latestHost
                if (host != null && discoveredIps.add(host.ipAddress)) {
                    val saved = saveDiscoveredHost(host, sessionId)
                    sessionDevices.add(saved.first)
                    if (saved.second) {
                        newlyDetected.add(saved.first)
                    }
                    // Save immutable snapshot for Scan History
                    database.scanHistoryDao().insertDevice(
                        ScanHistoryDeviceEntity(
                            sessionId = sessionId,
                            ipAddress = saved.first.ipAddress,
                            displayName = saved.first.displayName,
                            macAddress = saved.first.macAddress,
                            hostname = saved.first.hostname,
                            vendor = saved.first.vendor,
                            category = saved.first.category,
                            department = saved.first.department,
                            isTrusted = saved.first.isTrusted,
                            isNew = saved.second,
                            isGateway = saved.first.isGateway,
                            isLocalDevice = saved.first.isLocalDevice,
                            openPorts = saved.first.openPorts,
                            responseTimeMs = saved.first.responseTimeMs,
                            discoveryMethod = saved.first.discoveryMethod,
                            detectedAt = saved.first.lastDetectedAt,
                        )
                    )
                    onHostPersisted?.invoke(sessionId, saved.first)
                }
                if (progress.completed) {
                    if (discoveredIps.isNotEmpty()) {
                        database.deviceDao().markOfflineExcept(discoveredIps.toList())
                    } else {
                        database.deviceDao().markAllOffline()
                    }
                    val allProfiles = database.deviceDao().getAllDevicesSnapshot()
                    val offlineProfilesCount = allProfiles.count { !it.isOnline }
                    val unknownInSession = sessionDevices.count { !it.isTrusted && it.category == "Unknown" }

                    database.scanSessionDao().updateSession(
                        ScanSessionEntity(
                            id = sessionId,
                            startedAt = startTime,
                            finishedAt = System.currentTimeMillis(),
                            ssid = info.ssid,
                            subnetCidr = info.subnetCidr,
                            gatewayIp = info.gatewayIp,
                            totalFound = sessionDevices.size,
                            onlineCount = sessionDevices.size,
                            offlineCount = offlineProfilesCount,
                            newDevicesCount = newlyDetected.size,
                            unknownCount = unknownInSession,
                            triggerSource = triggerSource,
                            status = "Completed"
                        )
                    )

                    if (newlyDetected.isNotEmpty()) {
                        onNewDevicesFound?.invoke(newlyDetected)
                    }
                } else if (progress.error != null) {
                    database.scanSessionDao().updateSession(
                        ScanSessionEntity(
                            id = sessionId,
                            startedAt = startTime,
                            finishedAt = System.currentTimeMillis(),
                            ssid = info.ssid,
                            subnetCidr = info.subnetCidr,
                            gatewayIp = info.gatewayIp,
                            totalFound = sessionDevices.size,
                            onlineCount = sessionDevices.size,
                            newDevicesCount = newlyDetected.size,
                            triggerSource = triggerSource,
                            status = "Failed: ${progress.error.take(60)}"
                        )
                    )
                }
            }
            .collect { emit(it.copy(activeSessionId = sessionId)) }
    }.flowOn(Dispatchers.IO)

    private suspend fun saveDiscoveredHost(host: DiscoveredHost, sessionId: Long): Pair<DeviceEntity, Boolean> {
        val existing = database.deviceDao().findByIp(host.ipAddress)
        val now = System.currentTimeMillis()
        return if (existing == null) {
            val entity = DeviceEntity(
                ipAddress = host.ipAddress,
                macAddress = host.macAddress,
                hostname = host.hostname,
                vendor = host.vendor,
                category = host.inferredCategory,
                department = when {
                    host.isGateway -> "IT Department"
                    host.inferredCategory == "CCTV Camera" || host.inferredCategory == "NVR / DVR" -> "CCTV & Security"
                    else -> ""
                },
                isTrusted = host.isLocalDevice || host.isGateway,
                isOnline = true,
                isNew = !host.isLocalDevice,
                openPorts = host.openPorts.joinToString(","),
                responseTimeMs = host.responseTimeMs,
                discoveryMethod = host.discoveryMethod,
                isGateway = host.isGateway,
                isLocalDevice = host.isLocalDevice,
                firstDetectedAt = now,
                lastDetectedAt = now,
                lastScanSessionId = sessionId,
            )
            val id = database.deviceDao().upsertDevice(entity)
            entity.copy(id = id) to (!host.isLocalDevice)
        } else {
            val updated = existing.copy(
                macAddress = host.macAddress.ifBlank { existing.macAddress },
                hostname = host.hostname.ifBlank { existing.hostname },
                vendor = host.vendor.ifBlank { existing.vendor },
                category = if (existing.category == "Unknown" && host.inferredCategory != "Unknown") {
                    host.inferredCategory
                } else existing.category,
                isOnline = true,
                isNew = false,
                openPorts = host.openPorts.joinToString(","),
                responseTimeMs = host.responseTimeMs,
                discoveryMethod = host.discoveryMethod,
                isGateway = host.isGateway || existing.isGateway,
                isLocalDevice = host.isLocalDevice || existing.isLocalDevice,
                lastDetectedAt = now,
                lastScanSessionId = sessionId,
            )
            database.deviceDao().updateDevice(updated)
            updated to false
        }
    }

    suspend fun updateDevice(device: DeviceEntity) {
        database.deviceDao().updateDevice(device)
    }

    suspend fun deleteDevice(id: Long) {
        database.deviceDao().deleteById(id)
    }

    suspend fun upsertAsset(asset: HotelAssetEntity): Long = database.hotelAssetDao().upsertAsset(asset)

    suspend fun deleteAsset(asset: HotelAssetEntity) = database.hotelAssetDao().deleteAsset(asset)

    suspend fun addMaintenanceLog(log: MaintenanceLogEntity): Long = database.maintenanceLogDao().insertLog(log)

    suspend fun deleteMaintenanceLog(log: MaintenanceLogEntity) = database.maintenanceLogDao().deleteLog(log)

    suspend fun upsertDepartment(dept: DepartmentEntity) = database.departmentDao().upsert(dept)

    suspend fun deleteDepartment(dept: DepartmentEntity) = database.departmentDao().delete(dept)

    suspend fun upsertCamera(camera: CctvCameraEntity): Long = database.cctvDao().upsertCamera(camera)

    suspend fun deleteCamera(camera: CctvCameraEntity) = database.cctvDao().deleteCamera(camera)

    suspend fun runAndPersistSecurityAudit(liveInfo: LiveNetworkInfo): List<SecurityFindingEntity> {
        val devices = database.deviceDao().getAllDevicesSnapshot()
        val findings = securityAuditEngine.runAudit(liveInfo, devices)
        database.securityAuditDao().clearFindings()
        database.securityAuditDao().insertFindings(findings)
        return findings
    }

    suspend fun upsertTopologyEdge(edge: TopologyEdgeEntity): Long = database.topologyDao().upsertEdge(edge)

    suspend fun deleteTopologyEdge(id: Long) = database.topologyDao().deleteById(id)

    suspend fun insertReport(report: ReportEntity): Long = database.reportDao().insertReport(report)

    suspend fun deleteReport(report: ReportEntity) = database.reportDao().deleteReport(report)

    suspend fun enqueueCloudSync(action: String, summary: String) {
        database.cloudSyncDao().enqueue(CloudSyncQueueEntity(action = action, summary = summary))
    }

    suspend fun deleteCloudSyncItem(id: Long) = database.cloudSyncDao().deleteById(id)

    suspend fun getDevicesSnapshot() = database.deviceDao().getAllDevicesSnapshot()
    suspend fun getSessionsSnapshot() = database.scanSessionDao().getAllSessionsSnapshot()
    suspend fun getAssetsSnapshot() = database.hotelAssetDao().getAllAssetsSnapshot()
    suspend fun getDepartmentsSnapshot() = database.departmentDao().getAllDepartmentsSnapshot()
    suspend fun getLogsSnapshot() = database.maintenanceLogDao().getAllLogsSnapshot()
    suspend fun getCamerasSnapshot() = database.cctvDao().getAllCamerasSnapshot()
    suspend fun getFindingsSnapshot() = database.securityAuditDao().getAllFindingsSnapshot()
    suspend fun getEdgesSnapshot() = database.topologyDao().getAllEdgesSnapshot()
}
