package com.example.ui.scanner

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Business
import androidx.compose.material.icons.outlined.CheckCircle
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material.icons.outlined.History
import androidx.compose.material.icons.outlined.PlayArrow
import androidx.compose.material.icons.outlined.PowerSettingsNew
import androidx.compose.material.icons.outlined.Radar
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material.icons.outlined.Security
import androidx.compose.material.icons.outlined.Stop
import androidx.compose.material.icons.outlined.VerifiedUser
import androidx.compose.material.icons.outlined.Videocam
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExposedDropdownMenuBox
import androidx.compose.material3.ExposedDropdownMenuDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.MenuAnchorType
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.data.local.DepartmentEntity
import com.example.data.local.DeviceCategories
import com.example.data.local.DeviceEntity
import com.example.network.LiveNetworkInfo
import com.example.network.ScanProgress
import com.example.ui.components.EmptyStatePanel
import com.example.ui.components.NoticeBanner
import com.example.ui.components.StatusPill
import com.example.ui.components.TelemetryKeyValue
import com.example.ui.components.deviceCategoryIcon
import com.example.ui.components.formatTimestamp
import com.example.ui.theme.LocalSemanticColors
import com.example.ui.viewmodel.NetworkToolType

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ScannerScreen(
    liveNetwork: LiveNetworkInfo,
    devices: List<DeviceEntity>,
    departments: List<DepartmentEntity>,
    scanProgress: ScanProgress,
    initialQuery: String = "",
    onStartScan: () -> Unit,
    onStopScan: () -> Unit,
    onUpdateDevice: (DeviceEntity) -> Unit,
    onDeleteDevice: (Long) -> Unit,
    onPromoteToAsset: (DeviceEntity) -> Unit,
    onPromoteToCctv: (DeviceEntity) -> Unit,
    onLaunchToolForHost: (NetworkToolType, String) -> Unit,
    onOpenHistory: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val semantic = LocalSemanticColors.current
    var query by remember(initialQuery) { mutableStateOf(initialQuery) }
    var activeFilter by remember { mutableStateOf("All") }
    var selectedDevice by remember { mutableStateOf<DeviceEntity?>(null) }

    val filters = listOf("All", "Online", "Offline", "Unknown", "New", "Trusted")

    val filteredDevices = remember(devices, query, activeFilter) {
        devices.filter { d ->
            val matchesFilter = when (activeFilter) {
                "Online" -> d.isOnline
                "Offline" -> !d.isOnline
                "Unknown" -> d.category == "Unknown" && !d.isTrusted
                "New" -> d.isNew
                "Trusted" -> d.isTrusted
                else -> true
            }
            val q = query.trim().lowercase()
            val matchesQuery = q.isEmpty() ||
                d.ipAddress.lowercase().contains(q) ||
                d.displayName.lowercase().contains(q) ||
                d.vendor.lowercase().contains(q) ||
                d.category.lowercase().contains(q) ||
                d.department.lowercase().contains(q) ||
                d.macAddress.lowercase().contains(q)
            matchesFilter && matchesQuery
        }
    }

    Column(
        modifier = modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
    ) {
        // Header with Start/Stop button
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 14.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = "LAN Scanner",
                    style = MaterialTheme.typography.headlineMedium,
                    color = MaterialTheme.colorScheme.onBackground
                )
                Text(
                    text = if (scanProgress.isRunning) {
                        "${liveNetwork.subnetCidr} • Current scan: ${devices.size} found so far"
                    } else {
                        "${liveNetwork.subnetCidr} • Current scan: ${devices.size} device(s)"
                    },
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                IconButton(
                    onClick = onOpenHistory,
                    modifier = Modifier.testTag("scanner_open_history_button")
                ) {
                    Icon(
                        imageVector = Icons.Outlined.History,
                        contentDescription = "Scan history",
                        tint = MaterialTheme.colorScheme.primary
                    )
                }
                Button(
                    onClick = if (scanProgress.isRunning) onStopScan else onStartScan,
                    shape = RoundedCornerShape(12.dp),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = if (scanProgress.isRunning) semantic.offline else MaterialTheme.colorScheme.primary,
                        contentColor = if (scanProgress.isRunning) Color.White else MaterialTheme.colorScheme.onPrimary
                    ),
                    modifier = Modifier
                        .height(48.dp)
                        .testTag("scanner_toggle_scan_button")
                ) {
                    Icon(
                        imageVector = if (scanProgress.isRunning) Icons.Outlined.Stop else Icons.Outlined.PlayArrow,
                        contentDescription = null,
                        modifier = Modifier.size(18.dp)
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(if (scanProgress.isRunning) "Stop" else "Scan")
                }
            }
        }

        // Live progress bar
        if (scanProgress.isRunning || scanProgress.error != null) {
            Column(modifier = Modifier.padding(horizontal = 16.dp)) {
                if (scanProgress.isRunning) {
                    LinearProgressIndicator(
                        progress = { scanProgress.progress.coerceIn(0f, 1f) },
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(5.dp)
                            .clip(RoundedCornerShape(4.dp)),
                    )
                    Spacer(modifier = Modifier.height(4.dp))
                }
                Text(
                    text = scanProgress.error ?: "${scanProgress.statusMessage} (${scanProgress.scannedHosts}/${scanProgress.totalHosts})",
                    style = MaterialTheme.typography.bodySmall,
                    color = if (scanProgress.error != null) semantic.offline else MaterialTheme.colorScheme.primary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Spacer(modifier = Modifier.height(8.dp))
            }
        }

        // Search input
        OutlinedTextField(
            value = query,
            onValueChange = { query = it },
            placeholder = { Text("Filter by IP, vendor, MAC, category…") },
            leadingIcon = { Icon(Icons.Outlined.Search, contentDescription = null) },
            trailingIcon = {
                if (query.isNotEmpty()) {
                    IconButton(onClick = { query = "" }) {
                        Icon(Icons.Outlined.Close, contentDescription = "Clear search")
                    }
                }
            },
            singleLine = true,
            shape = RoundedCornerShape(14.dp),
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp)
                .testTag("scanner_search_input")
        )

        // Filter chips row
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState())
                .padding(horizontal = 16.dp, vertical = 10.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            filters.forEach { label ->
                FilterChip(
                    selected = activeFilter == label,
                    onClick = { activeFilter = label },
                    label = { Text(label) }
                )
            }
        }

        LazyColumn(
            modifier = Modifier.weight(1f),
            contentPadding = PaddingValues(horizontal = 16.dp, vertical = 4.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            // Honest Android platform limitation notice
            if (!liveNetwork.arpReadable) {
                item {
                    NoticeBanner(
                        text = "Android 10+ restricts direct /proc/net/arp reads. This scanner uses Angry IP Scanner style ICMP ping, TCP open/RST probes, SSDP/mDNS multicast, NetBIOS (UDP 137) for hostnames/MACs, and neighbor table reads. Previous scans are saved in History."
                    )
                }
            }

            if (filteredDevices.isEmpty()) {
                item {
                    EmptyStatePanel(
                        icon = Icons.Outlined.Radar,
                        title = when {
                            scanProgress.isRunning -> "Scanning Local Network…"
                            devices.isEmpty() -> "No Devices in Current Scan"
                            else -> "No Matching Devices"
                        },
                        description = when {
                            scanProgress.isRunning -> "Scanning ${liveNetwork.subnetCidr} via ICMP, TCP RST, mDNS, SSDP & NetBIOS… Previous scan results are stored in History."
                            devices.isEmpty() -> "Tap Scan to discover active hosts on ${liveNetwork.subnetCidr}. Previous scan snapshots are stored in Scan History."
                            else -> "Try clearing the search query or selecting a different filter."
                        },
                        actionLabel = if (devices.isEmpty() && !scanProgress.isRunning) "Start LAN Scan" else null,
                        onAction = if (devices.isEmpty() && !scanProgress.isRunning) onStartScan else null,
                        modifier = Modifier.padding(top = 12.dp)
                    )
                }
            } else {
                items(filteredDevices, key = { it.id }) { device ->
                    DeviceCard(
                        device = device,
                        onClick = { selectedDevice = device }
                    )
                }
            }
            item { Spacer(modifier = Modifier.height(16.dp)) }
        }
    }

    selectedDevice?.let { dev ->
        val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
        ModalBottomSheet(
            onDismissRequest = { selectedDevice = null },
            sheetState = sheetState,
            containerColor = MaterialTheme.colorScheme.surface
        ) {
            DeviceDetailSheetContent(
                device = dev,
                departments = departments,
                onSave = { updated ->
                    onUpdateDevice(updated)
                    selectedDevice = null
                },
                onDelete = {
                    onDeleteDevice(dev.id)
                    selectedDevice = null
                },
                onPromoteAsset = {
                    onPromoteToAsset(dev)
                    selectedDevice = null
                },
                onPromoteCctv = {
                    onPromoteToCctv(dev)
                    selectedDevice = null
                },
                onRunTool = { tool, target ->
                    selectedDevice = null
                    onLaunchToolForHost(tool, target)
                }
            )
        }
    }
}

@Composable
private fun DeviceCard(
    device: DeviceEntity,
    onClick: () -> Unit,
) {
    val semantic = LocalSemanticColors.current
    val statusColor = when {
        !device.isOnline -> semantic.offline
        device.category == "Unknown" && !device.isTrusted -> semantic.warning
        else -> semantic.online
    }
    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .testTag("device_card_${device.ipAddress}"),
        shape = RoundedCornerShape(16.dp),
        color = MaterialTheme.colorScheme.surfaceContainer,
        border = BorderStroke(
            1.dp,
            if (device.isNew) semantic.accentCyan.copy(alpha = 0.55f)
            else MaterialTheme.colorScheme.outline.copy(alpha = 0.6f)
        ),
        onClick = onClick
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(14.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box(
                modifier = Modifier
                    .size(44.dp)
                    .clip(RoundedCornerShape(12.dp))
                    .background(statusColor.copy(alpha = 0.14f)),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = deviceCategoryIcon(device.category),
                    contentDescription = device.category,
                    tint = statusColor,
                    modifier = Modifier.size(22.dp)
                )
            }
            Spacer(modifier = Modifier.width(12.dp))
            Column(modifier = Modifier.weight(1f)) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Text(
                        text = device.displayName,
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.SemiBold,
                        color = MaterialTheme.colorScheme.onSurface,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f, fill = false)
                    )
                    if (device.isTrusted) {
                        Icon(
                            imageVector = Icons.Outlined.VerifiedUser,
                            contentDescription = "Trusted",
                            tint = semantic.online,
                            modifier = Modifier.size(14.dp)
                        )
                    }
                    if (device.isNew) {
                        StatusPill("NEW", semantic.accentCyan, MaterialTheme.colorScheme.primaryContainer, dotVisible = false)
                    }
                }
                Spacer(modifier = Modifier.height(2.dp))
                Text(
                    text = buildString {
                        append(device.ipAddress)
                        if (device.vendor.isNotBlank()) append(" • ${device.vendor}")
                        else append(" • ${device.category}")
                    },
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Spacer(modifier = Modifier.height(3.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    if (device.department.isNotBlank()) {
                        Text(
                            text = device.department,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.primary
                        )
                    }
                    if (device.openPorts.isNotBlank()) {
                        Text(
                            text = "Ports: ${device.openPorts}",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
            }
            Spacer(modifier = Modifier.width(8.dp))
            Column(horizontalAlignment = Alignment.End) {
                Box(
                    modifier = Modifier
                        .size(8.dp)
                        .clip(CircleShape)
                        .background(statusColor)
                )
                Spacer(modifier = Modifier.height(6.dp))
                Text(
                    text = when {
                        !device.isOnline -> "Offline"
                        device.responseTimeMs >= 0 -> "${device.responseTimeMs} ms"
                        else -> "Online"
                    },
                    style = MaterialTheme.typography.labelSmall,
                    color = statusColor
                )
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun DeviceDetailSheetContent(
    device: DeviceEntity,
    departments: List<DepartmentEntity>,
    onSave: (DeviceEntity) -> Unit,
    onDelete: () -> Unit,
    onPromoteAsset: () -> Unit,
    onPromoteCctv: () -> Unit,
    onRunTool: (NetworkToolType, String) -> Unit,
) {
    var customName by remember(device.id) { mutableStateOf(device.customName) }
    var macAddress by remember(device.id) { mutableStateOf(device.macAddress) }
    var category by remember(device.id) { mutableStateOf(device.category) }
    var department by remember(device.id) { mutableStateOf(device.department) }
    var notes by remember(device.id) { mutableStateOf(device.notes) }
    var isTrusted by remember(device.id) { mutableStateOf(device.isTrusted) }
    var categoryExpanded by remember { mutableStateOf(false) }
    var deptExpanded by remember { mutableStateOf(false) }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 20.dp, vertical = 10.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(
                modifier = Modifier
                    .size(44.dp)
                    .clip(RoundedCornerShape(12.dp))
                    .background(MaterialTheme.colorScheme.primaryContainer),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = deviceCategoryIcon(category),
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary
                )
            }
            Spacer(modifier = Modifier.width(12.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(device.displayName, style = MaterialTheme.typography.titleLarge)
                Text(device.ipAddress, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.primary)
            }
            IconButton(onClick = onDelete) {
                Icon(Icons.Outlined.DeleteOutline, contentDescription = "Delete device", tint = MaterialTheme.colorScheme.error)
            }
        }

        // Metadata snapshot
        Surface(
            shape = RoundedCornerShape(14.dp),
            color = MaterialTheme.colorScheme.surfaceContainer,
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    TelemetryKeyValue("HOSTNAME", device.hostname.ifBlank { "Unavailable" }, modifier = Modifier.weight(1f))
                    TelemetryKeyValue("VENDOR", device.vendor.ifBlank { "Unknown" }, monospace = false, modifier = Modifier.weight(1f))
                }
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    TelemetryKeyValue("FIRST SEEN", formatTimestamp(device.firstDetectedAt), monospace = false, modifier = Modifier.weight(1f))
                    TelemetryKeyValue("LAST SEEN", formatTimestamp(device.lastDetectedAt), monospace = false, modifier = Modifier.weight(1f))
                }
                TelemetryKeyValue("DISCOVERY & OPEN PORTS", "${device.discoveryMethod.ifBlank { "Probe" }} • Ports: ${device.openPorts.ifBlank { "None detected" }}")
            }
        }

        // Quick network tool buttons
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedButton(
                onClick = { onRunTool(NetworkToolType.PING, device.ipAddress) },
                modifier = Modifier.weight(1f)
            ) {
                Text("Ping", maxLines = 1)
            }
            OutlinedButton(
                onClick = { onRunTool(NetworkToolType.PORT_SCAN, device.ipAddress) },
                modifier = Modifier.weight(1f)
            ) {
                Text("Ports", maxLines = 1)
            }
            OutlinedButton(
                onClick = { onRunTool(NetworkToolType.WAKE_ON_LAN, macAddress) },
                modifier = Modifier.weight(1f),
                enabled = macAddress.isNotBlank()
            ) {
                Icon(Icons.Outlined.PowerSettingsNew, contentDescription = null, modifier = Modifier.size(16.dp))
                Spacer(modifier = Modifier.width(4.dp))
                Text("WoL", maxLines = 1)
            }
        }

        HorizontalDivider(color = MaterialTheme.colorScheme.outline.copy(alpha = 0.4f))

        OutlinedTextField(
            value = customName,
            onValueChange = { customName = it },
            label = { Text("Custom Device Name") },
            singleLine = true,
            modifier = Modifier.fillMaxWidth()
        )
        OutlinedTextField(
            value = macAddress,
            onValueChange = { macAddress = it },
            label = { Text("MAC Address (manual if OS restricts)") },
            singleLine = true,
            modifier = Modifier.fillMaxWidth()
        )

        // Category dropdown
        ExposedDropdownMenuBox(
            expanded = categoryExpanded,
            onExpandedChange = { categoryExpanded = it }
        ) {
            OutlinedTextField(
                value = category,
                onValueChange = {},
                readOnly = true,
                label = { Text("Device Category") },
                trailingIcon = { ExposedDropdownMenuDefaults.TrailingIcon(expanded = categoryExpanded) },
                modifier = Modifier
                    .menuAnchor(MenuAnchorType.PrimaryNotEditable)
                    .fillMaxWidth()
            )
            ExposedDropdownMenu(
                expanded = categoryExpanded,
                onDismissRequest = { categoryExpanded = false }
            ) {
                DeviceCategories.ALL.forEach { cat ->
                    DropdownMenuItem(
                        text = { Text(cat) },
                        onClick = {
                            category = cat
                            categoryExpanded = false
                        }
                    )
                }
            }
        }

        // Department dropdown
        ExposedDropdownMenuBox(
            expanded = deptExpanded,
            onExpandedChange = { deptExpanded = it }
        ) {
            OutlinedTextField(
                value = department.ifBlank { "Unassigned" },
                onValueChange = {},
                readOnly = true,
                label = { Text("Hotel Department") },
                trailingIcon = { ExposedDropdownMenuDefaults.TrailingIcon(expanded = deptExpanded) },
                modifier = Modifier
                    .menuAnchor(MenuAnchorType.PrimaryNotEditable)
                    .fillMaxWidth()
            )
            ExposedDropdownMenu(
                expanded = deptExpanded,
                onDismissRequest = { deptExpanded = false }
            ) {
                DropdownMenuItem(
                    text = { Text("Unassigned") },
                    onClick = {
                        department = ""
                        deptExpanded = false
                    }
                )
                departments.forEach { dep ->
                    DropdownMenuItem(
                        text = { Text(dep.name) },
                        onClick = {
                            department = dep.name
                            deptExpanded = false
                        }
                    )
                }
            }
        }

        OutlinedTextField(
            value = notes,
            onValueChange = { notes = it },
            label = { Text("Admin Notes") },
            minLines = 2,
            modifier = Modifier.fillMaxWidth()
        )

        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Outlined.Security, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                Spacer(modifier = Modifier.width(8.dp))
                Column {
                    Text("Mark as Trusted Device", style = MaterialTheme.typography.titleSmall)
                    Text("Excludes from unknown-device alerts", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
            Switch(checked = isTrusted, onCheckedChange = { isTrusted = it })
        }

        // Promote actions
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedButton(onClick = onPromoteAsset, modifier = Modifier.weight(1f)) {
                Icon(Icons.Outlined.Business, contentDescription = null, modifier = Modifier.size(16.dp))
                Spacer(modifier = Modifier.width(6.dp))
                Text("Add to IT Assets", maxLines = 1)
            }
            OutlinedButton(onClick = onPromoteCctv, modifier = Modifier.weight(1f)) {
                Icon(Icons.Outlined.Videocam, contentDescription = null, modifier = Modifier.size(16.dp))
                Spacer(modifier = Modifier.width(6.dp))
                Text("Add to CCTV", maxLines = 1)
            }
        }

        Button(
            onClick = {
                val updatedVendor = if (macAddress != device.macAddress && macAddress.isNotBlank()) {
                    com.example.network.OuiDatabase.lookupVendor(macAddress).ifBlank { device.vendor }
                } else device.vendor
                onSave(
                    device.copy(
                        customName = customName.trim(),
                        macAddress = macAddress.trim().uppercase(),
                        vendor = updatedVendor,
                        category = category,
                        department = department,
                        notes = notes.trim(),
                        isTrusted = isTrusted
                    )
                )
            },
            modifier = Modifier
                .fillMaxWidth()
                .height(50.dp),
            shape = RoundedCornerShape(14.dp)
        ) {
            Icon(Icons.Outlined.CheckCircle, contentDescription = null, modifier = Modifier.size(18.dp))
            Spacer(modifier = Modifier.width(8.dp))
            Text("Save Device Details")
        }
        Spacer(modifier = Modifier.height(18.dp))
    }
}
