package com.example.ui.tools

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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Calculate
import androidx.compose.material.icons.outlined.Dns
import androidx.compose.material.icons.outlined.Language
import androidx.compose.material.icons.outlined.NetworkCheck
import androidx.compose.material.icons.outlined.PlayArrow
import androidx.compose.material.icons.outlined.PowerSettingsNew
import androidx.compose.material.icons.outlined.Public
import androidx.compose.material.icons.outlined.Router
import androidx.compose.material.icons.outlined.Security
import androidx.compose.material.icons.outlined.Speed
import androidx.compose.material.icons.outlined.Stop
import androidx.compose.material.icons.outlined.Timeline
import androidx.compose.material.icons.outlined.Troubleshoot
import androidx.compose.material.icons.outlined.Wifi
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.network.LiveNetworkInfo
import com.example.ui.components.StatusPill
import com.example.ui.components.TelemetryKeyValue
import com.example.ui.theme.JetBrainsMonoFamily
import com.example.ui.theme.LocalSemanticColors
import com.example.ui.viewmodel.NetworkToolType
import com.example.ui.viewmodel.ToolUiState
import java.util.Locale

@Composable
fun ToolsScreen(
    liveNetwork: LiveNetworkInfo,
    toolState: ToolUiState,
    prefillTarget: String = "",
    onSelectTool: (NetworkToolType) -> Unit,
    onRunTool: (NetworkToolType, String, String, String) -> Unit,
    onCancelTool: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val semantic = LocalSemanticColors.current
    val selected = toolState.selectedTool

    var targetInput by remember(selected, prefillTarget) {
        mutableStateOf(
            when {
                prefillTarget.isNotBlank() -> prefillTarget
                selected == NetworkToolType.DNS_LOOKUP -> "google.com"
                selected == NetworkToolType.TRACEROUTE -> "8.8.8.8"
                selected == NetworkToolType.SUBNET_CALC -> "${liveNetwork.localIp.takeIf { it != "Unavailable" } ?: "192.168.1.10"}/${liveNetwork.prefixLength}"
                selected == NetworkToolType.WAKE_ON_LAN -> ""
                else -> liveNetwork.gatewayIp.takeIf { it != "Unavailable" } ?: "8.8.8.8"
            }
        )
    }
    var secondaryInput by remember(selected) {
        mutableStateOf(
            when (selected) {
                NetworkToolType.PING -> "4"
                NetworkToolType.TRACEROUTE -> "12"
                NetworkToolType.LATENCY_TEST -> "8"
                NetworkToolType.PORT_SCAN -> "22,80,443,554,8080"
                NetworkToolType.WAKE_ON_LAN -> "255.255.255.255"
                else -> ""
            }
        )
    }
    var portPreset by remember(selected) { mutableStateOf("Common") }

    val needsTarget = selected !in setOf(
        NetworkToolType.PUBLIC_IP,
        NetworkToolType.SPEED_TEST,
        NetworkToolType.GATEWAY_INFO,
        NetworkToolType.WIFI_INFO
    )

    LaunchedEffect(selected) {
        if (selected == NetworkToolType.WIFI_INFO) {
            onRunTool(selected, "", "", portPreset)
        }
    }

    LazyColumn(
        modifier = modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background),
        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 14.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item {
            Column {
                Text(
                    text = "Network Tools",
                    style = MaterialTheme.typography.headlineMedium,
                    color = MaterialTheme.colorScheme.onBackground
                )
                Text(
                    text = "13 real diagnostic, discovery & engineering utilities",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }

        // Tool selector strip
        item {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                NetworkToolType.entries.forEach { tool ->
                    val isSelected = tool == selected
                    Surface(
                        onClick = { onSelectTool(tool) },
                        shape = RoundedCornerShape(14.dp),
                        color = if (isSelected) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surfaceContainer,
                        border = BorderStroke(
                            1.dp,
                            if (isSelected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outline.copy(alpha = 0.6f)
                        ),
                        modifier = Modifier.testTag("tool_chip_${tool.name.lowercase()}")
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 12.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Icon(
                                imageVector = toolIcon(tool),
                                contentDescription = null,
                                tint = if (isSelected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.size(18.dp)
                            )
                            Text(
                                text = tool.title,
                                style = MaterialTheme.typography.labelLarge,
                                color = if (isSelected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface,
                                maxLines = 1
                            )
                        }
                    }
                }
            }
        }

        // Active Tool Execution Card
        item {
            Surface(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(18.dp),
                color = MaterialTheme.colorScheme.surfaceContainer,
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.7f))
            ) {
                Column(
                    modifier = Modifier.padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Box(
                            modifier = Modifier
                                .size(40.dp)
                                .clip(RoundedCornerShape(10.dp))
                                .background(MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.65f)),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                imageVector = toolIcon(selected),
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.primary
                            )
                        }
                        Spacer(modifier = Modifier.width(12.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Text(selected.title, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                            Text(selected.subtitle, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                        StatusPill(
                            label = selected.category.uppercase(),
                            color = MaterialTheme.colorScheme.primary,
                            backgroundColor = MaterialTheme.colorScheme.primaryContainer,
                            dotVisible = false
                        )
                    }

                    if (needsTarget) {
                        OutlinedTextField(
                            value = targetInput,
                            onValueChange = { targetInput = it },
                            label = {
                                Text(
                                    when (selected) {
                                        NetworkToolType.WAKE_ON_LAN -> "Target MAC (AA:BB:CC:DD:EE:FF)"
                                        NetworkToolType.SUBNET_CALC -> "IPv4 / CIDR (e.g. 192.168.1.10/24)"
                                        NetworkToolType.DNS_LOOKUP -> "Domain Name"
                                        NetworkToolType.REVERSE_DNS -> "IPv4 Address"
                                        else -> "Host or IPv4 Address"
                                    }
                                )
                            },
                            singleLine = true,
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("tool_target_input")
                        )
                    }

                    when (selected) {
                        NetworkToolType.PORT_SCAN -> {
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                listOf("Common", "CCTV", "Custom").forEach { preset ->
                                    FilterChip(
                                        selected = portPreset == preset,
                                        onClick = { portPreset = preset },
                                        label = { Text(preset) }
                                    )
                                }
                            }
                            if (portPreset == "Custom") {
                                OutlinedTextField(
                                    value = secondaryInput,
                                    onValueChange = { secondaryInput = it },
                                    label = { Text("Ports (e.g. 22,80,443 or 8000-8010)") },
                                    singleLine = true,
                                    modifier = Modifier.fillMaxWidth()
                                )
                            }
                        }
                        NetworkToolType.PING -> OutlinedTextField(
                            value = secondaryInput,
                            onValueChange = { secondaryInput = it },
                            label = { Text("Ping Count (1–10)") },
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth()
                        )
                        NetworkToolType.TRACEROUTE -> OutlinedTextField(
                            value = secondaryInput,
                            onValueChange = { secondaryInput = it },
                            label = { Text("Max Hops (1–20)") },
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth()
                        )
                        NetworkToolType.LATENCY_TEST -> OutlinedTextField(
                            value = secondaryInput,
                            onValueChange = { secondaryInput = it },
                            label = { Text("Samples (3–20)") },
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth()
                        )
                        NetworkToolType.WAKE_ON_LAN -> OutlinedTextField(
                            value = secondaryInput,
                            onValueChange = { secondaryInput = it },
                            label = { Text("Broadcast IP (default 255.255.255.255)") },
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth()
                        )
                        else -> Unit
                    }

                    Button(
                        onClick = {
                            if (toolState.isRunning) {
                                onCancelTool()
                            } else {
                                onRunTool(selected, targetInput, secondaryInput, portPreset)
                            }
                        },
                        enabled = toolState.isRunning || (!needsTarget || targetInput.isNotBlank()),
                        shape = RoundedCornerShape(12.dp),
                        colors = ButtonDefaults.buttonColors(
                            containerColor = if (toolState.isRunning) semantic.offline else MaterialTheme.colorScheme.primary
                        ),
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(48.dp)
                            .testTag("run_tool_button")
                    ) {
                        if (toolState.isRunning) {
                            CircularProgressIndicator(
                                modifier = Modifier.size(16.dp),
                                strokeWidth = 2.dp,
                                color = MaterialTheme.colorScheme.onPrimary
                            )
                            Spacer(modifier = Modifier.width(8.dp))
                            Icon(Icons.Outlined.Stop, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(modifier = Modifier.width(4.dp))
                            Text("Stop ${selected.title}")
                        } else {
                            Icon(Icons.Outlined.PlayArrow, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(modifier = Modifier.width(6.dp))
                            Text("Run ${selected.title}")
                        }
                    }

                    toolState.error?.let { err ->
                        Text(err, style = MaterialTheme.typography.bodySmall, color = semantic.offline)
                    }
                }
            }
        }

        // Structured Speed Test Result
        toolState.speedResult?.let { speed ->
            item {
                Surface(
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(18.dp),
                    color = MaterialTheme.colorScheme.surfaceContainer,
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.4f))
                ) {
                    Column(
                        modifier = Modifier.padding(16.dp),
                        horizontalAlignment = Alignment.CenterHorizontally
                    ) {
                        Text("DOWNLOAD THROUGHPUT", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        Spacer(modifier = Modifier.height(6.dp))
                        Text(
                            text = String.format(Locale.US, "%.2f Mbps", speed.downloadMbps),
                            style = MaterialTheme.typography.displayMedium,
                            color = MaterialTheme.colorScheme.primary
                        )
                        Spacer(modifier = Modifier.height(10.dp))
                        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceEvenly) {
                            TelemetryKeyValue("LATENCY", if (speed.latencyMs >= 0) "${speed.latencyMs} ms" else "—")
                            TelemetryKeyValue("TRANSFERRED", "${speed.bytesTransferred / 1024} KB")
                            TelemetryKeyValue("DURATION", "${speed.durationMs} ms")
                        }
                        Spacer(modifier = Modifier.height(8.dp))
                        Text(speed.note, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
            }
        }

        // Structured Latency Stats
        toolState.latencyStats?.let { stats ->
            item {
                Surface(
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(18.dp),
                    color = MaterialTheme.colorScheme.surfaceContainer,
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.7f))
                ) {
                    Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        Text("Latency & Jitter (${stats.target})", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
                        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                            TelemetryKeyValue("MIN", "${stats.minMs} ms", modifier = Modifier.weight(1f))
                            TelemetryKeyValue("AVG", String.format(Locale.US, "%.1f ms", stats.avgMs), modifier = Modifier.weight(1f))
                            TelemetryKeyValue("MAX", "${stats.maxMs} ms", modifier = Modifier.weight(1f))
                        }
                        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                            TelemetryKeyValue("JITTER", String.format(Locale.US, "%.1f ms", stats.jitterMs), modifier = Modifier.weight(1f))
                            TelemetryKeyValue("PACKET LOSS", String.format(Locale.US, "%.0f%%", stats.packetLossPct), modifier = Modifier.weight(1f))
                            TelemetryKeyValue("RECEIVED", "${stats.received}/${stats.sent}", modifier = Modifier.weight(1f))
                        }
                        if (stats.samplesMs.isNotEmpty()) {
                            Text(
                                text = "Samples (ms): ${stats.samplesMs.joinToString(", ")}",
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        Text(
                            text = "Method: ${stats.method}",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.primary
                        )
                    }
                }
            }
        }

        // Structured Subnet Calculation
        toolState.subnetResult?.let { sub ->
            item {
                Surface(
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(18.dp),
                    color = MaterialTheme.colorScheme.surfaceContainer,
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.7f))
                ) {
                    Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        Text("Subnet Breakdown (${sub.networkAddress}/${sub.prefixLength})", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
                        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                            TelemetryKeyValue("NETWORK", sub.networkAddress, modifier = Modifier.weight(1f))
                            TelemetryKeyValue("BROADCAST", sub.broadcastAddress, modifier = Modifier.weight(1f))
                        }
                        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                            TelemetryKeyValue("SUBNET MASK", sub.subnetMask, modifier = Modifier.weight(1f))
                            TelemetryKeyValue("WILDCARD", sub.wildcardMask, modifier = Modifier.weight(1f))
                        }
                        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                            TelemetryKeyValue("FIRST USABLE", sub.firstUsableIp, modifier = Modifier.weight(1f))
                            TelemetryKeyValue("LAST USABLE", sub.lastUsableIp, modifier = Modifier.weight(1f))
                        }
                        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                            TelemetryKeyValue("USABLE HOSTS", "${sub.usableHosts}", modifier = Modifier.weight(1f))
                            TelemetryKeyValue("CLASS / SCOPE", "${sub.ipClass} • ${sub.scope}", monospace = false, modifier = Modifier.weight(1f))
                        }
                    }
                }
            }
        }

        // Terminal Output Box
        if (toolState.outputText.isNotBlank()) {
            item {
                Surface(
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(16.dp),
                    color = MaterialTheme.colorScheme.surfaceContainerLowest,
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.8f))
                ) {
                    Column(modifier = Modifier.padding(14.dp)) {
                        Text(
                            text = "OUTPUT CONSOLE",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.primary
                        )
                        Spacer(modifier = Modifier.height(6.dp))
                        Text(
                            text = toolState.outputText,
                            fontFamily = JetBrainsMonoFamily,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                    }
                }
            }
        }

        // Port Scan Results
        if (toolState.portResults.isNotEmpty()) {
            items(toolState.portResults, key = { it.port }) { result ->
                Surface(
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(12.dp),
                    color = MaterialTheme.colorScheme.surfaceContainer,
                    border = BorderStroke(
                        1.dp,
                        if (result.isOpen) semantic.online.copy(alpha = 0.45f)
                        else MaterialTheme.colorScheme.outline.copy(alpha = 0.4f)
                    )
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 14.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Column {
                            Text(
                                text = "Port ${result.port} — ${result.service}",
                                style = MaterialTheme.typography.titleSmall,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                            if (result.isOpen) {
                                Text(
                                    text = "Connected in ${result.latencyMs} ms",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = semantic.online
                                )
                            } else if (result.state == "CLOSED" && result.latencyMs >= 0) {
                                Text(
                                    text = "TCP RST reply in ${result.latencyMs} ms (host reachable)",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                        StatusPill(
                            label = result.state,
                            color = when {
                                result.isOpen -> semantic.online
                                result.state == "FILTERED" -> semantic.warning
                                else -> MaterialTheme.colorScheme.onSurfaceVariant
                            },
                            backgroundColor = when {
                                result.isOpen -> semantic.onlineBg
                                result.state == "FILTERED" -> semantic.warningBg
                                else -> MaterialTheme.colorScheme.surfaceVariant
                            },
                            dotVisible = false
                        )
                    }
                }
            }
        }

        // Quick directory of all 13 tools
        item {
            Spacer(modifier = Modifier.height(6.dp))
            Text(
                text = "All 13 Utilities",
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.SemiBold,
                color = MaterialTheme.colorScheme.onBackground
            )
        }
        items(NetworkToolType.entries.chunked(2)) { pair ->
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                pair.forEach { tool ->
                    Surface(
                        onClick = { onSelectTool(tool) },
                        shape = RoundedCornerShape(14.dp),
                        color = if (tool == selected) MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.45f) else MaterialTheme.colorScheme.surfaceContainer,
                        border = BorderStroke(1.dp, if (tool == selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outline.copy(alpha = 0.5f)),
                        modifier = Modifier.weight(1f)
                    ) {
                        Row(
                            modifier = Modifier.padding(12.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Icon(
                                imageVector = toolIcon(tool),
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.size(20.dp)
                            )
                            Spacer(modifier = Modifier.width(8.dp))
                            Column {
                                Text(tool.title, style = MaterialTheme.typography.labelLarge, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                Text(tool.subtitle, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            }
                        }
                    }
                }
                if (pair.size == 1) Spacer(modifier = Modifier.weight(1f))
            }
        }
        item { Spacer(modifier = Modifier.height(14.dp)) }
    }
}

private fun toolIcon(tool: NetworkToolType): ImageVector = when (tool) {
    NetworkToolType.PING -> Icons.Outlined.NetworkCheck
    NetworkToolType.PORT_SCAN -> Icons.Outlined.Security
    NetworkToolType.TRACEROUTE -> Icons.Outlined.Timeline
    NetworkToolType.DNS_LOOKUP -> Icons.Outlined.Dns
    NetworkToolType.REVERSE_DNS -> Icons.Outlined.Language
    NetworkToolType.PUBLIC_IP -> Icons.Outlined.Public
    NetworkToolType.SPEED_TEST -> Icons.Outlined.Speed
    NetworkToolType.SUBNET_CALC -> Icons.Outlined.Calculate
    NetworkToolType.WAKE_ON_LAN -> Icons.Outlined.PowerSettingsNew
    NetworkToolType.GATEWAY_INFO -> Icons.Outlined.Router
    NetworkToolType.LATENCY_TEST -> Icons.Outlined.Troubleshoot
    NetworkToolType.WIFI_INFO -> Icons.Outlined.Wifi
    NetworkToolType.HOSTNAME_LOOKUP -> Icons.Outlined.Dns
}
