package com.example.data.local

import androidx.room.Dao
import androidx.room.Delete
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Update
import kotlinx.coroutines.flow.Flow

@Dao
interface DeviceDao {
    @Query("SELECT * FROM discovered_devices ORDER BY isOnline DESC, isGateway DESC, ipAddress ASC")
    fun observeAllDevices(): Flow<List<DeviceEntity>>

    @Query("SELECT * FROM discovered_devices ORDER BY isOnline DESC, ipAddress ASC")
    suspend fun getAllDevicesSnapshot(): List<DeviceEntity>

    @Query("SELECT * FROM discovered_devices WHERE ipAddress = :ip LIMIT 1")
    suspend fun findByIp(ip: String): DeviceEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertDevice(device: DeviceEntity): Long

    @Update
    suspend fun updateDevice(device: DeviceEntity)

    @Query("UPDATE discovered_devices SET isOnline = 0, responseTimeMs = -1 WHERE ipAddress NOT IN (:onlineIps)")
    suspend fun markOfflineExcept(onlineIps: List<String>)

    @Query("UPDATE discovered_devices SET isOnline = 0, responseTimeMs = -1")
    suspend fun markAllOffline()

    @Query("SELECT * FROM discovered_devices WHERE lastScanSessionId = :sessionId ORDER BY isGateway DESC, ipAddress ASC")
    fun observeDevicesBySession(sessionId: Long): Flow<List<DeviceEntity>>

    @Query("SELECT * FROM discovered_devices WHERE lastScanSessionId = :sessionId ORDER BY isGateway DESC, ipAddress ASC")
    suspend fun getDevicesBySessionSnapshot(sessionId: Long): List<DeviceEntity>

    @Query("DELETE FROM discovered_devices WHERE id = :id")
    suspend fun deleteById(id: Long)

    @Query("DELETE FROM discovered_devices")
    suspend fun clearAll()
}

@Dao
interface ScanSessionDao {
    @Query("SELECT * FROM scan_sessions ORDER BY startedAt DESC LIMIT 50")
    fun observeRecentSessions(): Flow<List<ScanSessionEntity>>

    @Query("SELECT * FROM scan_sessions WHERE status = 'Completed' ORDER BY startedAt DESC LIMIT 1")
    suspend fun getLatestCompletedSession(): ScanSessionEntity?

    @Query("SELECT * FROM scan_sessions ORDER BY startedAt DESC")
    suspend fun getAllSessionsSnapshot(): List<ScanSessionEntity>

    @Insert
    suspend fun insertSession(session: ScanSessionEntity): Long

    @Update
    suspend fun updateSession(session: ScanSessionEntity)

    @Query("DELETE FROM scan_sessions WHERE id = :id")
    suspend fun deleteById(id: Long)

    @Query("DELETE FROM scan_sessions")
    suspend fun clearAll()
}

@Dao
interface ScanHistoryDao {
    @Query("SELECT * FROM scan_history_devices WHERE sessionId = :sessionId ORDER BY isGateway DESC, ipAddress ASC")
    fun observeDevicesForSession(sessionId: Long): Flow<List<ScanHistoryDeviceEntity>>

    @Query("SELECT * FROM scan_history_devices WHERE sessionId = :sessionId ORDER BY isGateway DESC, ipAddress ASC")
    suspend fun getDevicesForSessionSnapshot(sessionId: Long): List<ScanHistoryDeviceEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertDevice(item: ScanHistoryDeviceEntity): Long

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertAll(items: List<ScanHistoryDeviceEntity>)

    @Query("DELETE FROM scan_history_devices WHERE sessionId = :sessionId")
    suspend fun deleteForSession(sessionId: Long)
}

@Dao
interface DepartmentDao {
    @Query("SELECT * FROM departments ORDER BY name ASC")
    fun observeDepartments(): Flow<List<DepartmentEntity>>

    @Query("SELECT * FROM departments ORDER BY name ASC")
    suspend fun getAllDepartmentsSnapshot(): List<DepartmentEntity>

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insertAll(departments: List<DepartmentEntity>)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(department: DepartmentEntity)

    @Delete
    suspend fun delete(department: DepartmentEntity)
}

@Dao
interface HotelAssetDao {
    @Query("SELECT * FROM hotel_assets ORDER BY updatedAt DESC")
    fun observeAssets(): Flow<List<HotelAssetEntity>>

    @Query("SELECT * FROM hotel_assets ORDER BY department ASC, name ASC")
    suspend fun getAllAssetsSnapshot(): List<HotelAssetEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertAsset(asset: HotelAssetEntity): Long

    @Delete
    suspend fun deleteAsset(asset: HotelAssetEntity)

    @Query("DELETE FROM hotel_assets")
    suspend fun clearAll()
}

@Dao
interface MaintenanceLogDao {
    @Query("SELECT * FROM maintenance_logs WHERE assetId = :assetId ORDER BY createdAt DESC")
    fun observeLogsForAsset(assetId: Long): Flow<List<MaintenanceLogEntity>>

    @Query("SELECT * FROM maintenance_logs ORDER BY createdAt DESC")
    fun observeAllLogs(): Flow<List<MaintenanceLogEntity>>

    @Query("SELECT * FROM maintenance_logs ORDER BY createdAt DESC")
    suspend fun getAllLogsSnapshot(): List<MaintenanceLogEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertLog(log: MaintenanceLogEntity): Long

    @Delete
    suspend fun deleteLog(log: MaintenanceLogEntity)
}

@Dao
interface CctvDao {
    @Query("SELECT * FROM cctv_cameras ORDER BY floor ASC, name ASC")
    fun observeCameras(): Flow<List<CctvCameraEntity>>

    @Query("SELECT * FROM cctv_cameras ORDER BY floor ASC, name ASC")
    suspend fun getAllCamerasSnapshot(): List<CctvCameraEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertCamera(camera: CctvCameraEntity): Long

    @Delete
    suspend fun deleteCamera(camera: CctvCameraEntity)

    @Query("DELETE FROM cctv_cameras")
    suspend fun clearAll()
}

@Dao
interface SecurityAuditDao {
    @Query("SELECT * FROM security_findings ORDER BY createdAt DESC, CASE severity WHEN 'High' THEN 0 WHEN 'Medium' THEN 1 WHEN 'Low' THEN 2 ELSE 3 END ASC")
    fun observeFindings(): Flow<List<SecurityFindingEntity>>

    @Query("SELECT * FROM security_findings ORDER BY createdAt DESC")
    suspend fun getAllFindingsSnapshot(): List<SecurityFindingEntity>

    @Insert
    suspend fun insertFindings(findings: List<SecurityFindingEntity>)

    @Query("DELETE FROM security_findings")
    suspend fun clearFindings()
}

@Dao
interface TopologyDao {
    @Query("SELECT * FROM topology_edges ORDER BY createdAt ASC")
    fun observeEdges(): Flow<List<TopologyEdgeEntity>>

    @Query("SELECT * FROM topology_edges")
    suspend fun getAllEdgesSnapshot(): List<TopologyEdgeEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertEdge(edge: TopologyEdgeEntity): Long

    @Query("DELETE FROM topology_edges WHERE id = :id")
    suspend fun deleteById(id: Long)

    @Query("DELETE FROM topology_edges")
    suspend fun clearAll()
}

@Dao
interface ReportDao {
    @Query("SELECT * FROM generated_reports ORDER BY createdAt DESC")
    fun observeReports(): Flow<List<ReportEntity>>

    @Insert
    suspend fun insertReport(report: ReportEntity): Long

    @Delete
    suspend fun deleteReport(report: ReportEntity)
}

@Dao
interface CloudSyncDao {
    @Query("SELECT * FROM cloud_sync_queue ORDER BY createdAt DESC")
    fun observeQueue(): Flow<List<CloudSyncQueueEntity>>

    @Insert
    suspend fun enqueue(item: CloudSyncQueueEntity): Long

    @Query("DELETE FROM cloud_sync_queue WHERE id = :id")
    suspend fun deleteById(id: Long)
}
