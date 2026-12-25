package com.example.data.local

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch

@Database(
    entities = [
        DeviceEntity::class,
        ScanSessionEntity::class,
        ScanHistoryDeviceEntity::class,
        DepartmentEntity::class,
        HotelAssetEntity::class,
        MaintenanceLogEntity::class,
        CctvCameraEntity::class,
        SecurityFindingEntity::class,
        TopologyEdgeEntity::class,
        ReportEntity::class,
        CloudSyncQueueEntity::class,
    ],
    version = 2,
    exportSchema = false
)
abstract class AppDatabase : RoomDatabase() {
    abstract fun deviceDao(): DeviceDao
    abstract fun scanSessionDao(): ScanSessionDao
    abstract fun scanHistoryDao(): ScanHistoryDao
    abstract fun departmentDao(): DepartmentDao
    abstract fun hotelAssetDao(): HotelAssetDao
    abstract fun maintenanceLogDao(): MaintenanceLogDao
    abstract fun cctvDao(): CctvDao
    abstract fun securityAuditDao(): SecurityAuditDao
    abstract fun topologyDao(): TopologyDao
    abstract fun reportDao(): ReportDao
    abstract fun cloudSyncDao(): CloudSyncDao

    companion object {
        @Volatile
        private var INSTANCE: AppDatabase? = null

        private val MIGRATION_1_2 = object : Migration(1, 2) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `scan_history_devices` (
                        `id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
                        `sessionId` INTEGER NOT NULL,
                        `ipAddress` TEXT NOT NULL,
                        `displayName` TEXT NOT NULL,
                        `macAddress` TEXT NOT NULL,
                        `hostname` TEXT NOT NULL,
                        `vendor` TEXT NOT NULL,
                        `category` TEXT NOT NULL,
                        `department` TEXT NOT NULL,
                        `isTrusted` INTEGER NOT NULL,
                        `isNew` INTEGER NOT NULL,
                        `isGateway` INTEGER NOT NULL,
                        `isLocalDevice` INTEGER NOT NULL,
                        `openPorts` TEXT NOT NULL,
                        `responseTimeMs` INTEGER NOT NULL,
                        `discoveryMethod` TEXT NOT NULL,
                        `detectedAt` INTEGER NOT NULL,
                        FOREIGN KEY(`sessionId`) REFERENCES `scan_sessions`(`id`) ON UPDATE NO ACTION ON DELETE CASCADE
                    )
                    """.trimIndent()
                )
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_scan_history_devices_sessionId` ON `scan_history_devices` (`sessionId`)")
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_scan_history_devices_ipAddress` ON `scan_history_devices` (`ipAddress`)")
            }
        }

        fun getInstance(context: Context): AppDatabase {
            return INSTANCE ?: synchronized(this) {
                INSTANCE ?: buildDatabase(context.applicationContext).also { INSTANCE = it }
            }
        }

        private fun buildDatabase(context: Context): AppDatabase {
            lateinit var db: AppDatabase
            db = Room.databaseBuilder(
                context,
                AppDatabase::class.java,
                "elite_network_scanner.db"
            )
                .addMigrations(MIGRATION_1_2)
                .addCallback(object : Callback() {
                    override fun onCreate(sqliteDb: SupportSQLiteDatabase) {
                        super.onCreate(sqliteDb)
                        CoroutineScope(Dispatchers.IO).launch {
                            seedDepartments(db.departmentDao())
                        }
                    }
                })
                .build()
            // Ensure default departments exist even if reopened
            CoroutineScope(Dispatchers.IO).launch {
                seedDepartments(db.departmentDao())
            }
            return db
        }

        private suspend fun seedDepartments(dao: DepartmentDao) {
            val defaults = DefaultDepartments.NAMES.map { name ->
                val desc = when (name) {
                    "Reception" -> "Main guest arrival desk, POS & check-in workstations"
                    "Front Office" -> "PMS terminals, key-card encoders, front desk printers"
                    "Back Office" -> "Operations workstations, filing printers & VoIP phones"
                    "Accounts" -> "Finance, ERP systems & secure accounting terminals"
                    "Restaurant" -> "POS terminals, order tablets & receipt printers"
                    "Kitchen" -> "KDS displays, kitchen printers & network bridges"
                    "IT Department" -> "Core switches, routers, servers, patch panels & tools"
                    "CCTV & Security" -> "NVRs, DVRs, IP security cameras & access control"
                    "Management Office" -> "Executive workstations & conferencing devices"
                    "Guest Wi-Fi" -> "Isolated guest access points & captive portal nodes"
                    "Staff Wi-Fi" -> "Internal corporate Wi-Fi access points & devices"
                    "Conference Hall" -> "AV controllers, smart TVs, projectors & event APs"
                    else -> ""
                }
                DepartmentEntity(name = name, description = desc, isDefault = true)
            }
            dao.insertAll(defaults)
        }
    }
}
