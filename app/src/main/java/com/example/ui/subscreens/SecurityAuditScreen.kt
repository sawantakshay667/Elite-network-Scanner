package com.example.ui.subscreens

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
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
import androidx.compose.material.icons.outlined.FileDownload
import androidx.compose.material.icons.outlined.PlayArrow
import androidx.compose.material.icons.outlined.Shield
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.data.local.SecurityFindingEntity
import com.example.ui.components.EmptyStatePanel
import com.example.ui.components.NoticeBanner
import com.example.ui.components.StatusPill
import com.example.ui.theme.LocalSemanticColors

@Composable
fun SecurityAuditScreen(
    findings: List<SecurityFindingEntity>,
    isAuditing: Boolean,
    onRunAudit: () -> Unit,
    onExportPdf: () -> Unit,
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
) {
    BackHandler(onBack = onBack)
    val semantic = LocalSemanticColors.current

    val highCount = findings.count { it.severity == "High" }
    val medCount = findings.count { it.severity == "Medium" }
    val lowCount = findings.count { it.severity == "Low" }
    val infoCount = findings.count { it.severity == "Info" }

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
                Text("Security Audit", style = MaterialTheme.typography.titleLarge)
                Text("Evidence-based local LAN posture", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            IconButton(onClick = onExportPdf, enabled = findings.isNotEmpty()) {
                Icon(Icons.Outlined.FileDownload, contentDescription = "Export PDF report", tint = MaterialTheme.colorScheme.primary)
            }
        }

        LazyColumn(
            modifier = Modifier.weight(1f),
            contentPadding = PaddingValues(horizontal = 16.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            item {
                Button(
                    onClick = onRunAudit,
                    enabled = !isAuditing,
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(50.dp)
                        .testTag("run_security_audit_button")
                ) {
                    if (isAuditing) {
                        CircularProgressIndicator(modifier = Modifier.size(18.dp), strokeWidth = 2.dp, color = MaterialTheme.colorScheme.onPrimary)
                        Spacer(modifier = Modifier.width(8.dp))
                        Text("Analyzing Network…")
                    } else {
                        Icon(Icons.Outlined.PlayArrow, contentDescription = null)
                        Spacer(modifier = Modifier.width(8.dp))
                        Text("Run Security Audit")
                    }
                }
            }

            if (findings.isNotEmpty()) {
                item {
                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        SeverityCounter("HIGH", highCount, semantic.offline, semantic.offlineBg, Modifier.weight(1f))
                        SeverityCounter("MEDIUM", medCount, semantic.warning, semantic.warningBg, Modifier.weight(1f))
                        SeverityCounter("LOW", lowCount, semantic.info, semantic.infoBg, Modifier.weight(1f))
                        SeverityCounter("INFO", infoCount, semantic.online, semantic.onlineBg, Modifier.weight(1f))
                    }
                }
            }

            item {
                NoticeBanner(
                    text = "Only verified observations from live network settings and scanned TCP probes are reported. No vulnerabilities are assumed without evidence."
                )
            }

            if (findings.isEmpty()) {
                item {
                    EmptyStatePanel(
                        icon = Icons.Outlined.Shield,
                        title = "No Audit Run Yet",
                        description = "Run a LAN scan first for deepest coverage, then tap Run Security Audit to check unknown devices, exposed ports, gateway, DNS, and segmentation.",
                        actionLabel = "Run Audit Now",
                        onAction = onRunAudit
                    )
                }
            } else {
                items(findings, key = { it.id }) { finding ->
                    val (fg, bg) = when (finding.severity) {
                        "High" -> semantic.offline to semantic.offlineBg
                        "Medium" -> semantic.warning to semantic.warningBg
                        "Low" -> semantic.info to semantic.infoBg
                        else -> semantic.online to semantic.onlineBg
                    }
                    Surface(
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(16.dp),
                        color = MaterialTheme.colorScheme.surfaceContainer,
                        border = BorderStroke(1.dp, fg.copy(alpha = 0.35f))
                    ) {
                        Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                StatusPill(finding.severity.uppercase(), fg, bg)
                                Text(
                                    text = "${finding.category} • ${finding.affectedTarget}",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                            Text(
                                text = finding.title,
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = FontWeight.SemiBold,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                            Text(
                                text = "Evidence: ${finding.evidence}",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            Text(
                                text = "Recommendation: ${finding.recommendation}",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.primary
                            )
                        }
                    }
                }
            }

            item { Spacer(modifier = Modifier.height(14.dp)) }
        }
    }
}

@Composable
private fun SeverityCounter(
    label: String,
    count: Int,
    fg: androidx.compose.ui.graphics.Color,
    bg: androidx.compose.ui.graphics.Color,
    modifier: Modifier = Modifier,
) {
    Surface(
        modifier = modifier,
        shape = RoundedCornerShape(12.dp),
        color = bg,
        border = BorderStroke(1.dp, fg.copy(alpha = 0.35f))
    ) {
        Column(
            modifier = Modifier.padding(vertical = 10.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Text("$count", style = MaterialTheme.typography.titleLarge, color = fg, fontWeight = FontWeight.Bold)
            Text(label, style = MaterialTheme.typography.labelSmall, color = fg)
        }
    }
}
