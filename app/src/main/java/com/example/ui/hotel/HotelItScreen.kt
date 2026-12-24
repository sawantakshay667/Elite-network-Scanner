package com.example.ui.hotel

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
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.Build
import androidx.compose.material.icons.outlined.Business
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material.icons.outlined.Edit
import androidx.compose.material.icons.outlined.FileDownload
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material.icons.outlined.Videocam
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExposedDropdownMenuBox
import androidx.compose.material3.ExposedDropdownMenuDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.MenuAnchorType
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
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
import com.example.data.local.CctvCameraEntity
import com.example.data.local.DepartmentEntity
import com.example.data.local.DeviceCategories
import com.example.data.local.DeviceEntity
import com.example.data.local.HotelAssetEntity
import com.example.data.local.MaintenanceLogEntity
import com.example.ui.components.EmptyStatePanel
import com.example.ui.components.NoticeBanner
import com.example.ui.components.StatusPill
import com.example.ui.components.deviceCategoryIcon
import com.example.ui.components.formatTimestamp
import com.example.ui.theme.LocalSemanticColors
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun HotelItScreen(
    assets: List<HotelAssetEntity>,
    departments: List<DepartmentEntity>,
    devices: List<DeviceEntity>,
    cameras: List<CctvCameraEntity>,
    maintenanceLogs: List<MaintenanceLogEntity>,
    isCheckingCctv: Boolean,
    initialTab: Int = 0, // 0=Assets, 1=Departments, 2=CCTV
    onSaveAsset: (HotelAssetEntity) -> Unit,
    onDeleteAsset: (HotelAssetEntity) -> Unit,
    onAddMaintenanceLog: (MaintenanceLogEntity) -> Unit,
    onDeleteMaintenanceLog: (MaintenanceLogEntity) -> Unit,
    onSaveDepartment: (DepartmentEntity) -> Unit,
    onSaveCamera: (CctvCameraEntity) -> Unit,
    onDeleteCamera: (CctvCameraEntity) -> Unit,
    onCheckAllCameras: () -> Unit,
    onExportAssetReport: (String) -> Unit,
    onExportCctvReport: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    val semantic = LocalSemanticColors.current
    var selectedTab by remember(initialTab) { mutableIntStateOf(initialTab) }
    var searchQuery by remember { mutableStateOf("") }
    var deptFilter by remember { mutableStateOf("All") }

    var editingAsset by remember { mutableStateOf<HotelAssetEntity?>(null) }
    var showAssetDialog by remember { mutableStateOf(false) }
    var logsAsset by remember { mutableStateOf<HotelAssetEntity?>(null) }

    var editingCamera by remember { mutableStateOf<CctvCameraEntity?>(null) }
    var showCameraDialog by remember { mutableStateOf(false) }
    var showDeptDialog by remember { mutableStateOf(false) }

    val tabLabels = listOf("IT Assets", "Departments", "CCTV")

    Scaffold(
        modifier = modifier.fillMaxSize(),
        containerColor = MaterialTheme.colorScheme.background,
        floatingActionButton = {
            FloatingActionButton(
                onClick = {
                    when (selectedTab) {
                        0 -> {
                            editingAsset = null
                            showAssetDialog = true
                        }
                        1 -> showDeptDialog = true
                        2 -> {
                            editingCamera = null
                            showCameraDialog = true
                        }
                    }
                },
                containerColor = MaterialTheme.colorScheme.primary,
                contentColor = MaterialTheme.colorScheme.onPrimary,
                modifier = Modifier.testTag("hotel_it_fab")
            ) {
                Icon(
                    imageVector = Icons.Outlined.Add,
                    contentDescription = when (selectedTab) {
                        0 -> "Add IT Asset"
                        1 -> "Add Department"
                        else -> "Add CCTV Camera"
                    }
                )
            }
        }
    ) { innerPadding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
        ) {
            // Header
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 14.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "Hotel IT Manager",
                        style = MaterialTheme.typography.headlineMedium,
                        color = MaterialTheme.colorScheme.onBackground
                    )
                    Text(
                        text = "${assets.size} assets • ${departments.size} departments • ${cameras.size} cameras",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                if (selectedTab == 0) {
                    IconButton(onClick = { onExportAssetReport("CSV") }) {
                        Icon(
                            imageVector = Icons.Outlined.FileDownload,
                            contentDescription = "Export asset CSV",
                            tint = MaterialTheme.colorScheme.primary
                        )
                    }
                } else if (selectedTab == 2) {
                    IconButton(
                        onClick = onCheckAllCameras,
                        enabled = !isCheckingCctv && cameras.isNotEmpty()
                    ) {
                        if (isCheckingCctv) {
                            CircularProgressIndicator(modifier = Modifier.size(20.dp), strokeWidth = 2.dp)
                        } else {
                            Icon(
                                imageVector = Icons.Outlined.Refresh,
                                contentDescription = "Check camera availability",
                                tint = MaterialTheme.colorScheme.primary
                            )
                        }
                    }
                }
            }

            // Segmented tabs
            SingleChoiceSegmentedButtonRow(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp)
            ) {
                tabLabels.forEachIndexed { idx, label ->
                    SegmentedButton(
                        shape = SegmentedButtonDefaults.itemShape(index = idx, count = tabLabels.size),
                        onClick = { selectedTab = idx },
                        selected = selectedTab == idx,
                        modifier = Modifier.testTag("hotel_tab_$idx")
                    ) {
                        Text(label, maxLines = 1)
                    }
                }
            }

            Spacer(modifier = Modifier.height(10.dp))

            when (selectedTab) {
                0 -> {
                    // Assets tab
                    OutlinedTextField(
                        value = searchQuery,
                        onValueChange = { searchQuery = it },
                        placeholder = { Text("Search asset code, name, brand, serial, IP…") },
                        leadingIcon = { Icon(Icons.Outlined.Search, contentDescription = null) },
                        singleLine = true,
                        shape = RoundedCornerShape(14.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp)
                    )
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState())
                            .padding(horizontal = 16.dp, vertical = 8.dp),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        FilterChip(
                            selected = deptFilter == "All",
                            onClick = { deptFilter = "All" },
                            label = { Text("All") }
                        )
                        departments.forEach { dep ->
                            FilterChip(
                                selected = deptFilter == dep.name,
                                onClick = { deptFilter = dep.name },
                                label = { Text(dep.name) }
                            )
                        }
                    }

                    val filtered = remember(assets, searchQuery, deptFilter) {
                        val q = searchQuery.trim().lowercase()
                        assets.filter { a ->
                            (deptFilter == "All" || a.department == deptFilter) &&
                                (q.isEmpty() ||
                                    a.assetCode.lowercase().contains(q) ||
                                    a.name.lowercase().contains(q) ||
                                    a.brand.lowercase().contains(q) ||
                                    a.model.lowercase().contains(q) ||
                                    a.serialNumber.lowercase().contains(q) ||
                                    a.ipAddress.lowercase().contains(q))
                        }
                    }

                    LazyColumn(
                        modifier = Modifier.weight(1f),
                        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, bottom = 92.dp, top = 4.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        if (filtered.isEmpty()) {
                            item {
                                EmptyStatePanel(
                                    icon = Icons.Outlined.Business,
                                    title = "No IT Assets Recorded",
                                    description = "Add routers, switches, POS terminals, PCs, printers, or promote discovered devices directly from the LAN Scanner.",
                                    actionLabel = "Add First Asset",
                                    onAction = {
                                        editingAsset = null
                                        showAssetDialog = true
                                    }
                                )
                            }
                        } else {
                            items(filtered, key = { it.id }) { asset ->
                                val logCount = maintenanceLogs.count { it.assetId == asset.id }
                                AssetCard(
                                    asset = asset,
                                    logCount = logCount,
                                    onEdit = {
                                        editingAsset = asset
                                        showAssetDialog = true
                                    },
                                    onLogs = { logsAsset = asset },
                                    onDelete = { onDeleteAsset(asset) }
                                )
                            }
                        }
                    }
                }
                1 -> {
                    // Departments tab
                    LazyColumn(
                        modifier = Modifier.weight(1f),
                        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, bottom = 92.dp, top = 4.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        items(departments, key = { it.name }) { dept ->
                            val devCount = devices.count { it.department == dept.name }
                            val assetCount = assets.count { it.department == dept.name }
                            Surface(
                                modifier = Modifier.fillMaxWidth(),
                                shape = RoundedCornerShape(16.dp),
                                color = MaterialTheme.colorScheme.surfaceContainer,
                                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.6f)),
                                onClick = {
                                    deptFilter = dept.name
                                    selectedTab = 0
                                }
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
                                            .background(MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.65f)),
                                        contentAlignment = Alignment.Center
                                    ) {
                                        Icon(
                                            imageVector = Icons.Outlined.Business,
                                            contentDescription = null,
                                            tint = MaterialTheme.colorScheme.primary
                                        )
                                    }
                                    Spacer(modifier = Modifier.width(12.dp))
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(
                                            text = dept.name,
                                            style = MaterialTheme.typography.titleSmall,
                                            fontWeight = FontWeight.SemiBold,
                                            color = MaterialTheme.colorScheme.onSurface
                                        )
                                        if (dept.description.isNotBlank()) {
                                            Text(
                                                text = dept.description,
                                                style = MaterialTheme.typography.bodySmall,
                                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                                maxLines = 2,
                                                overflow = TextOverflow.Ellipsis
                                            )
                                        }
                                    }
                                    Spacer(modifier = Modifier.width(8.dp))
                                    Column(horizontalAlignment = Alignment.End) {
                                        Text(
                                            text = "$assetCount assets",
                                            style = MaterialTheme.typography.labelSmall,
                                            color = MaterialTheme.colorScheme.primary,
                                            fontWeight = FontWeight.SemiBold
                                        )
                                        Text(
                                            text = "$devCount LAN",
                                            style = MaterialTheme.typography.bodySmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
                else -> {
                    // CCTV tab
                    LazyColumn(
                        modifier = Modifier.weight(1f),
                        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, bottom = 92.dp, top = 4.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        item {
                            NoticeBanner(
                                text = "Authorized inventory monitoring only. Availability checks verify TCP/RTSP/HTTP reachability without bypassing authentication."
                            )
                        }
                        if (cameras.isNotEmpty()) {
                            item {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    OutlinedButton(
                                        onClick = onCheckAllCameras,
                                        enabled = !isCheckingCctv,
                                        modifier = Modifier.weight(1f)
                                    ) {
                                        Text(if (isCheckingCctv) "Checking…" else "Check All Status")
                                    }
                                    OutlinedButton(
                                        onClick = { onExportCctvReport("PDF") },
                                        modifier = Modifier.weight(1f)
                                    ) {
                                        Text("Export PDF")
                                    }
                                }
                            }
                        }
                        if (cameras.isEmpty()) {
                            item {
                                EmptyStatePanel(
                                    icon = Icons.Outlined.Videocam,
                                    title = "No CCTV or NVR Devices Added",
                                    description = "Track authorized IP cameras, NVRs, and DVRs by floor and location with live reachability checks.",
                                    actionLabel = "Add Camera / NVR",
                                    onAction = {
                                        editingCamera = null
                                        showCameraDialog = true
                                    }
                                )
                            }
                        } else {
                            items(cameras, key = { it.id }) { cam ->
                                Surface(
                                    modifier = Modifier.fillMaxWidth(),
                                    shape = RoundedCornerShape(16.dp),
                                    color = MaterialTheme.colorScheme.surfaceContainer,
                                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.6f)),
                                    onClick = {
                                        editingCamera = cam
                                        showCameraDialog = true
                                    }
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
                                                .background((if (cam.isOnline) semantic.online else semantic.offline).copy(alpha = 0.14f)),
                                            contentAlignment = Alignment.Center
                                        ) {
                                            Icon(
                                                imageVector = Icons.Outlined.Videocam,
                                                contentDescription = null,
                                                tint = if (cam.isOnline) semantic.online else semantic.offline
                                            )
                                        }
                                        Spacer(modifier = Modifier.width(12.dp))
                                        Column(modifier = Modifier.weight(1f)) {
                                            Row(
                                                verticalAlignment = Alignment.CenterVertically,
                                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                                            ) {
                                                Text(
                                                    text = cam.name,
                                                    style = MaterialTheme.typography.titleSmall,
                                                    fontWeight = FontWeight.SemiBold,
                                                    maxLines = 1,
                                                    overflow = TextOverflow.Ellipsis,
                                                    modifier = Modifier.weight(1f, fill = false)
                                                )
                                                StatusPill(
                                                    label = if (cam.isOnline) "ONLINE" else "OFFLINE",
                                                    color = if (cam.isOnline) semantic.online else semantic.offline,
                                                    backgroundColor = if (cam.isOnline) semantic.onlineBg else semantic.offlineBg
                                                )
                                            }
                                            Text(
                                                text = "${cam.ipAddress} • ${cam.deviceRole}${if (cam.floor.isNotBlank()) " • ${cam.floor}" else ""}",
                                                style = MaterialTheme.typography.labelMedium,
                                                color = MaterialTheme.colorScheme.onSurfaceVariant
                                            )
                                            Text(
                                                text = buildString {
                                                    if (cam.location.isNotBlank()) append("${cam.location} • ")
                                                    append("Last online: ${formatTimestamp(cam.lastOnlineAt)}")
                                                },
                                                style = MaterialTheme.typography.bodySmall,
                                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis
                                            )
                                        }
                                        IconButton(onClick = { onDeleteCamera(cam) }) {
                                            Icon(
                                                imageVector = Icons.Outlined.DeleteOutline,
                                                contentDescription = "Delete camera",
                                                tint = MaterialTheme.colorScheme.error
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    if (showAssetDialog) {
        AssetFormDialog(
            initial = editingAsset,
            departments = departments.map { it.name },
            onDismiss = { showAssetDialog = false },
            onSave = {
                onSaveAsset(it)
                showAssetDialog = false
            }
        )
    }

    if (showCameraDialog) {
        CameraFormDialog(
            initial = editingCamera,
            onDismiss = { showCameraDialog = false },
            onSave = {
                onSaveCamera(it)
                showCameraDialog = false
            }
        )
    }

    if (showDeptDialog) {
        DepartmentFormDialog(
            onDismiss = { showDeptDialog = false },
            onSave = {
                onSaveDepartment(it)
                showDeptDialog = false
            }
        )
    }

    logsAsset?.let { asset ->
        val sheetLogs = maintenanceLogs.filter { it.assetId == asset.id }
        val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
        ModalBottomSheet(
            onDismissRequest = { logsAsset = null },
            sheetState = sheetState,
            containerColor = MaterialTheme.colorScheme.surface
        ) {
            MaintenanceLogsSheet(
                asset = asset,
                logs = sheetLogs,
                onAddLog = onAddMaintenanceLog,
                onDeleteLog = onDeleteMaintenanceLog
            )
        }
    }
}

@Composable
private fun AssetCard(
    asset: HotelAssetEntity,
    logCount: Int,
    onEdit: () -> Unit,
    onLogs: () -> Unit,
    onDelete: () -> Unit,
) {
    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(16.dp),
        color = MaterialTheme.colorScheme.surfaceContainer,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.6f))
    ) {
        Column(modifier = Modifier.padding(14.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(
                    modifier = Modifier
                        .size(40.dp)
                        .clip(RoundedCornerShape(10.dp))
                        .background(MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.6f)),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = deviceCategoryIcon(asset.deviceType),
                        contentDescription = asset.deviceType,
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(20.dp)
                    )
                }
                Spacer(modifier = Modifier.width(12.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = asset.name,
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        text = "${asset.assetCode} • ${asset.department}",
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.primary
                    )
                }
                IconButton(onClick = onEdit) {
                    Icon(Icons.Outlined.Edit, contentDescription = "Edit asset")
                }
                IconButton(onClick = onDelete) {
                    Icon(Icons.Outlined.DeleteOutline, contentDescription = "Delete asset", tint = MaterialTheme.colorScheme.error)
                }
            }
            Spacer(modifier = Modifier.height(6.dp))
            Text(
                text = listOfNotNull(
                    asset.brand.takeIf { it.isNotBlank() },
                    asset.model.takeIf { it.isNotBlank() },
                    asset.ipAddress.takeIf { it.isNotBlank() },
                    asset.floor.takeIf { it.isNotBlank() }?.let { "Floor $it" },
                    asset.room.takeIf { it.isNotBlank() }?.let { "Rm $it" }
                ).joinToString(" • ").ifBlank { asset.deviceType },
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            if (asset.warrantyExpiry.isNotBlank()) {
                Text(
                    text = "Warranty Expiry: ${asset.warrantyExpiry}",
                    style = MaterialTheme.typography.bodySmall,
                    color = LocalSemanticColors.current.warning
                )
            }
            Spacer(modifier = Modifier.height(8.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedButton(onClick = onLogs) {
                    Icon(Icons.Outlined.Build, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(modifier = Modifier.width(6.dp))
                    Text("Maintenance ($logCount)")
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun AssetFormDialog(
    initial: HotelAssetEntity?,
    departments: List<String>,
    onDismiss: () -> Unit,
    onSave: (HotelAssetEntity) -> Unit,
) {
    var code by remember { mutableStateOf(initial?.assetCode ?: "IT-${System.currentTimeMillis() % 10000}") }
    var name by remember { mutableStateOf(initial?.name ?: "") }
    var brand by remember { mutableStateOf(initial?.brand ?: "") }
    var model by remember { mutableStateOf(initial?.model ?: "") }
    var serial by remember { mutableStateOf(initial?.serialNumber ?: "") }
    var ip by remember { mutableStateOf(initial?.ipAddress ?: "") }
    var mac by remember { mutableStateOf(initial?.macAddress ?: "") }
    var deviceType by remember { mutableStateOf(initial?.deviceType ?: "Desktop") }
    var department by remember { mutableStateOf(initial?.department ?: departments.firstOrNull() ?: "IT Department") }
    var floor by remember { mutableStateOf(initial?.floor ?: "") }
    var room by remember { mutableStateOf(initial?.room ?: "") }
    var purchaseDate by remember { mutableStateOf(initial?.purchaseDate ?: "") }
    var installDate by remember { mutableStateOf(initial?.installationDate ?: "") }
    var warranty by remember { mutableStateOf(initial?.warrantyExpiry ?: "") }
    var vendor by remember { mutableStateOf(initial?.vendor ?: "") }
    var notes by remember { mutableStateOf(initial?.notes ?: "") }
    var typeExpanded by remember { mutableStateOf(false) }
    var deptExpanded by remember { mutableStateOf(false) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(if (initial == null) "Add IT Asset" else "Edit IT Asset") },
        text = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                OutlinedTextField(code, { code = it }, label = { Text("Asset ID *") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                OutlinedTextField(name, { name = it }, label = { Text("Asset Name *") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(brand, { brand = it }, label = { Text("Brand") }, singleLine = true, modifier = Modifier.weight(1f))
                    OutlinedTextField(model, { model = it }, label = { Text("Model") }, singleLine = true, modifier = Modifier.weight(1f))
                }
                OutlinedTextField(serial, { serial = it }, label = { Text("Serial Number") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(ip, { ip = it }, label = { Text("IP Address") }, singleLine = true, modifier = Modifier.weight(1f))
                    OutlinedTextField(mac, { mac = it }, label = { Text("MAC") }, singleLine = true, modifier = Modifier.weight(1f))
                }

                ExposedDropdownMenuBox(expanded = typeExpanded, onExpandedChange = { typeExpanded = it }) {
                    OutlinedTextField(
                        value = deviceType,
                        onValueChange = {},
                        readOnly = true,
                        label = { Text("Device Type") },
                        trailingIcon = { ExposedDropdownMenuDefaults.TrailingIcon(expanded = typeExpanded) },
                        modifier = Modifier.menuAnchor(MenuAnchorType.PrimaryNotEditable).fillMaxWidth()
                    )
                    ExposedDropdownMenu(expanded = typeExpanded, onDismissRequest = { typeExpanded = false }) {
                        DeviceCategories.ALL.forEach { t ->
                            DropdownMenuItem(text = { Text(t) }, onClick = { deviceType = t; typeExpanded = false })
                        }
                    }
                }

                ExposedDropdownMenuBox(expanded = deptExpanded, onExpandedChange = { deptExpanded = it }) {
                    OutlinedTextField(
                        value = department,
                        onValueChange = {},
                        readOnly = true,
                        label = { Text("Department") },
                        trailingIcon = { ExposedDropdownMenuDefaults.TrailingIcon(expanded = deptExpanded) },
                        modifier = Modifier.menuAnchor(MenuAnchorType.PrimaryNotEditable).fillMaxWidth()
                    )
                    ExposedDropdownMenu(expanded = deptExpanded, onDismissRequest = { deptExpanded = false }) {
                        departments.forEach { d ->
                            DropdownMenuItem(text = { Text(d) }, onClick = { department = d; deptExpanded = false })
                        }
                    }
                }

                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(floor, { floor = it }, label = { Text("Floor") }, singleLine = true, modifier = Modifier.weight(1f))
                    OutlinedTextField(room, { room = it }, label = { Text("Room / Area") }, singleLine = true, modifier = Modifier.weight(1f))
                }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(purchaseDate, { purchaseDate = it }, label = { Text("Purchase Date") }, singleLine = true, modifier = Modifier.weight(1f))
                    OutlinedTextField(installDate, { installDate = it }, label = { Text("Install Date") }, singleLine = true, modifier = Modifier.weight(1f))
                }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(warranty, { warranty = it }, label = { Text("Warranty Exp.") }, singleLine = true, modifier = Modifier.weight(1f))
                    OutlinedTextField(vendor, { vendor = it }, label = { Text("Vendor") }, singleLine = true, modifier = Modifier.weight(1f))
                }
                OutlinedTextField(notes, { notes = it }, label = { Text("Notes") }, minLines = 2, modifier = Modifier.fillMaxWidth())
            }
        },
        confirmButton = {
            Button(
                enabled = code.isNotBlank() && name.isNotBlank(),
                onClick = {
                    onSave(
                        HotelAssetEntity(
                            id = initial?.id ?: 0L,
                            assetCode = code.trim(),
                            name = name.trim(),
                            brand = brand.trim(),
                            model = model.trim(),
                            serialNumber = serial.trim(),
                            ipAddress = ip.trim(),
                            macAddress = mac.trim().uppercase(),
                            deviceType = deviceType,
                            department = department,
                            floor = floor.trim(),
                            room = room.trim(),
                            purchaseDate = purchaseDate.trim(),
                            installationDate = installDate.trim(),
                            warrantyExpiry = warranty.trim(),
                            vendor = vendor.trim(),
                            notes = notes.trim(),
                        )
                    )
                }
            ) { Text("Save") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } }
    )
}

@Composable
private fun CameraFormDialog(
    initial: CctvCameraEntity?,
    onDismiss: () -> Unit,
    onSave: (CctvCameraEntity) -> Unit,
) {
    var name by remember { mutableStateOf(initial?.name ?: "") }
    var ip by remember { mutableStateOf(initial?.ipAddress ?: "") }
    var mac by remember { mutableStateOf(initial?.macAddress ?: "") }
    var role by remember { mutableStateOf(initial?.deviceRole ?: "IP Camera") }
    var floor by remember { mutableStateOf(initial?.floor ?: "") }
    var location by remember { mutableStateOf(initial?.location ?: "") }
    var brand by remember { mutableStateOf(initial?.brand ?: "") }
    var rtsp by remember { mutableStateOf((initial?.rtspPort ?: 554).toString()) }
    var http by remember { mutableStateOf((initial?.httpPort ?: 80).toString()) }
    var notes by remember { mutableStateOf(initial?.notes ?: "") }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(if (initial == null) "Add CCTV / NVR" else "Edit CCTV / NVR") },
        text = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                OutlinedTextField(name, { name = it }, label = { Text("Camera / NVR Name *") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                OutlinedTextField(ip, { ip = it }, label = { Text("IP Address *") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                OutlinedTextField(mac, { mac = it }, label = { Text("MAC Address") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    listOf("IP Camera", "NVR", "DVR").forEach { option ->
                        FilterChip(selected = role == option, onClick = { role = option }, label = { Text(option) })
                    }
                }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(floor, { floor = it }, label = { Text("Floor") }, singleLine = true, modifier = Modifier.weight(1f))
                    OutlinedTextField(brand, { brand = it }, label = { Text("Brand") }, singleLine = true, modifier = Modifier.weight(1f))
                }
                OutlinedTextField(location, { location = it }, label = { Text("Location (e.g. Lobby East)") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(rtsp, { rtsp = it }, label = { Text("RTSP Port") }, singleLine = true, modifier = Modifier.weight(1f))
                    OutlinedTextField(http, { http = it }, label = { Text("HTTP Port") }, singleLine = true, modifier = Modifier.weight(1f))
                }
                OutlinedTextField(notes, { notes = it }, label = { Text("Notes") }, minLines = 2, modifier = Modifier.fillMaxWidth())
            }
        },
        confirmButton = {
            Button(
                enabled = name.isNotBlank() && ip.isNotBlank(),
                onClick = {
                    onSave(
                        CctvCameraEntity(
                            id = initial?.id ?: 0L,
                            name = name.trim(),
                            ipAddress = ip.trim(),
                            macAddress = mac.trim().uppercase(),
                            deviceRole = role,
                            floor = floor.trim(),
                            location = location.trim(),
                            brand = brand.trim(),
                            rtspPort = rtsp.toIntOrNull() ?: 554,
                            httpPort = http.toIntOrNull() ?: 80,
                            isOnline = initial?.isOnline ?: false,
                            lastLatencyMs = initial?.lastLatencyMs ?: -1L,
                            lastOnlineAt = initial?.lastOnlineAt ?: 0L,
                            lastCheckedAt = initial?.lastCheckedAt ?: 0L,
                            notes = notes.trim(),
                        )
                    )
                }
            ) { Text("Save") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } }
    )
}

@Composable
private fun DepartmentFormDialog(
    onDismiss: () -> Unit,
    onSave: (DepartmentEntity) -> Unit,
) {
    var name by remember { mutableStateOf("") }
    var floorRange by remember { mutableStateOf("") }
    var description by remember { mutableStateOf("") }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Add Department") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(name, { name = it }, label = { Text("Department Name *") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                OutlinedTextField(floorRange, { floorRange = it }, label = { Text("Floor / Wing") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                OutlinedTextField(description, { description = it }, label = { Text("Description") }, minLines = 2, modifier = Modifier.fillMaxWidth())
            }
        },
        confirmButton = {
            Button(
                enabled = name.isNotBlank(),
                onClick = {
                    onSave(
                        DepartmentEntity(
                            name = name.trim(),
                            floorRange = floorRange.trim(),
                            description = description.trim(),
                            isDefault = false
                        )
                    )
                }
            ) { Text("Save") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } }
    )
}

@Composable
private fun MaintenanceLogsSheet(
    asset: HotelAssetEntity,
    logs: List<MaintenanceLogEntity>,
    onAddLog: (MaintenanceLogEntity) -> Unit,
    onDeleteLog: (MaintenanceLogEntity) -> Unit,
) {
    val today = remember { SimpleDateFormat("yyyy-MM-dd", Locale.US).format(Date()) }
    var date by remember { mutableStateOf(today) }
    var technician by remember { mutableStateOf("") }
    var summary by remember { mutableStateOf("") }
    var cost by remember { mutableStateOf("") }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 20.dp, vertical = 10.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Text("Maintenance History", style = MaterialTheme.typography.titleLarge)
        Text("${asset.name} (${asset.assetCode})", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.primary)
        HorizontalDivider(color = MaterialTheme.colorScheme.outline.copy(alpha = 0.4f))

        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedTextField(date, { date = it }, label = { Text("Date") }, singleLine = true, modifier = Modifier.weight(1f))
            OutlinedTextField(cost, { cost = it }, label = { Text("Cost") }, singleLine = true, modifier = Modifier.weight(1f))
        }
        OutlinedTextField(technician, { technician = it }, label = { Text("Technician / Vendor") }, singleLine = true, modifier = Modifier.fillMaxWidth())
        OutlinedTextField(summary, { summary = it }, label = { Text("Work Performed *") }, minLines = 2, modifier = Modifier.fillMaxWidth())
        Button(
            onClick = {
                onAddLog(
                    MaintenanceLogEntity(
                        assetId = asset.id,
                        date = date.trim().ifBlank { today },
                        technician = technician.trim(),
                        summary = summary.trim(),
                        cost = cost.trim()
                    )
                )
                summary = ""
                cost = ""
            },
            enabled = summary.isNotBlank(),
            modifier = Modifier.fillMaxWidth()
        ) {
            Text("Add Maintenance Record")
        }

        if (logs.isEmpty()) {
            Text("No maintenance records yet.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        } else {
            logs.forEach { log ->
                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = MaterialTheme.colorScheme.surfaceContainer,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier.padding(12.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(log.summary, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Medium)
                            Text(
                                "${log.date}${if (log.technician.isNotBlank()) " • ${log.technician}" else ""}${if (log.cost.isNotBlank()) " • ${log.cost}" else ""}",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        IconButton(onClick = { onDeleteLog(log) }) {
                            Icon(Icons.Outlined.DeleteOutline, contentDescription = "Delete log", tint = MaterialTheme.colorScheme.error)
                        }
                    }
                }
            }
        }
        Spacer(modifier = Modifier.height(20.dp))
    }
}
