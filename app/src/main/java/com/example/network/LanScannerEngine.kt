package com.example.network

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withTimeoutOrNull
import java.io.File
import java.net.InetAddress
import java.net.InetSocketAddress
import java.net.Socket
import java.util.concurrent.atomic.AtomicInteger

data class DiscoveredHost(
    val ipAddress: String,
    val macAddress: String,
    val hostname: String,
    val vendor: String,
    val inferredCategory: String,
    val openPorts: List<Int>,
    val responseTimeMs: Long,
    val discoveryMethod: String,
    val isGateway: Boolean,
    val isLocalDevice: Boolean,
)

data class ScanProgress(
    val isRunning: Boolean = false,
    val progress: Float = 0f,
    val scannedHosts: Int = 0,
    val totalHosts: Int = 0,
    val currentIp: String = "",
    val foundCount: Int = 0,
    val statusMessage: String = "Ready to scan",
    val latestHost: DiscoveredHost? = null,
    val completed: Boolean = false,
    val error: String? = null,
    val arpAccessible: Boolean = false,
)

class LanScannerEngine(private val networkInfoProvider: NetworkInfoProvider) {

    // Balanced port list for fast LAN discovery + device classification
    private val probePorts = listOf(80, 443, 554, 22, 445, 53, 8080, 9100, 62078, 8000)

    fun scanSubnet(
        timeoutMs: Int = 350,
        concurrency: Int = 32,
    ): Flow<ScanProgress> = flow {
        val info = networkInfoProvider.readLiveNetworkInfo()
        if (!info.isConnected || info.localIp == "Unavailable") {
            emit(
                ScanProgress(
                    isRunning = false,
                    completed = false,
                    statusMessage = "No active local network detected",
                    error = "Connect to a Wi-Fi or Ethernet LAN to discover local devices."
                )
            )
            return@flow
        }

        if (info.transportType == "Cellular") {
            emit(
                ScanProgress(
                    isRunning = false,
                    completed = false,
                    statusMessage = "Cellular network detected",
                    error = "LAN discovery requires a Wi-Fi or Ethernet connection."
                )
            )
            return@flow
        }

        val targetIps = buildTargetIpList(info.localIp, info.prefixLength)
        if (targetIps.isEmpty()) {
            emit(
                ScanProgress(
                    isRunning = false,
                    completed = false,
                    statusMessage = "Could not compute subnet range",
                    error = "Invalid local IPv4 address (${info.localIp})."
                )
            )
            return@flow
        }

        val arpMap = readArpNeighborTable()
        val arpAccessible = arpMap.isNotEmpty()
        val total = targetIps.size

        emit(
            ScanProgress(
                isRunning = true,
                progress = 0f,
                scannedHosts = 0,
                totalHosts = total,
                statusMessage = "Scanning ${info.subnetCidr} ($total hosts)...",
                arpAccessible = arpAccessible,
            )
        )

        val scannedCounter = AtomicInteger(0)
        val foundCounter = AtomicInteger(0)
        val semaphore = Semaphore(concurrency.coerceIn(8, 64))

        // Always include local device + gateway immediately
        val resultsChannel = kotlinx.coroutines.channels.Channel<ScanProgress>(
            capacity = kotlinx.coroutines.channels.Channel.UNLIMITED
        )

        coroutineScope {
            val job = targetIps.map { ip ->
                async(Dispatchers.IO) {
                    semaphore.withPermit {
                        val isLocal = ip == info.localIp
                        val isGateway = ip == info.gatewayIp
                        val host = if (isLocal) {
                            DiscoveredHost(
                                ipAddress = ip,
                                macAddress = "",
                                hostname = safeLocalHostname(ip),
                                vendor = android.os.Build.MANUFACTURER.replaceFirstChar { it.uppercase() },
                                inferredCategory = "Android Phone",
                                openPorts = emptyList(),
                                responseTimeMs = 1L,
                                discoveryMethod = "Local Interface",
                                isGateway = false,
                                isLocalDevice = true,
                            )
                        } else {
                            probeHost(
                                ip = ip,
                                arpMac = arpMap[ip].orEmpty(),
                                isGateway = isGateway,
                                timeoutMs = timeoutMs.coerceIn(150, 1200)
                            )
                        }

                        val scanned = scannedCounter.incrementAndGet()
                        val found = if (host != null) foundCounter.incrementAndGet() else foundCounter.get()
                        if (host != null || scanned % 6 == 0 || scanned == total) {
                            resultsChannel.trySend(
                                ScanProgress(
                                    isRunning = true,
                                    progress = scanned.toFloat() / total.toFloat(),
                                    scannedHosts = scanned,
                                    totalHosts = total,
                                    currentIp = ip,
                                    foundCount = found,
                                    statusMessage = if (host != null) "Found ${host.ipAddress}" else "Probing $ip",
                                    latestHost = host,
                                    arpAccessible = arpAccessible,
                                )
                            )
                        }
                    }
                }
            }

            // Launch drain collector while probes run
            val collector = async {
                for (update in resultsChannel) {
                    emit(update)
                }
            }

            try {
                job.awaitAll()
            } catch (e: CancellationException) {
                resultsChannel.close()
                throw e
            } finally {
                resultsChannel.close()
            }
            collector.await()
        }

        val finalCount = foundCounter.get()
        emit(
            ScanProgress(
                isRunning = false,
                progress = 1f,
                scannedHosts = total,
                totalHosts = total,
                foundCount = finalCount,
                statusMessage = "Scan complete — $finalCount active host(s) discovered",
                completed = true,
                arpAccessible = arpAccessible,
            )
        )
    }.flowOn(Dispatchers.IO)

    private suspend fun probeHost(
        ip: String,
        arpMac: String,
        isGateway: Boolean,
        timeoutMs: Int,
    ): DiscoveredHost? {
        val openPorts = mutableListOf<Int>()
        var bestRttMs = Long.MAX_VALUE
        var reachable = false
        val methods = mutableListOf<String>()

        // 1. Check TCP probe ports quickly
        for (port in probePorts) {
            val rtt = tcpConnectTimeMs(ip, port, timeoutMs)
            if (rtt >= 0) {
                reachable = true
                openPorts.add(port)
                if (rtt < bestRttMs) bestRttMs = rtt
            }
        }
        if (openPorts.isNotEmpty()) {
            methods.add("TCP Probe")
        }

        // 2. Fallback: InetAddress reachability probe (ICMP / TCP echo port 7)
        if (!reachable) {
            val start = System.nanoTime()
            val isReach = try {
                withTimeoutOrNull(timeoutMs.toLong() + 100L) {
                    InetAddress.getByName(ip).isReachable(timeoutMs)
                } ?: false
            } catch (_: Throwable) {
                false
            }
            if (isReach) {
                reachable = true
                bestRttMs = ((System.nanoTime() - start) / 1_000_000L).coerceAtLeast(1L)
                methods.add("Reachable")
            }
        }

        // 3. Neighbor table entry confirms presence if valid MAC exists
        if (arpMac.isNotBlank() && arpMac != "00:00:00:00:00:00") {
            reachable = true
            methods.add("ARP Table")
        }

        if (!reachable && !isGateway) return null

        val resolvedHost = resolveReverseHostname(ip)
        val vendor = if (arpMac.isNotBlank()) OuiDatabase.lookupVendor(arpMac) else ""
        val category = inferCategory(
            isGateway = isGateway,
            openPorts = openPorts,
            vendor = vendor,
            hostname = resolvedHost
        )

        return DiscoveredHost(
            ipAddress = ip,
            macAddress = arpMac,
            hostname = resolvedHost,
            vendor = vendor,
            inferredCategory = category,
            openPorts = openPorts,
            responseTimeMs = if (bestRttMs == Long.MAX_VALUE) -1L else bestRttMs.coerceAtLeast(1L),
            discoveryMethod = methods.joinToString(" + ").ifBlank { if (isGateway) "Gateway Route" else "Probe" },
            isGateway = isGateway,
            isLocalDevice = false,
        )
    }

    private fun tcpConnectTimeMs(ip: String, port: Int, timeoutMs: Int): Long {
        val start = System.nanoTime()
        return try {
            Socket().use { socket ->
                socket.connect(InetSocketAddress(ip, port), timeoutMs)
            }
            ((System.nanoTime() - start) / 1_000_000L).coerceAtLeast(1L)
        } catch (_: Throwable) {
            -1L
        }
    }

    private fun resolveReverseHostname(ip: String): String {
        return try {
            val addr = InetAddress.getByName(ip)
            val canonical = addr.canonicalHostName
            if (canonical.isNullOrBlank() || canonical == ip) "" else canonical
        } catch (_: Throwable) {
            ""
        }
    }

    private fun safeLocalHostname(ip: String): String {
        val model = "${android.os.Build.MANUFACTURER} ${android.os.Build.MODEL}".trim()
        return if (model.isNotBlank()) model else ip
    }

    private fun readArpNeighborTable(): Map<String, String> {
        val map = mutableMapOf<String, String>()
        try {
            val file = File("/proc/net/arp")
            if (!file.exists() || !file.canRead()) return emptyMap()
            file.useLines { lines ->
                lines.drop(1).forEach { line ->
                    val cols = line.trim().split(Regex("\\s+"))
                    if (cols.size >= 4) {
                        val ip = cols[0]
                        val mac = cols[3].uppercase()
                        if (NetworkInfoProvider.isValidIpv4(ip) && mac != "00:00:00:00:00:00" && mac.length == 17) {
                            map[ip] = mac
                        }
                    }
                }
            }
        } catch (_: Throwable) {
            // Android 10+ restricts /proc/net/arp for non-system apps via SELinux
        }
        return map
    }

    private fun buildTargetIpList(localIp: String, prefixLength: Int): List<String> {
        val ipLong = NetworkInfoProvider.ipToLong(localIp) ?: return emptyList()
        // For huge hotel subnets (e.g., /16 or /20), safely focus on the device's /24 segment (254 hosts)
        val effectivePrefix = prefixLength.coerceIn(24, 30)
        val mask = (0xFFFFFFFFL shl (32 - effectivePrefix)) and 0xFFFFFFFFL
        val network = ipLong and mask
        val broadcast = network or (mask.inv() and 0xFFFFFFFFL)
        val hostCount = (broadcast - network - 1).coerceIn(0, 510)
        return (1..hostCount).map { offset ->
            NetworkInfoProvider.longToIp(network + offset)
        }
    }

    private fun inferCategory(
        isGateway: Boolean,
        openPorts: List<Int>,
        vendor: String,
        hostname: String,
    ): String {
        val v = vendor.lowercase()
        val h = hostname.lowercase()
        return when {
            isGateway -> "Router"
            openPorts.contains(554) || v.contains("hikvision") || v.contains("dahua") ||
                v.contains("axis") || v.contains("uniview") || v.contains("hanwha") ||
                h.contains("cam") || h.contains("nvr") || h.contains("dvr") -> {
                if (h.contains("nvr") || h.contains("dvr") || openPorts.contains(8000)) "NVR / DVR"
                else "CCTV Camera"
            }
            openPorts.contains(9100) || v.contains("epson") || v.contains("canon") ||
                v.contains("brother") || v.contains("kyocera") || h.contains("printer") -> "Printer"
            v.contains("ubiquiti") || v.contains("aruba") || v.contains("ruckus") ||
                h.contains("ap-") || h.contains("unifi") -> "Wi-Fi Access Point"
            v.contains("cisco") || v.contains("mikrotik") || v.contains("fortinet") ||
                h.contains("switch") -> "Network Switch"
            openPorts.contains(62078) || h.contains("iphone") -> "iPhone"
            h.contains("android") || h.contains("pixel") || h.contains("galaxy") -> "Android Phone"
            openPorts.contains(445) && openPorts.contains(22) || v.contains("synology") ||
                v.contains("qnap") || h.contains("srv") || h.contains("server") -> "Server"
            v.contains("lg ") || v.contains("sony") || h.contains("bravia") || h.contains("tv") -> "Smart TV"
            v.contains("espressif") || v.contains("raspberry") -> "IoT Device"
            openPorts.contains(445) || v.contains("dell") || v.contains("lenovo") || v.contains("hp") -> "Desktop"
            openPorts.contains(53) && (openPorts.contains(80) || openPorts.contains(443)) -> "Router"
            openPorts.contains(22) -> "Server"
            else -> "Unknown"
        }
    }
}
