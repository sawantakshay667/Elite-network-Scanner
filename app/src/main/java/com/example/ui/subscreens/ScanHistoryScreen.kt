package com.example.ui.subscreens

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.BorderStroke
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
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material.icons.outlined.History
import androidx.compose.material.icons.outlined.Radar
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material.icons.outlined.VerifiedUser
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.data.local.ScanHistoryDeviceEntity
import com.example.data.local.ScanSessionEntity
import com.example.ui.components.EmptyStatePanel
import com.example.ui.components.StatusPill
import com.example.ui.components.TelemetryKeyValue
import com.example.ui.components.deviceCategoryIcon
import com.example.ui.components.formatTimestamp
import com.example.ui.theme.LocalSemanticColors

@Composable
fun ScanHistoryScreen(
    sessions: List<ScanSessionEntity>,
    selectedSession: ScanSessionEntity?,
    historyDevices: List<ScanHistoryDeviceEntity>,
    onSelectSession: (ScanSessionEntity) -> Unit,
    onClearSelectedSession: () -> Unit,
    onDeleteSession: (Long) -> Unit,
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
) {
    var searchQuery by remember(selectedSession?.id) { mutableStateOf("") }
    var sessionPendingDelete by remember { mutableStateOf<ScanSessionEntity?>(null) }

    BackHandler {
        if (selectedSession != null) {
            onClearSelectedSession()
        } else {
            onBack()
        }
    }

    val filteredHistoryDevices = remember(historyDevices, searchQuery) {
        val q = searchQuery.trim().lowercase()
        if (q.isEmpty()) historyDevices
        else historyDevices.filter { d ->
            d.ipAddress.lowercase().contains(q) ||
                d.displayName.lowercase().contains(q) ||
                d.vendor.lowercase().contains(q) ||
                d.macAddress.lowercase().contains(q) ||
                d.category.lowercase().contains(q) ||
                d.discoveryMethod.lowercase().contains(q)
        }
    }

    Column(
        modifier = modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
    ) {
        // Header bar
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 8.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            IconButton(
                onClick = {
                    if (selectedSession != null) onClearSelectedSession() else onBack()
                },
                modifier = Modifier.testTag("scan_history_back_button")
            ) {
                Icon(Icons.AutoMirrored.Outlined.ArrowBack, contentDescription = "Back")
            }
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = if (selectedSession == null) "Scan History" else selectedSession.ssid.ifBlank { selectedSession.subnetCidr },
                    style = MaterialTheme.typography.titleLarge,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = if (selectedSession == null) {
                        "${sessions.size} saved scan session(s)"
                    } else {
                        "${formatTimestamp(selectedSession.startedAt)} • ${historyDevices.size} device(s)"
                    },
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
            if (selectedSession != null) {
                IconButton(
                    onClick = { sessionPendingDelete = selectedSession },
                    modifier = Modifier.testTag("scan_history_delete_selected_button")
                ) {
                    Icon(
                        imageVector = Icons.Outlined.DeleteOutline,
                        contentDescription = "Delete scan session",
                        tint = MaterialTheme.colorScheme.error
                    )
                }
            }
        }

        if (selectedSession == null) {
            LazyColumn(
                modifier = Modifier.weight(1f),
                contentPadding = PaddingValues(horizontal = 16.dp, vertical = 8.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                if (sessions.isEmpty()) {
                    item {
                        EmptyStatePanel(
                            icon = Icons.Outlined.History,
                            title = "No Scan History Yet",
                            description = "Every completed LAN scan is saved here with a snapshot of the devices discovered at that time.",
                            modifier = Modifier.padding(top = 24.dp)
                        )
                    }
                } else {
                    items(sessions, key = { it.id }) { session ->
                        ScanSessionHistoryCard(
                            session = session,
                            onClick = { onSelectSession(session) },
                            onDelete = { sessionPendingDelete = session }
                        )
                    }
                }
                item { Spacer(modifier = Modifier.height(16.dp)) }
            }
        } else {
            // Summary header for selected session
            Surface(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 4.dp),
                shape = RoundedCornerShape(16.dp),
                color = MaterialTheme.colorScheme.surfaceContainer,
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.6f))
            ) {
                Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        TelemetryKeyValue("SUBNET", selectedSession.subnetCidr.ifBlank { "—" }, modifier = Modifier.weight(1f))
                        TelemetryKeyValue("GATEWAY", selectedSession.gatewayIp.ifBlank { "—" }, modifier = Modifier.weight(1f))
                    }
                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        TelemetryKeyValue("FOUND", "${selectedSession.totalFound}", modifier = Modifier.weight(1f))
                        TelemetryKeyValue("NEW", "${selectedSession.newDevicesCount}", modifier = Modifier.weight(1f))
                        TelemetryKeyValue("UNKNOWN", "${selectedSession.unknownCount}", modifier = Modifier.weight(1f))
                        TelemetryKeyValue("TRIGGER", selectedSession.triggerSource, monospace = false, modifier = Modifier.weight(1f))
                    }
                }
            }

            Spacer(modifier = Modifier.height(10.dp))

            OutlinedTextField(
                value = searchQuery,
                onValueChange = { searchQuery = it },
                placeholder = { Text("Filter snapshot by IP, name, vendor, MAC…") },
                leadingIcon = { Icon(Icons.Outlined.Search, contentDescription = null) },
                trailingIcon = {
                    if (searchQuery.isNotEmpty()) {
                        IconButton(onClick = { searchQuery = "" }) {
                            Icon(Icons.Outlined.Close, contentDescription = "Clear search")
                        }
                    }
                },
                singleLine = true,
                shape = RoundedCornerShape(14.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp)
                    .testTag("scan_history_search_input")
            )

            Spacer(modifier = Modifier.height(8.dp))

            LazyColumn(
                modifier = Modifier.weight(1f),
                contentPadding = PaddingValues(horizontal = 16.dp, vertical = 4.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                if (filteredHistoryDevices.isEmpty()) {
                    item {
                        EmptyStatePanel(
                            icon = Icons.Outlined.Radar,
                            title = if (historyDevices.isEmpty()) "No Devices Recorded" else "No Matching Devices",
                            description = if (historyDevices.isEmpty()) {
                                "This scan session did not save any device snapshot rows (it may have failed, stopped early, or been recorded before history snapshots were enabled)."
                            } else {
                                "Try clearing your search filter."
                            },
                            modifier = Modifier.padding(top = 16.dp)
                        )
                    }
                } else {
                    items(filteredHistoryDevices, key = { it.id }) { device ->
                        HistoryDeviceRow(device = device)
                    }
                }
                item { Spacer(modifier = Modifier.height(16.dp)) }
            }
        }
    }

    sessionPendingDelete?.let { pending ->
        AlertDialog(
            onDismissRequest = { sessionPendingDelete = null },
            title = { Text("Delete Scan History?") },
            text = {
                Text("Remove the scan from ${formatTimestamp(pending.startedAt)} (${pending.totalFound} device(s)) and its saved snapshot?")
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        onDeleteSession(pending.id)
                        sessionPendingDelete = null
                    },
                    modifier = Modifier.testTag("confirm_delete_history_button")
                ) {
                    Text("Delete", color = MaterialTheme.colorScheme.error)
                }
            },
            dismissButton = {
                TextButton(onClick = { sessionPendingDelete = null }) {
                    Text("Cancel")
                }
            }
        )
    }
}

@Composable
private fun ScanSessionHistoryCard(
    session: ScanSessionEntity,
    onClick: () -> Unit,
    onDelete: () -> Unit,
) {
    val semantic = LocalSemanticColors.current
    val isDone = session.status == "Completed"
    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .testTag("history_session_card_${session.id}"),
        shape = RoundedCornerShape(16.dp),
        color = MaterialTheme.colorScheme.surfaceContainer,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.6f)),
        onClick = onClick
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(start = 14.dp, top = 12.dp, bottom = 12.dp, end = 4.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box(
                modifier = Modifier
                    .size(42.dp)
                    .clip(RoundedCornerShape(12.dp))
                    .background(MaterialTheme.colorScheme.primaryContainer),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = Icons.Outlined.History,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(20.dp)
                )
            }
            Spacer(modifier = Modifier.width(12.dp))
            Column(modifier = Modifier.weight(1f)) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Text(
                        text = session.ssid.ifBlank { session.subnetCidr },
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f, fill = false)
                    )
                    StatusPill(
                        label = if (isDone) "DONE" else session.status.take(8).uppercase(),
                        color = if (isDone) semantic.online else semantic.warning,
                        backgroundColor = if (isDone) semantic.onlineBg else semantic.warningBg,
                        dotVisible = false
                    )
                }
                Spacer(modifier = Modifier.height(2.dp))
                Text(
                    text = "${formatTimestamp(session.startedAt)} • ${session.subnetCidr} • ${session.triggerSource}",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Spacer(modifier = Modifier.height(2.dp))
                Text(
                    text = "${session.totalFound} found • ${session.newDevicesCount} new • ${session.unknownCount} unknown",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.primary
                )
            }
            IconButton(
                onClick = onDelete,
                modifier = Modifier.testTag("delete_history_session_${session.id}")
            ) {
                Icon(
                    imageVector = Icons.Outlined.DeleteOutline,
                    contentDescription = "Delete session",
                    tint = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
    }
}

@Composable
private fun HistoryDeviceRow(device: ScanHistoryDeviceEntity) {
    val semantic = LocalSemanticColors.current
    val accent = when {
        device.category == "Unknown" && !device.isTrusted -> semantic.warning
        else -> semantic.online
    }
    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .testTag("history_device_${device.ipAddress}"),
        shape = RoundedCornerShape(16.dp),
        color = MaterialTheme.colorScheme.surfaceContainer,
        border = BorderStroke(
            1.dp,
            if (device.isNew) semantic.accentCyan.copy(alpha = 0.5f)
            else MaterialTheme.colorScheme.outline.copy(alpha = 0.55f)
        )
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(14.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box(
                modifier = Modifier
                    .size(42.dp)
                    .clip(RoundedCornerShape(12.dp))
                    .background(accent.copy(alpha = 0.14f)),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = deviceCategoryIcon(device.category),
                    contentDescription = device.category,
                    tint = accent,
                    modifier = Modifier.size(20.dp)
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
                if (device.macAddress.isNotBlank()) {
                    Text(
                        text = "MAC: ${device.macAddress}",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                Text(
                    text = buildString {
                        append(device.discoveryMethod.ifBlank { "Probe" })
                        if (device.openPorts.isNotBlank()) append(" • Ports: ${device.openPorts}")
                    },
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.primary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
            Spacer(modifier = Modifier.width(8.dp))
            Text(
                text = if (device.responseTimeMs >= 0) "${device.responseTimeMs} ms" else "Seen",
                style = MaterialTheme.typography.labelSmall,
                color = accent
            )
        }
    }
}
