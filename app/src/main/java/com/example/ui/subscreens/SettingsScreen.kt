package com.example.ui.subscreens

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material.icons.outlined.Backup
import androidx.compose.material.icons.outlined.CloudUpload
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material.icons.outlined.Restore
import androidx.compose.material.icons.outlined.Share
import androidx.compose.material3.Button
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.data.local.AppPreferences
import com.example.data.local.CloudSyncQueueEntity
import com.example.ui.components.NoticeBanner
import com.example.ui.components.SectionHeader
import com.example.ui.components.formatTimestamp
import com.example.ui.theme.LocalSemanticColors
import java.io.File

@Composable
fun SettingsScreen(
    preferences: AppPreferences,
    backupFiles: List<File>,
    cloudQueue: List<CloudSyncQueueEntity>,
    onToggleDarkTheme: (Boolean) -> Unit,
    onUpdateHotelName: (String) -> Unit,
    onUpdateGeneratedBy: (String) -> Unit,
    onUpdateAutoScanInterval: (Int) -> Unit,
    onToggleNotifyNewDevices: (Boolean) -> Unit,
    onToggleCloudBackup: (Boolean) -> Unit,
    onQueueCloudSync: () -> Unit,
    onDeleteCloudQueueItem: (CloudSyncQueueEntity) -> Unit,
    onUpdateScanTimeout: (Int) -> Unit,
    onCreateOfflineBackup: () -> Unit,
    onShareBackup: (File) -> Unit,
    onRestoreBackup: (File) -> Unit,
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
) {
    BackHandler(onBack = onBack)
    val semantic = LocalSemanticColors.current
    var hotelName by remember(preferences.hotelName) { mutableStateOf(preferences.hotelName) }
    var generatedBy by remember(preferences.generatedBy) { mutableStateOf(preferences.generatedBy) }

    Column(
        modifier = modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 8.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            IconButton(onClick = onBack) {
                Icon(Icons.AutoMirrored.Outlined.ArrowBack, contentDescription = "Back")
            }
            Column(modifier = Modifier.weight(1f)) {
                Text("Settings & Backup", style = MaterialTheme.typography.titleLarge)
                Text("Offline Room DB, schedule & optional cloud", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }

        LazyColumn(
            modifier = Modifier.weight(1f),
            contentPadding = PaddingValues(horizontal = 16.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            // Appearance & Report Identity
            item {
                Surface(
                    shape = RoundedCornerShape(16.dp),
                    color = MaterialTheme.colorScheme.surfaceContainer,
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.65f)),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        Text("Appearance & Report Branding", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column {
                                Text("Dark Navy NOC Mode", style = MaterialTheme.typography.titleSmall)
                                Text("Disable for Light Mode", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                            Switch(checked = preferences.darkTheme, onCheckedChange = onToggleDarkTheme)
                        }
                        HorizontalDivider(color = MaterialTheme.colorScheme.outline.copy(alpha = 0.35f))
                        OutlinedTextField(hotelName, { hotelName = it }, label = { Text("Hotel / Property Name") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                        OutlinedTextField(generatedBy, { generatedBy = it }, label = { Text("Report Author / Admin") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                        Button(
                            onClick = {
                                onUpdateHotelName(hotelName)
                                onUpdateGeneratedBy(generatedBy)
                            },
                            modifier = Modifier.fillMaxWidth()
                        ) { Text("Save Property Details") }
                    }
                }
            }

            // Scheduled Scans & Alerts
            item {
                Surface(
                    shape = RoundedCornerShape(16.dp),
                    color = MaterialTheme.colorScheme.surfaceContainer,
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.65f)),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        Text("Scheduled Scanning (WorkManager)", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                        Row(
                            modifier = Modifier.horizontalScroll(rememberScrollState()),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            listOf(0 to "Off", 15 to "15m", 60 to "1h", 360 to "6h", 1440 to "24h").forEach { (mins, label) ->
                                FilterChip(
                                    selected = preferences.autoScanIntervalMinutes == mins,
                                    onClick = { onUpdateAutoScanInterval(mins) },
                                    label = { Text(label) }
                                )
                            }
                        }
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text("Notify on New / Unknown Devices", style = MaterialTheme.typography.titleSmall)
                                Text("Uses Android notification channel", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                            Switch(checked = preferences.notifyNewDevices, onCheckedChange = onToggleNotifyNewDevices)
                        }
                        Text("Probe Timeout: ${preferences.scanTimeoutMs} ms", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            listOf(200, 350, 600, 1000).forEach { ms ->
                                FilterChip(
                                    selected = preferences.scanTimeoutMs == ms,
                                    onClick = { onUpdateScanTimeout(ms) },
                                    label = { Text("${ms}ms") }
                                )
                            }
                        }
                    }
                }
            }

            // Offline Database Backup & Restore
            item {
                Surface(
                    shape = RoundedCornerShape(16.dp),
                    color = MaterialTheme.colorScheme.surfaceContainer,
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.65f)),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        Text("Offline Room Database Backup", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                        Text(
                            "Core network scanning, IT assets, CCTV inventory, audits, and reports run 100% offline with zero login required.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Button(onClick = onCreateOfflineBackup, modifier = Modifier.fillMaxWidth()) {
                            Icon(Icons.Outlined.Backup, contentDescription = null)
                            Spacer(modifier = Modifier.width(8.dp))
                            Text("Create Local JSON Backup")
                        }
                    }
                }
            }

            if (backupFiles.isNotEmpty()) {
                item { SectionHeader(title = "Local Snapshots (${backupFiles.size})") }
                items(backupFiles, key = { it.absolutePath }) { file ->
                    Surface(
                        shape = RoundedCornerShape(14.dp),
                        color = MaterialTheme.colorScheme.surfaceContainer,
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.5f)),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Row(
                            modifier = Modifier.padding(12.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(file.name, style = MaterialTheme.typography.titleSmall)
                                Text(
                                    "${formatTimestamp(file.lastModified())} • ${(file.length() / 1024).coerceAtLeast(1)} KB",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                            IconButton(onClick = { onRestoreBackup(file) }) {
                                Icon(Icons.Outlined.Restore, contentDescription = "Restore backup", tint = semantic.online)
                            }
                            IconButton(onClick = { onShareBackup(file) }) {
                                Icon(Icons.Outlined.Share, contentDescription = "Share backup", tint = MaterialTheme.colorScheme.primary)
                            }
                        }
                    }
                }
            }

            // Optional Cloud Backup Queue
            item {
                Surface(
                    shape = RoundedCornerShape(16.dp),
                    color = MaterialTheme.colorScheme.surfaceContainer,
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.65f)),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text("Optional Cloud Backup Queue", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                                Text("Queues offline changes for future sync", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                            Switch(checked = preferences.cloudBackupEnabled, onCheckedChange = onToggleCloudBackup)
                        }
                        NoticeBanner(
                            text = "Cloud sync is optional and not linked to a remote project yet. You can still queue snapshots offline and link Firebase/S3 later using your own credentials.",
                            accentColor = semantic.info,
                            backgroundColor = semantic.infoBg
                        )
                        if (preferences.cloudBackupEnabled) {
                            OutlinedButton(onClick = onQueueCloudSync, modifier = Modifier.fillMaxWidth()) {
                                Icon(Icons.Outlined.CloudUpload, contentDescription = null)
                                Spacer(modifier = Modifier.width(8.dp))
                                Text("Queue Snapshot for Cloud Sync")
                            }
                        }
                    }
                }
            }

            items(cloudQueue, key = { it.id }) { item ->
                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = MaterialTheme.colorScheme.surfaceContainer,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(modifier = Modifier.padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text("${item.action} • ${item.status}", style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary)
                            Text(item.summary, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                        IconButton(onClick = { onDeleteCloudQueueItem(item) }) {
                            Icon(Icons.Outlined.DeleteOutline, contentDescription = "Remove queue item", tint = MaterialTheme.colorScheme.error)
                        }
                    }
                }
            }

            // Android Platform Limitations Documentation
            item {
                Surface(
                    shape = RoundedCornerShape(16.dp),
                    color = MaterialTheme.colorScheme.surfaceContainer,
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.6f)),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Text("Android Platform Limitations", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
                        Text("• Android 10+ blocks /proc/net/arp MAC reading for regular apps. TCP probes, reachability, and reverse DNS are used instead.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        Text("• Android 8.1+ requires Fine Location permission and GPS toggle to read Wi-Fi SSID/BSSID.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        Text("• Raw ICMP sockets require root; ping/traceroute use /system/bin/ping with TCP RTT fallback.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        Text("• Background scans via WorkManager enforce a minimum 15-minute Android interval and Doze constraints.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
            }

            item { Spacer(modifier = Modifier.height(16.dp)) }
        }
    }
}
