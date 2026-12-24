package com.example.network

import com.example.data.local.DeviceEntity
import com.example.data.local.SecurityFindingEntity

/**
 * Evidence-based network security audit engine.
 * Never fabricates vulnerabilities — every finding cites concrete observed data.
 */
class SecurityAuditEngine {

    fun runAudit(
        liveInfo: LiveNetworkInfo,
        devices: List<DeviceEntity>,
        auditRunId: Long = System.currentTimeMillis(),
    ): List<SecurityFindingEntity> {
        val findings = mutableListOf<SecurityFindingEntity>()

        // 1. Connectivity & Internet check
        if (!liveInfo.isConnected) {
            findings.add(
                SecurityFindingEntity(
                    auditRunId = auditRunId,
                    severity = "Info",
                    category = "Connectivity",
                    title = "No Active Network Connection",
                    evidence = "Active transport is currently '${liveInfo.transportType}'.",
                    affectedTarget = "Device",
                    recommendation = "Connect to an authorized hotel Wi-Fi or Ethernet LAN and re-run the audit."
                )
            )
            return findings
        }

        if (!liveInfo.hasInternet) {
            findings.add(
                SecurityFindingEntity(
                    auditRunId = auditRunId,
                    severity = "Low",
                    category = "Connectivity",
                    title = "Local Network Has No Validated Internet Access",
                    evidence = "Transport is ${liveInfo.transportType} (${liveInfo.localIp}), but internet validation returned false.",
                    affectedTarget = liveInfo.gatewayIp,
                    recommendation = "Verify WAN uplink, ISP modem status, and DHCP gateway/DNS settings."
                )
            )
        }

        // 2. Gateway configuration check
        if (liveInfo.gatewayIp == "Unavailable") {
            findings.add(
                SecurityFindingEntity(
                    auditRunId = auditRunId,
                    severity = "Medium",
                    category = "Gateway",
                    title = "Default Gateway Not Detected",
                    evidence = "LinkProperties and Wi-Fi DHCP did not report an IPv4 default gateway.",
                    affectedTarget = liveInfo.subnetCidr,
                    recommendation = "Inspect DHCP server configuration on your router or core switch."
                )
            )
        } else {
            val gwDevice = devices.firstOrNull { it.ipAddress == liveInfo.gatewayIp || it.isGateway }
            if (gwDevice != null) {
                val gwPorts = parsePorts(gwDevice.openPorts)
                if (gwPorts.contains(23)) {
                    findings.add(
                        SecurityFindingEntity(
                            auditRunId = auditRunId,
                            severity = "High",
                            category = "Gateway",
                            title = "Telnet Port (23) Exposed on Gateway",
                            evidence = "TCP connect probe succeeded on ${gwDevice.ipAddress}:23 during LAN scan.",
                            affectedTarget = gwDevice.ipAddress,
                            recommendation = "Disable Telnet on the router and manage strictly over HTTPS or SSH."
                        )
                    )
                }
                if (gwPorts.contains(80) && !gwPorts.contains(443)) {
                    findings.add(
                        SecurityFindingEntity(
                            auditRunId = auditRunId,
                            severity = "Medium",
                            category = "Gateway",
                            title = "Gateway Exposes HTTP Without HTTPS",
                            evidence = "Observed open TCP port 80 on ${gwDevice.ipAddress} without port 443.",
                            affectedTarget = gwDevice.ipAddress,
                            recommendation = "Enable HTTPS administration and redirect/disable plain HTTP on the management interface."
                        )
                    )
                }
            }
        }

        // 3. DNS configuration check
        if (liveInfo.dnsServers.isEmpty()) {
            findings.add(
                SecurityFindingEntity(
                    auditRunId = auditRunId,
                    severity = "Medium",
                    category = "DNS",
                    title = "No DNS Servers Reported",
                    evidence = "Active interface '${liveInfo.interfaceName.ifBlank { "default" }}' has an empty DNS list.",
                    affectedTarget = liveInfo.subnetCidr,
                    recommendation = "Configure redundant internal or trusted DNS servers (e.g., gateway, 1.1.1.1, 8.8.8.8)."
                )
            )
        } else {
            val dnsText = liveInfo.dnsServers.joinToString(", ")
            if (liveInfo.dnsServers.size == 1) {
                findings.add(
                    SecurityFindingEntity(
                        auditRunId = auditRunId,
                        severity = "Low",
                        category = "DNS",
                        title = "Single DNS Server Configured",
                        evidence = "Only one DNS resolver reported: $dnsText.",
                        affectedTarget = dnsText,
                        recommendation = "Configure a secondary DNS server for failover reliability across hotel operations."
                    )
                )
            }
        }

        // 4. Unknown / untrusted devices
        if (devices.isEmpty()) {
            findings.add(
                SecurityFindingEntity(
                    auditRunId = auditRunId,
                    severity = "Info",
                    category = "Discovery",
                    title = "No LAN Scan Data Available Yet",
                    evidence = "0 devices stored in the local inventory database.",
                    affectedTarget = liveInfo.subnetCidr,
                    recommendation = "Run a LAN Network Scan first so this audit can inspect real devices and open ports."
                )
            )
        } else {
            val unknownOnline = devices.filter { it.isOnline && !it.isTrusted && !it.isLocalDevice && it.category == "Unknown" }
            if (unknownOnline.isNotEmpty()) {
                val sampleIps = unknownOnline.take(5).joinToString(", ") { it.ipAddress }
                findings.add(
                    SecurityFindingEntity(
                        auditRunId = auditRunId,
                        severity = if (unknownOnline.size >= 5) "High" else "Medium",
                        category = "Inventory",
                        title = "${unknownOnline.size} Unknown Untrusted Device(s) Online",
                        evidence = "Unclassified online hosts detected: $sampleIps${if (unknownOnline.size > 5) "…" else ""}.",
                        affectedTarget = "${unknownOnline.size} hosts",
                        recommendation = "Identify each host, assign a hotel department/category, mark authorized devices Trusted, or investigate unexpected hardware."
                    )
                )
            }

            // 5. Exposed high-risk TCP ports across discovered devices
            devices.filter { it.isOnline }.forEach { device ->
                val ports = parsePorts(device.openPorts)
                if (ports.contains(23)) {
                    findings.add(
                        SecurityFindingEntity(
                            auditRunId = auditRunId,
                            severity = "High",
                            category = "Exposed Service",
                            title = "Unencrypted Telnet (TCP 23) Open",
                            evidence = "TCP probe connected to port 23 on ${device.ipAddress} (${device.displayName}).",
                            affectedTarget = device.ipAddress,
                            recommendation = "Disable Telnet and migrate administration to SSH/HTTPS."
                        )
                    )
                }
                if (ports.contains(21)) {
                    findings.add(
                        SecurityFindingEntity(
                            auditRunId = auditRunId,
                            severity = "Medium",
                            category = "Exposed Service",
                            title = "Plain FTP Service (TCP 21) Open",
                            evidence = "TCP probe connected to port 21 on ${device.ipAddress}.",
                            affectedTarget = device.ipAddress,
                            recommendation = "Replace plain FTP with SFTP or HTTPS if credentials are transferred."
                        )
                    )
                }
                if (ports.contains(3389)) {
                    findings.add(
                        SecurityFindingEntity(
                            auditRunId = auditRunId,
                            severity = "Medium",
                            category = "Exposed Service",
                            title = "Remote Desktop (TCP 3389) Reachable on LAN",
                            evidence = "TCP probe connected to port 3389 on ${device.ipAddress}.",
                            affectedTarget = device.ipAddress,
                            recommendation = "Restrict RDP access to the IT Department VLAN and enable Network Level Authentication."
                        )
                    )
                }
                if (ports.contains(445) && !device.isTrusted) {
                    findings.add(
                        SecurityFindingEntity(
                            auditRunId = auditRunId,
                            severity = "Medium",
                            category = "Exposed Service",
                            title = "SMB File Sharing (TCP 445) on Untrusted Host",
                            evidence = "TCP port 445 responded on ${device.ipAddress} (${device.displayName}).",
                            affectedTarget = device.ipAddress,
                            recommendation = "Confirm file sharing is intentional, enforce SMBv3 signing, and verify host trust status."
                        )
                    )
                }
                if (ports.contains(554)) {
                    findings.add(
                        SecurityFindingEntity(
                            auditRunId = auditRunId,
                            severity = "Info",
                            category = "CCTV",
                            title = "RTSP Video Stream Port (554) Detected",
                            evidence = "Port 554 open on ${device.ipAddress} — likely CCTV camera or NVR.",
                            affectedTarget = device.ipAddress,
                            recommendation = "Ensure camera firmware is updated, default passwords are changed, and cameras reside on an isolated CCTV VLAN."
                        )
                    )
                }
            }

            // 6. Network segmentation check (observed mixed device types on same subnet)
            val hasCctv = devices.any { it.isOnline && (it.category == "CCTV Camera" || it.category == "NVR / DVR" || parsePorts(it.openPorts).contains(554)) }
            val hasPrinters = devices.any { it.isOnline && it.category == "Printer" }
            val hasPhones = devices.any { it.isOnline && (it.category == "Android Phone" || it.category == "iPhone") }
            if (hasCctv && (hasPrinters || hasPhones)) {
                findings.add(
                    SecurityFindingEntity(
                        auditRunId = auditRunId,
                        severity = "Medium",
                        category = "Segmentation",
                        title = "Mixed CCTV and General Devices on Same Subnet",
                        evidence = "CCTV/RTSP devices share ${liveInfo.subnetCidr} with mobile/printer/office devices.",
                        affectedTarget = liveInfo.subnetCidr,
                        recommendation = "Segment Guest Wi-Fi, Staff/Office, and CCTV & Security onto separate VLANs with firewall ACLs."
                    )
                )
            }
        }

        // 7. Android visibility limitations note (transparent informational finding)
        if (!liveInfo.arpReadable) {
            findings.add(
                SecurityFindingEntity(
                    auditRunId = auditRunId,
                    severity = "Info",
                    category = "Platform Note",
                    title = "MAC Address Neighbor Table Restricted by Android",
                    evidence = "/proc/net/arp is unreadable on this Android OS version (expected security policy on Android 10+).",
                    affectedTarget = "Local Scanner",
                    recommendation = "For full MAC/VLAN auditing, pair mobile scans with your router/switch DHCP lease table or managed controller."
                )
            )
        }

        return findings
    }

    private fun parsePorts(raw: String): Set<Int> {
        if (raw.isBlank()) return emptySet()
        return raw.split(",").mapNotNull { it.trim().toIntOrNull() }.toSet()
    }
}
