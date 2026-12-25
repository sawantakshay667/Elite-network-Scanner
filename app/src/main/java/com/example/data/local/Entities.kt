package com.example.data.local

import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.PrimaryKey

object DeviceCategories {
    val ALL = listOf(
        "Android Phone",
        "iPhone",
        "Laptop",
        "Desktop",
        "Printer",
        "CCTV Camera",
        "NVR / DVR",
        "Router",
        "Network Switch",
        "Wi-Fi Access Point",
        "Smart TV",
        "Server",
        "IoT Device",
        "Unknown"
    )
}

object DefaultDepartments {
    val NAMES = listOf(
        "Reception",
        "Front Office",
        "Back Office",
        "Accounts",
        "Restaurant",
        "Kitchen",
        "IT Department",
        "CCTV & Security",
        "Management Office",
        "Guest Wi-Fi",
        "Staff Wi-Fi",
        "Conference Hall"
    )
}

@Entity(
    tableName = "discovered_devices",
    indices = [Index(value = ["ipAddress"], unique = true)]
)
data class DeviceEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val ipAddress: String,
    val macAddress: String = "",
    val hostname: String = "",
    val vendor: String = "",
    val customName: String = "",
    val category: String = "Unknown",
    val department: String = "",
    val notes: String = "",
    val isTrusted: Boolean = false,
    val isOnline: Boolean = true,
    val isNew: Boolean = true,
    val openPorts: String = "", // comma-separated integers e.g. "22,80,443"
    val responseTimeMs: Long = -1L,
    val discoveryMethod: String = "",
    val isGateway: Boolean = false,
    val isLocalDevice: Boolean = false,
    val firstDetectedAt: Long = System.currentTimeMillis(),
    val lastDetectedAt: Long = System.currentTimeMillis(),
    val lastScanSessionId: Long = 0,
) {
    val displayName: String
        get() = when {
            customName.isNotBlank() -> customName
            hostname.isNotBlank() -> hostname
            isGateway -> "Default Gateway"
            isLocalDevice -> "This Android Device"
            vendor.isNotBlank() && vendor != "Unknown" -> "$vendor Device"
            else -> ipAddress
        }
}

@Entity(tableName = "scan_sessions")
data class ScanSessionEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val startedAt: Long,
    val finishedAt: Long = 0,
    val ssid: String = "",
    val subnetCidr: String = "",
    val gatewayIp: String = "",
    val totalFound: Int = 0,
    val onlineCount: Int = 0,
    val offlineCount: Int = 0,
    val newDevicesCount: Int = 0,
    val unknownCount: Int = 0,
    val triggerSource: String = "Manual", // Manual or Scheduled
    val status: String = "Completed",
)

@Entity(
    tableName = "scan_history_devices",
    foreignKeys = [
        ForeignKey(
            entity = ScanSessionEntity::class,
            parentColumns = ["id"],
            childColumns = ["sessionId"],
            onDelete = ForeignKey.CASCADE
        )
    ],
    indices = [Index("sessionId"), Index("ipAddress")]
)
data class ScanHistoryDeviceEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val sessionId: Long,
    val ipAddress: String,
    val displayName: String,
    val macAddress: String = "",
    val hostname: String = "",
    val vendor: String = "",
    val category: String = "Unknown",
    val department: String = "",
    val isTrusted: Boolean = false,
    val isNew: Boolean = false,
    val isGateway: Boolean = false,
    val isLocalDevice: Boolean = false,
    val openPorts: String = "",
    val responseTimeMs: Long = -1L,
    val discoveryMethod: String = "",
    val detectedAt: Long = System.currentTimeMillis(),
)

@Entity(tableName = "departments")
data class DepartmentEntity(
    @PrimaryKey val name: String,
    val floorRange: String = "",
    val description: String = "",
    val isDefault: Boolean = true,
    val createdAt: Long = System.currentTimeMillis(),
)

@Entity(
    tableName = "hotel_assets",
    indices = [Index(value = ["assetCode"], unique = true)]
)
data class HotelAssetEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val assetCode: String,
    val name: String,
    val brand: String = "",
    val model: String = "",
    val serialNumber: String = "",
    val ipAddress: String = "",
    val macAddress: String = "",
    val deviceType: String = "Unknown",
    val department: String = "IT Department",
    val floor: String = "",
    val room: String = "",
    val purchaseDate: String = "",
    val installationDate: String = "",
    val warrantyExpiry: String = "",
    val vendor: String = "",
    val notes: String = "",
    val updatedAt: Long = System.currentTimeMillis(),
)

@Entity(
    tableName = "maintenance_logs",
    foreignKeys = [
        ForeignKey(
            entity = HotelAssetEntity::class,
            parentColumns = ["id"],
            childColumns = ["assetId"],
            onDelete = ForeignKey.CASCADE
        )
    ],
    indices = [Index("assetId")]
)
data class MaintenanceLogEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val assetId: Long,
    val date: String,
    val technician: String = "",
    val summary: String,
    val cost: String = "",
    val createdAt: Long = System.currentTimeMillis(),
)

@Entity(
    tableName = "cctv_cameras",
    indices = [Index(value = ["ipAddress"])]
)
data class CctvCameraEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val name: String,
    val ipAddress: String,
    val macAddress: String = "",
    val deviceRole: String = "IP Camera", // IP Camera, NVR, DVR
    val floor: String = "",
    val location: String = "",
    val brand: String = "",
    val rtspPort: Int = 554,
    val httpPort: Int = 80,
    val isOnline: Boolean = false,
    val lastLatencyMs: Long = -1L,
    val lastOnlineAt: Long = 0L,
    val lastCheckedAt: Long = 0L,
    val notes: String = "",
)

@Entity(tableName = "security_findings")
data class SecurityFindingEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val auditRunId: Long,
    val severity: String, // High, Medium, Low, Info
    val category: String,
    val title: String,
    val evidence: String,
    val affectedTarget: String,
    val recommendation: String,
    val createdAt: Long = System.currentTimeMillis(),
)

@Entity(tableName = "topology_edges")
data class TopologyEdgeEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val sourceNodeId: String, // e.g. "INTERNET", "ROUTER", "SWITCH_CORE", "AP_MAIN", or "DEV:<ip>"
    val targetNodeId: String,
    val linkType: String = "Inferred", // Verified, Manual, Inferred
    val label: String = "",
    val createdAt: Long = System.currentTimeMillis(),
)

@Entity(tableName = "generated_reports")
data class ReportEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val reportType: String,
    val title: String,
    val format: String, // PDF, CSV, XLSX, PNG, JSON
    val filePath: String,
    val fileSizeBytes: Long,
    val generatedBy: String,
    val hotelName: String,
    val createdAt: Long = System.currentTimeMillis(),
)

@Entity(tableName = "cloud_sync_queue")
data class CloudSyncQueueEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val action: String, // FULL_BACKUP, ASSET_CHANGE, DEVICE_CHANGE
    val summary: String,
    val status: String = "Queued", // Queued, Synced, Failed
    val createdAt: Long = System.currentTimeMillis(),
    val updatedAt: Long = System.currentTimeMillis(),
)
