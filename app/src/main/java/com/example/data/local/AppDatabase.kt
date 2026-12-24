package com.example.data.local

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.sqlite.db.SupportSQLiteDatabase
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch

@Database(
    entities = [
        DeviceEntity::class,
        ScanSessionEntity::class,
        DepartmentEntity::class,
        HotelAssetEntity::class,
        MaintenanceLogEntity::class,
        CctvCameraEntity::class,
        SecurityFindingEntity::class,
        TopologyEdgeEntity::class,
        ReportEntity::class,
        CloudSyncQueueEntity::class,
    ],
    version = 1,
    exportSchema = false
)
abstract class AppDatabase : RoomDatabase() {
    abstract fun deviceDao(): DeviceDao
    abstract fun scanSessionDao(): ScanSessionDao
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
