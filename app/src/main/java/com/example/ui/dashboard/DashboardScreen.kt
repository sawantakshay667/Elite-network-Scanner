package com.example.ui.dashboard

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.AccountTree
import androidx.compose.material.icons.outlined.CloudOff
import androidx.compose.material.icons.outlined.Devices
import androidx.compose.material.icons.outlined.HelpOutline
import androidx.compose.material.icons.outlined.History
import androidx.compose.material.icons.outlined.LocationOn
import androidx.compose.material.icons.outlined.PlayArrow
import androidx.compose.material.icons.outlined.Public
import androidx.compose.material.icons.outlined.Radar
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material.icons.outlined.Shield
import androidx.compose.material.icons.outlined.SignalWifiOff
import androidx.compose.material.icons.outlined.Stop
import androidx.compose.material.icons.outlined.Videocam
import androidx.compose.material.icons.outlined.Wifi
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.data.local.DeviceEntity
import com.example.data.local.ScanSessionEntity
import com.example.network.LiveNetworkInfo
import com.example.network.ScanProgress
import com.example.ui.components.KpiCard
import com.example.ui.components.NoticeBanner
import com.example.ui.components.RadarSweepGraphic
import com.example.ui.components.SectionHeader
import com.example.ui.components.StatusPill
import com.example.ui.components.TelemetryKeyValue
import com.example.ui.components.formatTimestamp
import com.example.ui.theme.LocalSemanticColors

@Composable
fun DashboardScreen(
    hotelName: String,
    liveNetwork: LiveNetworkInfo,
    devices: List<DeviceEntity>,
    scanSessions: List<ScanSessionEntity>,
    scanProgress: ScanProgress,
    onStartScan: () -> Unit,
    onStopScan: () -> Unit,
    onRefreshNetwork: () -> Unit,
    onRequestLocationPermission: () -> Unit,
    onOpenScannerWithQuery: (String) -> Unit,
    onNavigateSecurityAudit: () -> Unit,
    onNavigateTopology: () -> Unit,
    onNavigateCctv: () -> Unit,
    onNavigateSettings: () -> Unit,
    onOpenScanHistory: (ScanSessionEntity?) -> Unit,
    modifier: Modifier = Modifier,
) {
    val semantic = LocalSemanticColors.current
    var searchQuery by remember { mutableStateOf("") }

    val totalDevices = devices.size
    val onlineDevices = devices.count { it.isOnline }
    val offlineDevices = devices.count { !it.isOnline }
    val unknownDevices = devices.count { it.isOnline && !it.isTrusted && it.category == "Unknown" }
    val lastScan = scanSessions.firstOrNull { it.status == "Completed" }

    LazyColumn(
        modifier = modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background),
        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 14.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        // Top Brand Bar
        item {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = hotelName.uppercase(),
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.primary,
                        fontWeight = FontWeight.Bold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        text = "Elite Network Scanner",
                        style = MaterialTheme.typography.headlineMedium,
                        color = MaterialTheme.colorScheme.onBackground,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                Row(verticalAlignment = Alignment.CenterVertically) {
                    IconButton(
                        onClick = onRefreshNetwork,
                        modifier = Modifier.testTag("refresh_network_button")
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.Refresh,
                            contentDescription = "Refresh network",
                            tint = MaterialTheme.colorScheme.onSurface
                        )
                    }
                    IconButton(
                        onClick = onNavigateSettings,
                        modifier = Modifier.testTag("open_settings_button")
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.Settings,
                            contentDescription = "Settings and backup",
                            tint = MaterialTheme.colorScheme.onSurface
                        )
                    }
                }
            }
        }

        // Hero NOC Network Status Banner with generated artwork
        item {
            Surface(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(22.dp),
                color = MaterialTheme.colorScheme.surfaceContainer,
                border = BorderStroke(
                    1.dp,
                    if (liveNetwork.isConnected) MaterialTheme.colorScheme.primary.copy(alpha = 0.35f)
                    else semantic.offline.copy(alpha = 0.35f)
                )
            ) {
                Box(modifier = Modifier.fillMaxWidth()) {
                    if (semantic.isDark) {
                        Image(
                            painter = painterResource(id = R.drawable.noc_hero_bg),
                            contentDescription = null,
                            contentScale = ContentScale.Crop,
                            alpha = 0.65f,
                            modifier = Modifier.matchParentSize()
                        )
                    }
                    Box(
                        modifier = Modifier
                            .matchParentSize()
                            .background(
                                Brush.verticalGradient(
                                    colors = if (semantic.isDark) listOf(
                                        Color(0x6607111F),
                                        Color(0xCC0A182B)
                                    ) else listOf(
                                        MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.45f),
                                        MaterialTheme.colorScheme.surface
                                    )
                                )
                            )
                    )

                    Column(modifier = Modifier.padding(18.dp)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                StatusPill(
                                    label = when {
                                        !liveNetwork.isConnected -> "OFFLINE"
                                        liveNetwork.hasInternet -> "CONNECTED • INTERNET OK"
                                        else -> "LAN ONLY • NO INTERNET"
                                    },
                                    color = when {
                                        !liveNetwork.isConnected -> semantic.offline
                                        liveNetwork.hasInternet -> semantic.online
                                        else -> semantic.warning
                                    },
                                    backgroundColor = when {
                                        !liveNetwork.isConnected -> semantic.offlineBg
                                        liveNetwork.hasInternet -> semantic.onlineBg
                                        else -> semantic.warningBg
                                    }
                                )
                                Spacer(modifier = Modifier.height(10.dp))
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Icon(
                                        imageVector = if (liveNetwork.isConnected) Icons.Outlined.Wifi else Icons.Outlined.SignalWifiOff,
                                        contentDescription = null,
                                        tint = MaterialTheme.colorScheme.primary,
                                        modifier = Modifier.size(22.dp)
                                    )
                                    Spacer(modifier = Modifier.width(8.dp))
                                    Text(
                                        text = liveNetwork.ssid,
                                        style = MaterialTheme.typography.titleLarge,
                                        color = MaterialTheme.colorScheme.onSurface,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                                Spacer(modifier = Modifier.height(4.dp))
                                Text(
                                    text = buildString {
                                        append(liveNetwork.transportType)
                                        if (liveNetwork.frequencyBand.isNotBlank()) append(" • ${liveNetwork.frequencyBand}")
                                        liveNetwork.linkSpeedMbps?.let { append(" • ${it} Mbps") }
                                        liveNetwork.signalPercent?.let { append(" • ${it}%") }
                                    },
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                            Spacer(modifier = Modifier.width(8.dp))
                            RadarSweepGraphic(
                                isScanning = scanProgress.isRunning,
                                sizeDp = 76.dp
                            )
                        }

                        Spacer(modifier = Modifier.height(14.dp))

                        // Prominent START / STOP NETWORK SCAN button
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Button(
                                onClick = if (scanProgress.isRunning) onStopScan else onStartScan,
                                shape = RoundedCornerShape(14.dp),
                                colors = ButtonDefaults.buttonColors(
                                    containerColor = if (scanProgress.isRunning) semantic.offline else MaterialTheme.colorScheme.primary,
                                    contentColor = if (scanProgress.isRunning) Color.White else MaterialTheme.colorScheme.onPrimary
                                ),
                                modifier = Modifier
                                    .weight(1f)
                                    .height(50.dp)
                                    .testTag(if (scanProgress.isRunning) "stop_scan_button" else "start_scan_button")
                            ) {
                                Icon(
                                    imageVector = if (scanProgress.isRunning) Icons.Outlined.Stop else Icons.Outlined.PlayArrow,
                                    contentDescription = null,
                                    modifier = Modifier.size(20.dp)
                                )
                                Spacer(modifier = Modifier.width(8.dp))
                                Text(
                                    text = if (scanProgress.isRunning) "STOP SCAN" else "START NETWORK SCAN",
                                    style = MaterialTheme.typography.labelLarge,
                                    fontWeight = FontWeight.Bold
                                )
                            }
                        }

                        AnimatedVisibility(visible = scanProgress.isRunning || scanProgress.completed || scanProgress.error != null) {
                            Column(modifier = Modifier.padding(top = 12.dp)) {
                                if (scanProgress.isRunning) {
                                    LinearProgressIndicator(
                                        progress = { scanProgress.progress.coerceIn(0f, 1f) },
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .height(6.dp)
                                            .clip(RoundedCornerShape(4.dp)),
                                        color = MaterialTheme.colorScheme.primary,
                                        trackColor = MaterialTheme.colorScheme.surfaceVariant
                                    )
                                    Spacer(modifier = Modifier.height(6.dp))
                                }
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween
                                ) {
                                    Text(
                                        text = scanProgress.error ?: scanProgress.statusMessage,
                                        style = MaterialTheme.typography.bodySmall,
                                        color = if (scanProgress.error != null) semantic.offline else MaterialTheme.colorScheme.onSurfaceVariant,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                        modifier = Modifier.weight(1f)
                                    )
                                    if (scanProgress.totalHosts > 0) {
                                        Spacer(modifier = Modifier.width(8.dp))
                                        Text(
                                            text = "${(scanProgress.progress * 100).toInt()}%",
                                            style = MaterialTheme.typography.labelMedium,
                                            color = MaterialTheme.colorScheme.primary
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }

        // Permission guidance banner if SSID is restricted
        if (liveNetwork.transportType == "Wi-Fi" && !liveNetwork.locationPermissionGranted) {
            item {
                NoticeBanner(
                    text = "Grant Location permission so Android allows reading the connected Wi-Fi SSID and BSSID.",
                    accentColor = semantic.warning,
                    backgroundColor = semantic.warningBg,
                    actionLabel = "Grant",
                    onAction = onRequestLocationPermission
                )
            }
        }

        // Quick Device Search
        item {
            OutlinedTextField(
                value = searchQuery,
                onValueChange = { searchQuery = it },
                placeholder = { Text("Search discovered IP, hostname, vendor…") },
                leadingIcon = { Icon(Icons.Outlined.Search, contentDescription = null) },
                trailingIcon = {
                    if (searchQuery.isNotBlank()) {
                        IconButton(onClick = { onOpenScannerWithQuery(searchQuery) }) {
                            Icon(Icons.Outlined.Radar, contentDescription = "Search in Scanner")
                        }
                    }
                },
                singleLine = true,
                shape = RoundedCornerShape(14.dp),
                colors = OutlinedTextFieldDefaults.colors(
                    focusedBorderColor = MaterialTheme.colorScheme.primary,
                    unfocusedBorderColor = MaterialTheme.colorScheme.outline,
                    focusedContainerColor = MaterialTheme.colorScheme.surfaceContainer,
                    unfocusedContainerColor = MaterialTheme.colorScheme.surfaceContainer,
                ),
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("dashboard_search_input")
            )
        }

        // 4 KPI Device Cards
        item {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    KpiCard(
                        title = "TOTAL DEVICES",
                        value = "$totalDevices",
                        subtitle = if (lastScan != null) "Last: ${formatTimestamp(lastScan.finishedAt)}" else "Run first scan",
                        accentColor = semantic.accentCyan,
                        icon = Icons.Outlined.Devices,
                        modifier = Modifier.weight(1f),
                        onClick = { onOpenScannerWithQuery("") }
                    )
                    KpiCard(
                        title = "ONLINE NOW",
                        value = "$onlineDevices",
                        subtitle = if (totalDevices > 0) "${(onlineDevices * 100 / totalDevices)}% active" else "Active hosts",
                        accentColor = semantic.online,
                        icon = Icons.Outlined.Wifi,
                        modifier = Modifier.weight(1f),
                        onClick = { onOpenScannerWithQuery("") }
                    )
                }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    KpiCard(
                        title = "OFFLINE",
                        value = "$offlineDevices",
                        subtitle = "Previously seen",
                        accentColor = semantic.offline,
                        icon = Icons.Outlined.CloudOff,
                        modifier = Modifier.weight(1f),
                        onClick = { onOpenScannerWithQuery("") }
                    )
                    KpiCard(
                        title = "UNKNOWN",
                        value = "$unknownDevices",
                        subtitle = if (unknownDevices > 0) "Needs review" else "All classified",
                        accentColor = semantic.warning,
                        icon = Icons.Outlined.HelpOutline,
                        modifier = Modifier.weight(1f),
                        onClick = { onOpenScannerWithQuery("") }
                    )
                }
            }
        }

        // Live Network Telemetry Grid
        item {
            Surface(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(18.dp),
                color = MaterialTheme.colorScheme.surfaceContainer,
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.7f))
            ) {
                Column(modifier = Modifier.padding(16.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = "Live Network Telemetry",
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.SemiBold,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                        Icon(
                            imageVector = Icons.Outlined.Public,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(18.dp)
                        )
                    }
                    Spacer(modifier = Modifier.height(12.dp))
                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        TelemetryKeyValue("LOCAL IP", liveNetwork.localIp, modifier = Modifier.weight(1f))
                        TelemetryKeyValue("PUBLIC IP", liveNetwork.publicIp, modifier = Modifier.weight(1f))
                    }
                    HorizontalDivider(
                        modifier = Modifier.padding(vertical = 10.dp),
                        color = MaterialTheme.colorScheme.outline.copy(alpha = 0.4f)
                    )
                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        TelemetryKeyValue("GATEWAY IP", liveNetwork.gatewayIp, modifier = Modifier.weight(1f))
                        TelemetryKeyValue("SUBNET MASK", liveNetwork.subnetMask, modifier = Modifier.weight(1f))
                    }
                    HorizontalDivider(
                        modifier = Modifier.padding(vertical = 10.dp),
                        color = MaterialTheme.colorScheme.outline.copy(alpha = 0.4f)
                    )
                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        TelemetryKeyValue("CIDR RANGE", liveNetwork.subnetCidr, modifier = Modifier.weight(1f))
                        TelemetryKeyValue("PRIMARY DNS", liveNetwork.primaryDns, modifier = Modifier.weight(1f))
                    }
                    if (liveNetwork.publicIspInfo.isNotBlank()) {
                        Spacer(modifier = Modifier.height(10.dp))
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(
                                imageVector = Icons.Outlined.LocationOn,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.size(14.dp)
                            )
                            Spacer(modifier = Modifier.width(4.dp))
                            Text(
                                text = liveNetwork.publicIspInfo,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                }
            }
        }

        // Quick Module Cards (Security Audit, Topology, CCTV, Settings)
        item {
            SectionHeader(title = "Enterprise Modules")
            Spacer(modifier = Modifier.height(4.dp))
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    QuickModuleTile(
                        title = "Security Audit",
                        subtitle = "Ports, DNS & unknown check",
                        icon = Icons.Outlined.Shield,
                        accent = semantic.warning,
                        modifier = Modifier.weight(1f).testTag("module_security_audit"),
                        onClick = onNavigateSecurityAudit
                    )
                    QuickModuleTile(
                        title = "Topology Map",
                        subtitle = "Interactive zoom/pan graph",
                        icon = Icons.Outlined.AccountTree,
                        accent = semantic.accentCyan,
                        modifier = Modifier.weight(1f).testTag("module_topology"),
                        onClick = onNavigateTopology
                    )
                }
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    QuickModuleTile(
                        title = "CCTV Monitor",
                        subtitle = "Cameras, NVRs & uptime",
                        icon = Icons.Outlined.Videocam,
                        accent = semantic.online,
                        modifier = Modifier.weight(1f).testTag("module_cctv"),
                        onClick = onNavigateCctv
                    )
                    QuickModuleTile(
                        title = "Backup & Config",
                        subtitle = "Schedule, theme & offline DB",
                        icon = Icons.Outlined.Settings,
                        accent = semantic.accentBlue,
                        modifier = Modifier.weight(1f).testTag("module_settings"),
                        onClick = onNavigateSettings
                    )
                }
            }
        }

        // Recent Scan History
        if (scanSessions.isNotEmpty()) {
            item {
                SectionHeader(
                    title = "Recent Scan History",
                    actionLabel = "View All",
                    onActionClick = { onOpenScanHistory(null) }
                )
            }
            items(scanSessions.take(4), key = { it.id }) { session ->
                Surface(
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("dashboard_history_card_${session.id}"),
                    shape = RoundedCornerShape(14.dp),
                    color = MaterialTheme.colorScheme.surfaceContainer,
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.5f)),
                    onClick = { onOpenScanHistory(session) }
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(14.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.History,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(20.dp)
                        )
                        Spacer(modifier = Modifier.width(12.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = session.ssid.ifBlank { session.subnetCidr },
                                style = MaterialTheme.typography.titleSmall,
                                color = MaterialTheme.colorScheme.onSurface,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            Text(
                                text = "${formatTimestamp(session.startedAt)} • ${session.triggerSource} • ${session.totalFound} found, ${session.newDevicesCount} new",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                        StatusPill(
                            label = if (session.status == "Completed") "DONE" else session.status.take(8).uppercase(),
                            color = if (session.status == "Completed") semantic.online else semantic.warning,
                            backgroundColor = if (session.status == "Completed") semantic.onlineBg else semantic.warningBg,
                            dotVisible = false
                        )
                    }
                }
            }
        }

        item { Spacer(modifier = Modifier.height(12.dp)) }
    }
}

@Composable
private fun QuickModuleTile(
    title: String,
    subtitle: String,
    icon: ImageVector,
    accent: Color,
    modifier: Modifier = Modifier,
    onClick: () -> Unit,
) {
    Surface(
        modifier = modifier,
        shape = RoundedCornerShape(16.dp),
        color = MaterialTheme.colorScheme.surfaceContainer,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.65f)),
        onClick = onClick
    ) {
        Column(modifier = Modifier.padding(14.dp)) {
            Box(
                modifier = Modifier
                    .size(36.dp)
                    .clip(RoundedCornerShape(10.dp))
                    .background(accent.copy(alpha = 0.14f)),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = icon,
                    contentDescription = null,
                    tint = accent,
                    modifier = Modifier.size(20.dp)
                )
            }
            Spacer(modifier = Modifier.height(10.dp))
            Text(
                text = title,
                style = MaterialTheme.typography.titleSmall,
                color = MaterialTheme.colorScheme.onSurface,
                fontWeight = FontWeight.SemiBold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Text(
                text = subtitle,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}
