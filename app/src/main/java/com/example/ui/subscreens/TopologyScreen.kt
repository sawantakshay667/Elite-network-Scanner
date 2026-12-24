package com.example.ui.subscreens

import android.graphics.Bitmap
import android.graphics.Paint
import android.graphics.Typeface
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material.icons.outlined.AddLink
import androidx.compose.material.icons.outlined.CenterFocusStrong
import androidx.compose.material.icons.outlined.FileDownload
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.unit.dp
import com.example.data.local.DeviceEntity
import com.example.data.local.TopologyEdgeEntity
import com.example.network.LiveNetworkInfo
import com.example.ui.components.NoticeBanner
import com.example.ui.theme.LocalSemanticColors

private data class TopoNode(
    val id: String,
    val label: String,
    val subLabel: String,
    val tier: Int, // 0=Internet, 1=Router, 2=Switch, 3=AP, 4=Endpoints
    val color: Color,
    val pos: Offset,
)

@Composable
fun TopologyScreen(
    liveNetwork: LiveNetworkInfo,
    devices: List<DeviceEntity>,
    customEdges: List<TopologyEdgeEntity>,
    onAddEdge: (String, String, String, String) -> Unit,
    onExportBitmap: (Bitmap) -> Unit,
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
) {
    BackHandler(onBack = onBack)
    val semantic = LocalSemanticColors.current

    var scale by remember { mutableFloatStateOf(1f) }
    var pan by remember { mutableStateOf(Offset.Zero) }
    var showAddEdgeDialog by remember { mutableStateOf(false) }

    val primaryColor = MaterialTheme.colorScheme.primary
    val secondaryColor = MaterialTheme.colorScheme.secondary
    val textColor = MaterialTheme.colorScheme.onSurface
    val subTextColor = MaterialTheme.colorScheme.onSurfaceVariant
    val surfaceBg = MaterialTheme.colorScheme.surfaceContainer

    // Build deterministic hierarchical graph from real devices & live telemetry
    val nodes = remember(liveNetwork, devices, primaryColor, secondaryColor) {
        val list = mutableListOf<TopoNode>()
        list.add(TopoNode("INTERNET", "INTERNET", if (liveNetwork.hasInternet) "WAN Online" else "No WAN", 0, if (liveNetwork.hasInternet) semantic.online else semantic.offline, Offset(540f, 110f)))
        list.add(TopoNode("ROUTER", "ROUTER / GW", liveNetwork.gatewayIp, 1, primaryColor, Offset(540f, 260f)))

        val switches = devices.filter { it.category == "Network Switch" }
        val aps = devices.filter { it.category == "Wi-Fi Access Point" }
        val endpoints = devices.filter {
            !it.isGateway && it.category != "Network Switch" && it.category != "Wi-Fi Access Point"
        }.take(16)

        if (switches.isEmpty()) {
            list.add(TopoNode("SWITCH_CORE", "LAN SWITCH", "Inferred Tier", 2, secondaryColor, Offset(540f, 410f)))
        } else {
            switches.forEachIndexed { idx, sw ->
                val x = distributeX(idx, switches.size, 1080f)
                list.add(TopoNode("DEV:${sw.ipAddress}", sw.displayName.take(14), sw.ipAddress, 2, if (sw.isOnline) semantic.online else semantic.offline, Offset(x, 410f)))
            }
        }

        if (aps.isEmpty()) {
            list.add(TopoNode("AP_MAIN", "ACCESS POINT", liveNetwork.ssid.take(16), 3, primaryColor, Offset(540f, 560f)))
        } else {
            aps.forEachIndexed { idx, ap ->
                val x = distributeX(idx, aps.size, 1080f)
                list.add(TopoNode("DEV:${ap.ipAddress}", ap.displayName.take(14), ap.ipAddress, 3, if (ap.isOnline) semantic.online else semantic.offline, Offset(x, 560f)))
            }
        }

        endpoints.forEachIndexed { idx, dev ->
            val col = idx % 4
            val row = idx / 4
            val x = 150f + col * 260f
            val y = 740f + row * 155f
            val nodeColor = when {
                !dev.isOnline -> semantic.offline
                dev.category == "Unknown" && !dev.isTrusted -> semantic.warning
                else -> semantic.online
            }
            list.add(TopoNode("DEV:${dev.ipAddress}", dev.displayName.take(14), dev.ipAddress, 4, nodeColor, Offset(x, y)))
        }
        list
    }

    val nodeById = remember(nodes) { nodes.associateBy { it.id } }

    // Combine verified/inferred hierarchy links with user-defined manual links
    val inferredEdges = remember(nodes) {
        val list = mutableListOf<Triple<String, String, String>>()
        list.add(Triple("INTERNET", "ROUTER", "Verified"))
        val switchNodes = nodes.filter { it.tier == 2 }
        val apNodes = nodes.filter { it.tier == 3 }
        val endpointNodes = nodes.filter { it.tier == 4 }
        switchNodes.forEach { list.add(Triple("ROUTER", it.id, "Inferred")) }
        val swAnchor = switchNodes.firstOrNull()?.id ?: "ROUTER"
        apNodes.forEach { list.add(Triple(swAnchor, it.id, "Inferred")) }
        val apAnchor = apNodes.firstOrNull()?.id ?: swAnchor
        endpointNodes.forEach { list.add(Triple(apAnchor, it.id, "Inferred")) }
        list
    }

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
                Text("Network Topology", style = MaterialTheme.typography.titleLarge)
                Text("Pinch to zoom • Drag to pan", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            IconButton(onClick = { showAddEdgeDialog = true }) {
                Icon(Icons.Outlined.AddLink, contentDescription = "Add manual link", tint = MaterialTheme.colorScheme.primary)
            }
            IconButton(onClick = { scale = 1f; pan = Offset.Zero }) {
                Icon(Icons.Outlined.CenterFocusStrong, contentDescription = "Reset view")
            }
            IconButton(onClick = {
                val bmp = renderTopologyBitmap(nodes, inferredEdges, customEdges, liveNetwork.subnetCidr)
                onExportBitmap(bmp)
            }) {
                Icon(Icons.Outlined.FileDownload, contentDescription = "Export PNG map", tint = MaterialTheme.colorScheme.primary)
            }
        }

        // Legend row
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 4.dp),
            horizontalArrangement = Arrangement.spacedBy(14.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            LegendItem("Solid = Verified / Manual", semantic.online, dashed = false)
            LegendItem("Dashed = Inferred", primaryColor, dashed = true)
        }

        Box(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth()
                .padding(12.dp)
                .background(surfaceBg, RoundedCornerShape(20.dp))
                .pointerInput(Unit) {
                    detectTransformGestures { _, panChange, zoomChange, _ ->
                        scale = (scale * zoomChange).coerceIn(0.45f, 3.0f)
                        pan += panChange
                    }
                }
        ) {
            Canvas(modifier = Modifier.fillMaxSize()) {
                val baseFit = (size.width / 1080f).coerceAtMost(size.height / 1200f) * scale
                val offsetX = (size.width - 1080f * baseFit) / 2f + pan.x
                val offsetY = 20f + pan.y

                fun mapPoint(p: Offset): Offset = Offset(offsetX + p.x * baseFit, offsetY + p.y * baseFit)

                val dashEffect = PathEffect.dashPathEffect(floatArrayOf(14f, 10f), 0f)

                // Draw inferred hierarchy edges
                inferredEdges.forEach { (srcId, tgtId, kind) ->
                    val s = nodeById[srcId]?.pos ?: return@forEach
                    val t = nodeById[tgtId]?.pos ?: return@forEach
                    val isVerified = kind == "Verified"
                    drawLine(
                        color = if (isVerified) semantic.online else primaryColor.copy(alpha = 0.55f),
                        start = mapPoint(s),
                        end = mapPoint(t),
                        strokeWidth = if (isVerified) 4f else 2.5f,
                        cap = StrokeCap.Round,
                        pathEffect = if (isVerified) null else dashEffect
                    )
                }

                // Draw user-verified / manual edges
                customEdges.forEach { edge ->
                    val s = nodeById[edge.sourceNodeId]?.pos ?: return@forEach
                    val t = nodeById[edge.targetNodeId]?.pos ?: return@forEach
                    drawLine(
                        color = semantic.accentCyan,
                        start = mapPoint(s),
                        end = mapPoint(t),
                        strokeWidth = 4.5f,
                        cap = StrokeCap.Round
                    )
                }

                // Draw nodes
                val titlePaint = Paint().apply {
                    color = textColor.toArgb()
                    textSize = (24f * baseFit).coerceAtLeast(13f)
                    textAlign = Paint.Align.CENTER
                    typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
                    isAntiAlias = true
                }
                val subPaint = Paint().apply {
                    color = subTextColor.toArgb()
                    textSize = (19f * baseFit).coerceAtLeast(11f)
                    textAlign = Paint.Align.CENTER
                    isAntiAlias = true
                }

                nodes.forEach { node ->
                    val center = mapPoint(node.pos)
                    val radius = (30f * baseFit).coerceIn(14f, 52f)
                    drawCircle(color = node.color.copy(alpha = 0.22f), radius = radius * 1.35f, center = center)
                    drawCircle(color = surfaceBg, radius = radius, center = center)
                    drawCircle(color = node.color, radius = radius, center = center, style = Stroke(width = 4f))
                    drawCircle(color = node.color, radius = radius * 0.32f, center = center)

                    drawContext.canvas.nativeCanvas.drawText(node.label, center.x, center.y + radius + titlePaint.textSize + 4f, titlePaint)
                    drawContext.canvas.nativeCanvas.drawText(node.subLabel, center.x, center.y + radius + titlePaint.textSize + subPaint.textSize + 7f, subPaint)
                }
            }
        }

        if (devices.isEmpty()) {
            NoticeBanner(
                text = "Run a LAN Scan to populate discovered connected devices on this map. Gateway & internet tiers reflect live telemetry.",
                modifier = Modifier.padding(horizontal = 16.dp, vertical = 10.dp)
            )
        } else {
            Spacer(modifier = Modifier.height(8.dp))
        }
    }

    if (showAddEdgeDialog) {
        var source by remember { mutableStateOf("ROUTER") }
        var target by remember { mutableStateOf(nodes.lastOrNull()?.id ?: "AP_MAIN") }
        var label by remember { mutableStateOf("") }
        var linkType by remember { mutableStateOf("Verified") }

        AlertDialog(
            onDismissRequest = { showAddEdgeDialog = false },
            title = { Text("Add Manual Topology Link") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(source, { source = it }, label = { Text("Source ID (e.g. ROUTER, DEV:ip)") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                    OutlinedTextField(target, { target = it }, label = { Text("Target ID (e.g. AP_MAIN, DEV:ip)") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                    OutlinedTextField(label, { label = it }, label = { Text("Link Label (optional, e.g. Port 4)") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        listOf("Verified", "Manual").forEach { t ->
                            FilterChip(selected = linkType == t, onClick = { linkType = t }, label = { Text(t) })
                        }
                    }
                }
            },
            confirmButton = {
                Button(
                    enabled = source.isNotBlank() && target.isNotBlank(),
                    onClick = {
                        onAddEdge(source.trim(), target.trim(), linkType, label.trim())
                        showAddEdgeDialog = false
                    }
                ) { Text("Save Link") }
            },
            dismissButton = { TextButton(onClick = { showAddEdgeDialog = false }) { Text("Cancel") } }
        )
    }
}

@Composable
private fun LegendItem(label: String, color: Color, dashed: Boolean) {
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        Canvas(modifier = Modifier.width(24.dp).height(6.dp)) {
            drawLine(
                color = color,
                start = Offset(0f, size.height / 2f),
                end = Offset(size.width, size.height / 2f),
                strokeWidth = 4f,
                pathEffect = if (dashed) PathEffect.dashPathEffect(floatArrayOf(8f, 6f), 0f) else null
            )
        }
        Text(label, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

private fun distributeX(index: Int, count: Int, width: Float): Float {
    if (count <= 1) return width / 2f
    val padding = 160f
    return padding + index * ((width - padding * 2f) / (count - 1))
}

private fun renderTopologyBitmap(
    nodes: List<TopoNode>,
    inferredEdges: List<Triple<String, String, String>>,
    customEdges: List<TopologyEdgeEntity>,
    subnet: String,
): Bitmap {
    val w = 1080
    val h = 1380
    val bitmap = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
    val canvas = android.graphics.Canvas(bitmap)
    canvas.drawColor(android.graphics.Color.rgb(7, 17, 31))

    val headerPaint = Paint().apply {
        color = android.graphics.Color.WHITE
        textSize = 30f
        typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
        isAntiAlias = true
    }
    canvas.drawText("Network Topology — $subnet", 40f, 52f, headerPaint)

    val byId = nodes.associateBy { it.id }
    val linePaint = Paint().apply { strokeWidth = 4f; isAntiAlias = true }
    inferredEdges.forEach { (sId, tId, kind) ->
        val s = byId[sId]?.pos ?: return@forEach
        val t = byId[tId]?.pos ?: return@forEach
        linePaint.color = if (kind == "Verified") android.graphics.Color.rgb(16, 185, 129) else android.graphics.Color.rgb(0, 150, 200)
        canvas.drawLine(s.x, s.y, t.x, t.y, linePaint)
    }
    customEdges.forEach { edge ->
        val s = byId[edge.sourceNodeId]?.pos ?: return@forEach
        val t = byId[edge.targetNodeId]?.pos ?: return@forEach
        linePaint.color = android.graphics.Color.rgb(0, 212, 255)
        canvas.drawLine(s.x, s.y, t.x, t.y, linePaint)
    }

    val fillPaint = Paint().apply { isAntiAlias = true }
    val textPaint = Paint().apply {
        color = android.graphics.Color.WHITE
        textSize = 20f
        textAlign = Paint.Align.CENTER
        isAntiAlias = true
    }
    nodes.forEach { n ->
        fillPaint.color = n.color.toArgb()
        canvas.drawCircle(n.pos.x, n.pos.y, 26f, fillPaint)
        canvas.drawText(n.label, n.pos.x, n.pos.y + 48f, textPaint)
    }
    return bitmap
}
