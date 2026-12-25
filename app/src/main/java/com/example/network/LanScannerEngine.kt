package com.example.network

import android.content.Context
import android.net.wifi.WifiManager
import android.os.Build
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.channelFlow
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withTimeoutOrNull
import java.io.ByteArrayOutputStream
import java.io.File
import java.net.ConnectException
import java.net.DatagramPacket
import java.net.DatagramSocket
import java.net.InetAddress
import java.net.InetSocketAddress
import java.net.Socket
import java.net.SocketTimeoutException
import java.util.Locale
import java.util.concurrent.ConcurrentHashMap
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
    val activeSessionId: Long = 0L,
)

private data class TcpProbeResult(
    val alive: Boolean,
    val isOpen: Boolean,
    val rttMs: Long,
    val method: String = "",
)

private data class NetbiosInfo(
    val hostname: String,
    val macAddress: String,
    val rttMs: Long,
)

private data class MulticastHint(
    val ip: String,
    val method: String,
    val hint: String = "",
)

class LanScannerEngine(
    private val context: Context,
    private val networkInfoProvider: NetworkInfoProvider,
) {
    // Expanded port list covering mobile, desktop, Apple, router, printer, CCTV, IoT, and media devices
    private val allServicePorts = listOf(
        80, 443, 62078, 554, 445, 135, 139, 22, 53,
        8080, 8443, 9100, 8000, 8008, 8009, 7000, 5000,
        5357, 631, 3389, 32400
    )

    // Fast ports used for quick TCP connect / TCP RST liveness detection (Angry IP Scanner style)
    private val fastDiscoveryPorts = listOf(80, 443, 62078, 445)

    private val mdnsServices = listOf(
        "_services._dns-sd._udp.local",
        "_http._tcp.local",
        "_airplay._tcp.local",
        "_googlecast._tcp.local",
        "_ipp._tcp.local",
        "_smb._tcp.local",
        "_companion-link._tcp.local",
        "_workstation._tcp.local",
        "_raop._tcp.local",
        "_hap._tcp.local",
    )

    private val pingTimeRegex = Regex("time[=<]([0-9.]+)\\s*ms", RegexOption.IGNORE_CASE)
    private val localNameRegex = Regex("[A-Za-z0-9][A-Za-z0-9_-]{1,31}\\.local", RegexOption.IGNORE_CASE)
    private val ipNeighRegex = Regex("^(\\d+\\.\\d+\\.\\d+\\.\\d+)\\s+.*lladdr\\s+([0-9a-fA-F:]{17})\\s+(\\S+)")

    fun scanSubnet(
        timeoutMs: Int = 350,
        concurrency: Int = 48,
    ): Flow<ScanProgress> = channelFlow {
        val info = networkInfoProvider.readLiveNetworkInfo()
        if (!info.isConnected || info.localIp == "Unavailable") {
            send(
                ScanProgress(
                    isRunning = false,
                    completed = false,
                    statusMessage = "No active local network detected",
                    error = "Connect to a Wi-Fi or Ethernet LAN to discover local devices."
                )
            )
            return@channelFlow
        }

        if (info.transportType == "Cellular") {
            send(
                ScanProgress(
                    isRunning = false,
                    completed = false,
                    statusMessage = "Cellular network detected",
                    error = "LAN discovery requires a Wi-Fi or Ethernet connection."
                )
            )
            return@channelFlow
        }

        val targetIps = buildTargetIpList(info.localIp, info.prefixLength)
        if (targetIps.isEmpty()) {
            send(
                ScanProgress(
                    isRunning = false,
                    completed = false,
                    statusMessage = "Could not compute subnet range",
                    error = "Invalid local IPv4 address (${info.localIp})."
                )
            )
            return@channelFlow
        }

        val targetSet = targetIps.toHashSet()
        val total = targetIps.size
        val effectiveTimeout = timeoutMs.coerceIn(180, 1000)
        val emittedIps = ConcurrentHashMap.newKeySet<String>()
        val multicastHints = ConcurrentHashMap<String, MutableList<MulticastHint>>()
        val neighborMap = ConcurrentHashMap<String, String>()
        val scannedCounter = AtomicInteger(0)
        val foundCounter = AtomicInteger(0)

        send(
            ScanProgress(
                isRunning = true,
                progress = 0.02f,
                scannedHosts = 0,
                totalHosts = total,
                statusMessage = "Waking LAN via SSDP, mDNS & UDP broadcast…",
                arpAccessible = false,
            )
        )

        val multicastLock = acquireMulticastLock()
        try {
            // Phase 1: Parallel multicast / broadcast wake-up (populates Wi-Fi sleeping hosts & neighbor table)
            coroutineScope {
                launch(Dispatchers.IO) {
                    runSsdpDiscovery(targetSet, multicastHints)
                }
                launch(Dispatchers.IO) {
                    runMdnsDiscovery(targetSet, multicastHints)
                }
                launch(Dispatchers.IO) {
                    sendUdpWakeUpSweep(targetIps)
                }
            }

            // Phase 2: Pre-sweep neighbor table snapshot (/proc/net/arp + ip neigh show)
            readAllNeighborEntries().forEach { (ip, mac) ->
                if (targetSet.contains(ip)) neighborMap[ip] = mac
            }
            val arpAccessible = neighborMap.isNotEmpty()

            send(
                ScanProgress(
                    isRunning = true,
                    progress = 0.08f,
                    scannedHosts = 0,
                    totalHosts = total,
                    statusMessage = "Probing ${info.subnetCidr} via ICMP, TCP RST, NetBIOS & mDNS…",
                    arpAccessible = arpAccessible,
                )
            )

            // Phase 3: High-concurrency multi-probe host sweep (Angry IP Scanner style)
            val semaphore = Semaphore(concurrency.coerceIn(8, 64))
            coroutineScope {
                targetIps.forEach { ip ->
                    launch(Dispatchers.IO) {
                        semaphore.withPermit {
                            val isLocal = ip == info.localIp
                            val isGateway = ip == info.gatewayIp
                            val host = if (isLocal) {
                                DiscoveredHost(
                                    ipAddress = ip,
                                    macAddress = neighborMap[ip].orEmpty(),
                                    hostname = safeLocalHostname(ip),
                                    vendor = Build.MANUFACTURER.replaceFirstChar { it.uppercase() },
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
                                    arpMac = neighborMap[ip].orEmpty(),
                                    hints = multicastHints[ip].orEmpty(),
                                    isGateway = isGateway,
                                    timeoutMs = effectiveTimeout,
                                )
                            }

                            val scanned = scannedCounter.incrementAndGet()
                            val emitted = if (host != null && emittedIps.add(ip)) {
                                foundCounter.incrementAndGet()
                                host
                            } else {
                                null
                            }
                            val found = foundCounter.get()
                            if (emitted != null || scanned % 4 == 0 || scanned == total) {
                                send(
                                    ScanProgress(
                                        isRunning = true,
                                        progress = (0.08f + 0.87f * (scanned.toFloat() / total.toFloat())).coerceIn(0f, 0.96f),
                                        scannedHosts = scanned,
                                        totalHosts = total,
                                        currentIp = ip,
                                        foundCount = found,
                                        statusMessage = if (emitted != null) "Found ${emitted.ipAddress} (${emitted.discoveryMethod})" else "Scanning $ip ($scanned/$total)",
                                        latestHost = emitted,
                                        arpAccessible = arpAccessible,
                                    )
                                )
                            }
                        }
                    }
                }
            }

            // Phase 4: Re-read neighbor tables after sweep to catch silent hosts that answered ARP/ICMP
            val postNeighbors = readAllNeighborEntries()
            val newlyRevealed = postNeighbors.filter { (ip, mac) ->
                targetSet.contains(ip) && !emittedIps.contains(ip) && isValidMac(mac)
            }
            newlyRevealed.forEach { (ip, mac) ->
                if (emittedIps.add(ip)) {
                    val nb = queryNetbios(ip, 250)
                    val hostName = nb?.hostname?.ifBlank { resolveReverseHostname(ip) } ?: resolveReverseHostname(ip)
                    val finalMac = mac.ifBlank { nb?.macAddress.orEmpty() }
                    val vendor = if (finalMac.isNotBlank()) OuiDatabase.lookupVendor(finalMac) else ""
                    val host = DiscoveredHost(
                        ipAddress = ip,
                        macAddress = finalMac,
                        hostname = hostName,
                        vendor = vendor,
                        inferredCategory = inferCategory(
                            isGateway = ip == info.gatewayIp,
                            openPorts = emptyList(),
                            vendor = vendor,
                            hostname = hostName,
                            hintText = multicastHints[ip].orEmpty().joinToString(" ") { it.hint }
                        ),
                        openPorts = emptyList(),
                        responseTimeMs = nb?.rttMs ?: -1L,
                        discoveryMethod = "Neighbor Table",
                        isGateway = ip == info.gatewayIp,
                        isLocalDevice = false,
                    )
                    val found = foundCounter.incrementAndGet()
                    send(
                        ScanProgress(
                            isRunning = true,
                            progress = 0.98f,
                            scannedHosts = total,
                            totalHosts = total,
                            currentIp = ip,
                            foundCount = found,
                            statusMessage = "Found $ip via neighbor cache",
                            latestHost = host,
                            arpAccessible = true,
                        )
                    )
                }
            }

            val finalCount = foundCounter.get()
            val finalArpOk = arpAccessible || postNeighbors.isNotEmpty()
            send(
                ScanProgress(
                    isRunning = false,
                    progress = 1f,
                    scannedHosts = total,
                    totalHosts = total,
                    foundCount = finalCount,
                    statusMessage = "Scan complete — $finalCount active host(s) discovered",
                    completed = true,
                    arpAccessible = finalArpOk,
                )
            )
        } finally {
            releaseMulticastLock(multicastLock)
        }
    }.flowOn(Dispatchers.IO)

    private suspend fun probeHost(
        ip: String,
        arpMac: String,
        hints: List<MulticastHint>,
        isGateway: Boolean,
        timeoutMs: Int,
    ): DiscoveredHost? {
        val openPorts = linkedSetOf<Int>()
        val methods = linkedSetOf<String>()
        var bestRttMs = Long.MAX_VALUE
        var alive = false
        var macAddress = arpMac
        var hostname = ""

        // Add any pre-sweep multicast discovery hits (SSDP / mDNS)
        if (hints.isNotEmpty()) {
            alive = true
            hints.forEach { h ->
                methods.add(h.method)
                if (hostname.isBlank() && h.hint.contains(".local", ignoreCase = true)) {
                    hostname = h.hint.substringBefore(".local").ifBlank { h.hint }
                }
            }
        }

        // Neighbor cache entry already proves host is on LAN
        if (isValidMac(macAddress)) {
            alive = true
            methods.add("ARP/Neighbor")
        }

        // 1. Fast TCP Ping (connect OR TCP RST / ECONNREFUSED — Angry IP Scanner TCPPinger technique)
        val fastProbeTimeout = timeoutMs.coerceIn(180, 320)
        for (port in fastDiscoveryPorts) {
            val res = tcpPing(ip, port, fastProbeTimeout)
            if (res.alive) {
                alive = true
                methods.add(res.method)
                if (res.isOpen) openPorts.add(port)
                if (res.rttMs in 1 until bestRttMs) bestRttMs = res.rttMs
                break // Confirmed alive; full port scan happens below
            }
        }

        // 2. ICMP Ping via /system/bin/ping (works via unprivileged ping socket on Android)
        if (!alive || bestRttMs == Long.MAX_VALUE) {
            val icmpRtt = icmpPingMs(ip, 1)
            if (icmpRtt != null && icmpRtt >= 0) {
                alive = true
                methods.add("ICMP Ping")
                if (icmpRtt < bestRttMs) bestRttMs = icmpRtt
            }
        }

        // 3. Direct NetBIOS Name Service (UDP 137) wildcard query — finds Windows, Samba, NAS, printers + MAC
        if (!alive || hostname.isBlank() || !isValidMac(macAddress)) {
            val nb = queryNetbios(ip, timeoutMs.coerceIn(220, 420))
            if (nb != null) {
                alive = true
                methods.add("NetBIOS")
                if (nb.rttMs in 1 until bestRttMs) bestRttMs = nb.rttMs
                if (hostname.isBlank() && nb.hostname.isNotBlank()) hostname = nb.hostname
                if (!isValidMac(macAddress) && isValidMac(nb.macAddress)) macAddress = nb.macAddress
            }
        }

        // 4. InetAddress.isReachable fallback
        if (!alive) {
            val start = System.nanoTime()
            val reach = try {
                withTimeoutOrNull(timeoutMs.toLong() + 120L) {
                    InetAddress.getByName(ip).isReachable(timeoutMs)
                } ?: false
            } catch (e: CancellationException) {
                throw e
            } catch (_: Throwable) {
                false
            }
            if (reach) {
                alive = true
                methods.add("Reachable")
                bestRttMs = ((System.nanoTime() - start) / 1_000_000L).coerceAtLeast(1L)
            }
        }

        if (!alive && !isGateway) return null

        // 5. Expanded service port scan ONLY on confirmed alive hosts (fast & thorough)
        val serviceTimeout = timeoutMs.coerceIn(150, 280)
        for (port in allServicePorts) {
            if (openPorts.contains(port)) continue
            val res = tcpPing(ip, port, serviceTimeout)
            if (res.isOpen) {
                openPorts.add(port)
                methods.add("TCP Open")
                if (res.rttMs in 1 until bestRttMs) bestRttMs = res.rttMs
            }
        }

        // 6. Reverse DNS fallback if hostname is still unknown
        if (hostname.isBlank()) {
            hostname = resolveReverseHostname(ip)
        }

        val hintText = hints.joinToString(" ") { it.hint }
        val vendor = if (isValidMac(macAddress)) {
            OuiDatabase.lookupVendor(macAddress)
        } else {
            inferVendorFromHint(hintText, hostname)
        }
        val category = inferCategory(
            isGateway = isGateway,
            openPorts = openPorts.toList(),
            vendor = vendor,
            hostname = hostname,
            hintText = hintText,
        )

        return DiscoveredHost(
            ipAddress = ip,
            macAddress = if (isValidMac(macAddress)) macAddress else "",
            hostname = hostname,
            vendor = vendor,
            inferredCategory = category,
            openPorts = openPorts.sorted(),
            responseTimeMs = if (bestRttMs == Long.MAX_VALUE) -1L else bestRttMs.coerceAtLeast(1L),
            discoveryMethod = methods.joinToString(" + ").ifBlank { if (isGateway) "Gateway Route" else "Probe" },
            isGateway = isGateway,
            isLocalDevice = false,
        )
    }

    /**
     * Angry IP Scanner style TCP ping:
     * - Successful connect -> alive + open port.
     * - ConnectException with ECONNREFUSED ("Connection refused") -> alive via TCP RST!
     * - SocketTimeoutException / ENETUNREACH / EHOSTUNREACH -> not proven alive.
     */
    private fun tcpPing(ip: String, port: Int, timeoutMs: Int): TcpProbeResult {
        val start = System.nanoTime()
        return try {
            Socket().use { socket ->
                socket.tcpNoDelay = true
                socket.connect(InetSocketAddress(ip, port), timeoutMs)
            }
            val rtt = ((System.nanoTime() - start) / 1_000_000L).coerceAtLeast(1L)
            TcpProbeResult(alive = true, isOpen = true, rttMs = rtt, method = "TCP Open")
        } catch (e: ConnectException) {
            val msg = e.message.orEmpty()
            if (msg.contains("ECONNREFUSED", ignoreCase = true) ||
                msg.contains("Connection refused", ignoreCase = true)
            ) {
                val rtt = ((System.nanoTime() - start) / 1_000_000L).coerceAtLeast(1L)
                TcpProbeResult(alive = true, isOpen = false, rttMs = rtt, method = "TCP RST")
            } else {
                TcpProbeResult(alive = false, isOpen = false, rttMs = -1L)
            }
        } catch (_: SocketTimeoutException) {
            TcpProbeResult(alive = false, isOpen = false, rttMs = -1L)
        } catch (_: Throwable) {
            TcpProbeResult(alive = false, isOpen = false, rttMs = -1L)
        }
    }

    private fun icmpPingMs(ip: String, timeoutSeconds: Int): Long? {
        var process: Process? = null
        return try {
            process = ProcessBuilder("/system/bin/ping", "-c", "1", "-W", timeoutSeconds.toString(), ip)
                .redirectErrorStream(true)
                .start()
            val output = process.inputStream.bufferedReader().use { it.readText() }
            val exitCode = process.waitFor()
            if (exitCode == 0) {
                val match = pingTimeRegex.find(output)
                val parsed = match?.groupValues?.getOrNull(1)?.toDoubleOrNull()?.toLong()
                (parsed ?: 1L).coerceAtLeast(1L)
            } else {
                null
            }
        } catch (e: CancellationException) {
            throw e
        } catch (_: Throwable) {
            null
        } finally {
            process?.destroy()
        }
    }

    private fun runSsdpDiscovery(
        targetSet: Set<String>,
        hints: ConcurrentHashMap<String, MutableList<MulticastHint>>,
    ) {
        var socket: DatagramSocket? = null
        try {
            socket = DatagramSocket().apply {
                soTimeout = 250
                broadcast = true
            }
            val ssdpRequest = (
                "M-SEARCH * HTTP/1.1\r\n" +
                    "HOST: 239.255.255.250:1900\r\n" +
                    "MAN: \"ssdp:discover\"\r\n" +
                    "MX: 1\r\n" +
                    "ST: ssdp:all\r\n\r\n"
                ).toByteArray(Charsets.UTF_8)
            val addr = InetAddress.getByName("239.255.255.250")
            val packet = DatagramPacket(ssdpRequest, ssdpRequest.size, addr, 1900)
            repeat(2) {
                socket.send(packet)
            }

            val deadline = System.currentTimeMillis() + 1200L
            val buf = ByteArray(2048)
            while (System.currentTimeMillis() < deadline) {
                try {
                    val resp = DatagramPacket(buf, buf.size)
                    socket.receive(resp)
                    val ip = resp.address?.hostAddress ?: continue
                    if (!targetSet.contains(ip)) continue
                    val body = String(resp.data, 0, resp.length, Charsets.UTF_8)
                    val serverLine = body.lineSequence()
                        .firstOrNull { it.startsWith("SERVER:", ignoreCase = true) }
                        ?.substringAfter(":")?.trim().orEmpty()
                    val stLine = body.lineSequence()
                        .firstOrNull { it.startsWith("ST:", ignoreCase = true) }
                        ?.substringAfter(":")?.trim().orEmpty()
                    hints.getOrPut(ip) { mutableListOf() }.add(
                        MulticastHint(ip, "SSDP", "$serverLine $stLine".trim())
                    )
                } catch (_: SocketTimeoutException) {
                    // Continue waiting until deadline
                }
            }
        } catch (e: CancellationException) {
            throw e
        } catch (_: Throwable) {
            // Best-effort discovery; continue scan regardless
        } finally {
            socket?.close()
        }
    }

    private fun runMdnsDiscovery(
        targetSet: Set<String>,
        hints: ConcurrentHashMap<String, MutableList<MulticastHint>>,
    ) {
        var socket: DatagramSocket? = null
        try {
            socket = DatagramSocket().apply {
                soTimeout = 200
                reuseAddress = true
            }
            val mdnsAddr = InetAddress.getByName("224.0.0.251")
            mdnsServices.forEach { service ->
                val query = buildMdnsPtrQuery(service)
                try {
                    socket.send(DatagramPacket(query, query.size, mdnsAddr, 5353))
                } catch (_: Throwable) {
                    // Ignore single send failures
                }
            }

            val deadline = System.currentTimeMillis() + 1200L
            val buf = ByteArray(4096)
            while (System.currentTimeMillis() < deadline) {
                try {
                    val resp = DatagramPacket(buf, buf.size)
                    socket.receive(resp)
                    val ip = resp.address?.hostAddress ?: continue
                    if (!targetSet.contains(ip)) continue
                    val ascii = String(resp.data, 0, resp.length, Charsets.ISO_8859_1)
                        .replace(Regex("[^\\x20-\\x7E]"), " ")
                    val foundName = localNameRegex.find(ascii)?.value.orEmpty()
                    hints.getOrPut(ip) { mutableListOf() }.add(
                        MulticastHint(ip, "mDNS", foundName)
                    )
                } catch (_: SocketTimeoutException) {
                    // Keep listening until deadline
                }
            }
        } catch (e: CancellationException) {
            throw e
        } catch (_: Throwable) {
            // Best-effort discovery
        } finally {
            socket?.close()
        }
    }

    private fun buildMdnsPtrQuery(serviceName: String): ByteArray {
        val out = ByteArrayOutputStream()
        // Header: ID=0, Flags=0, QDCOUNT=1, AN/NS/AR=0
        out.write(byteArrayOf(0x00, 0x00, 0x00, 0x00, 0x00, 0x01, 0x00, 0x00, 0x00, 0x00, 0x00, 0x00))
        serviceName.split(".").forEach { label ->
            val bytes = label.toByteArray(Charsets.UTF_8)
            out.write(bytes.size)
            out.write(bytes)
        }
        out.write(0x00) // terminator
        out.write(byteArrayOf(0x00, 0x0C)) // PTR
        out.write(byteArrayOf(0x00, 0x01)) // IN
        return out.toByteArray()
    }

    private fun sendUdpWakeUpSweep(targetIps: List<String>) {
        var socket: DatagramSocket? = null
        try {
            socket = DatagramSocket().apply { broadcast = true }
            val payload = byteArrayOf(0x00)
            targetIps.forEach { ip ->
                try {
                    val addr = InetAddress.getByName(ip)
                    socket.send(DatagramPacket(payload, payload.size, addr, 137))
                } catch (_: Throwable) {
                    // Ignore unreachable single packet
                }
            }
        } catch (e: CancellationException) {
            throw e
        } catch (_: Throwable) {
            // Best-effort wake-up
        } finally {
            socket?.close()
        }
    }

    /**
     * Direct RFC 1002 NetBIOS Node Status (NBSTAT) wildcard query on UDP port 137.
     * Discovers Windows PCs, NAS/Samba servers, routers, and printers, returning real hostname + MAC.
     */
    private fun queryNetbios(ip: String, timeoutMs: Int): NetbiosInfo? {
        var socket: DatagramSocket? = null
        return try {
            socket = DatagramSocket().apply { soTimeout = timeoutMs }
            val request = byteArrayOf(
                0x82.toByte(), 0x28, 0x00, 0x00, 0x00, 0x01,
                0x00, 0x00, 0x00, 0x00, 0x00, 0x00,
                0x20,
                // First-level encoded '*' + 15 null bytes => "CK" + 30 'A's
                0x43, 0x4B,
                0x41, 0x41, 0x41, 0x41, 0x41, 0x41, 0x41, 0x41, 0x41, 0x41,
                0x41, 0x41, 0x41, 0x41, 0x41, 0x41, 0x41, 0x41, 0x41, 0x41,
                0x41, 0x41, 0x41, 0x41, 0x41, 0x41, 0x41, 0x41, 0x41, 0x41,
                0x00,
                0x00, 0x21, // NBSTAT
                0x00, 0x01  // IN
            )
            val start = System.nanoTime()
            val target = InetAddress.getByName(ip)
            socket.send(DatagramPacket(request, request.size, target, 137))

            val buf = ByteArray(1024)
            val response = DatagramPacket(buf, buf.size)
            socket.receive(response)
            val rtt = ((System.nanoTime() - start) / 1_000_000L).coerceAtLeast(1L)
            parseNetbiosResponse(response.data, response.length, rtt)
        } catch (e: CancellationException) {
            throw e
        } catch (_: Throwable) {
            null
        } finally {
            socket?.close()
        }
    }

    private fun parseNetbiosResponse(data: ByteArray, length: Int, rttMs: Long): NetbiosInfo? {
        if (length < 57) return null
        val numNames = data[56].toInt() and 0xFF
        var offset = 57
        var hostName = ""
        for (i in 0 until numNames) {
            if (offset + 18 > length) break
            val name = String(data, offset, 15, Charsets.US_ASCII).trim()
            val suffix = data[offset + 15].toInt() and 0xFF
            val flags = ((data[offset + 16].toInt() and 0xFF) shl 8) or (data[offset + 17].toInt() and 0xFF)
            val isGroup = (flags and 0x8000) != 0
            if (!isGroup && name.isNotBlank() && (suffix == 0x00 || suffix == 0x20)) {
                if (hostName.isBlank() || suffix == 0x00) hostName = name
            }
            offset += 18
        }
        val mac = if (offset + 6 <= length) {
            (0 until 6).joinToString(":") { idx ->
                String.format(Locale.US, "%02X", data[offset + idx].toInt() and 0xFF)
            }
        } else {
            ""
        }
        return NetbiosInfo(
            hostname = hostName,
            macAddress = if (isValidMac(mac)) mac else "",
            rttMs = rttMs,
        )
    }

    private fun readAllNeighborEntries(): Map<String, String> {
        val map = mutableMapOf<String, String>()
        // Source 1: /proc/net/arp (works on Android 9 and older / permissive builds)
        try {
            val file = File("/proc/net/arp")
            if (file.exists() && file.canRead()) {
                file.useLines { lines ->
                    lines.drop(1).forEach { line ->
                        val cols = line.trim().split(Regex("\\s+"))
                        if (cols.size >= 4) {
                            val ip = cols[0]
                            val mac = cols[3].uppercase(Locale.US)
                            if (NetworkInfoProvider.isValidIpv4(ip) && isValidMac(mac)) {
                                map[ip] = mac
                            }
                        }
                    }
                }
            }
        } catch (_: Throwable) {
            // SELinux may restrict /proc/net/arp on Android 10+
        }

        // Source 2: /system/bin/ip neigh show
        var process: Process? = null
        try {
            process = ProcessBuilder("/system/bin/ip", "neigh", "show")
                .redirectErrorStream(true)
                .start()
            process.inputStream.bufferedReader().useLines { lines ->
                lines.forEach { line ->
                    val match = ipNeighRegex.find(line.trim()) ?: return@forEach
                    val ip = match.groupValues[1]
                    val mac = match.groupValues[2].uppercase(Locale.US)
                    val state = match.groupValues[3].uppercase(Locale.US)
                    if (NetworkInfoProvider.isValidIpv4(ip) &&
                        isValidMac(mac) &&
                        state != "FAILED" &&
                        state != "INCOMPLETE"
                    ) {
                        map[ip] = mac
                    }
                }
            }
            process.waitFor()
        } catch (_: Throwable) {
            // Restricted on some Android versions
        } finally {
            process?.destroy()
        }
        return map
    }

    private fun acquireMulticastLock(): WifiManager.MulticastLock? {
        return try {
            val wifiManager = context.applicationContext.getSystemService(Context.WIFI_SERVICE) as? WifiManager
            wifiManager?.createMulticastLock("EliteScannerMulticastLock")?.apply {
                setReferenceCounted(false)
                acquire()
            }
        } catch (_: Throwable) {
            null
        }
    }

    private fun releaseMulticastLock(lock: WifiManager.MulticastLock?) {
        try {
            if (lock?.isHeld == true) lock.release()
        } catch (_: Throwable) {
            // Safe ignore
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
        val model = "${Build.MANUFACTURER} ${Build.MODEL}".trim()
        return if (model.isNotBlank()) model else ip
    }

    private fun isValidMac(mac: String): Boolean =
        mac.length == 17 && mac != "00:00:00:00:00:00"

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

    private fun inferVendorFromHint(hintText: String, hostname: String): String {
        val combined = "$hintText $hostname".lowercase(Locale.US)
        return when {
            combined.contains("samsung") || combined.contains("galaxy") -> "Samsung"
            combined.contains("apple") || combined.contains("iphone") || combined.contains("ipad") ||
                combined.contains("macbook") || combined.contains("airplay") -> "Apple"
            combined.contains("google") || combined.contains("chromecast") || combined.contains("pixel") -> "Google"
            combined.contains("xiaomi") || combined.contains("redmi") -> "Xiaomi"
            combined.contains("sony") || combined.contains("bravia") -> "Sony"
            combined.contains("lg") || combined.contains("webos") -> "LG"
            combined.contains("tp-link") || combined.contains("tplink") -> "TP-Link"
            combined.contains("hikvision") -> "Hikvision"
            combined.contains("dahua") -> "Dahua"
            combined.contains("synology") -> "Synology"
            combined.contains("epson") -> "Epson"
            combined.contains("canon") -> "Canon"
            combined.contains("brother") -> "Brother"
            combined.contains("hp ") || combined.contains("hewlett") -> "HP"
            combined.contains("roku") -> "Roku"
            combined.contains("amazon") || combined.contains("echo") -> "Amazon"
            else -> ""
        }
    }

    private fun inferCategory(
        isGateway: Boolean,
        openPorts: List<Int>,
        vendor: String,
        hostname: String,
        hintText: String = "",
    ): String {
        val v = vendor.lowercase(Locale.US)
        val h = "$hostname $hintText".lowercase(Locale.US)
        return when {
            isGateway -> "Router"
            openPorts.contains(554) || v.contains("hikvision") || v.contains("dahua") ||
                v.contains("axis") || v.contains("uniview") || v.contains("hanwha") ||
                h.contains("cam") || h.contains("nvr") || h.contains("dvr") -> {
                if (h.contains("nvr") || h.contains("dvr") || openPorts.contains(8000)) "NVR / DVR"
                else "CCTV Camera"
            }
            openPorts.contains(9100) || openPorts.contains(631) || v.contains("epson") || v.contains("canon") ||
                v.contains("brother") || v.contains("kyocera") || h.contains("printer") || h.contains("_ipp") -> "Printer"
            v.contains("ubiquiti") || v.contains("aruba") || v.contains("ruckus") ||
                h.contains("ap-") || h.contains("unifi") -> "Wi-Fi Access Point"
            v.contains("cisco") || v.contains("mikrotik") || v.contains("fortinet") ||
                h.contains("switch") -> "Network Switch"
            openPorts.contains(62078) || h.contains("iphone") || h.contains("ipad") -> "iPhone"
            h.contains("macbook") || h.contains("imac") || h.contains("laptop") -> "Laptop"
            h.contains("android") || h.contains("pixel") || h.contains("galaxy") || h.contains("xiaomi") ||
                h.contains("oneplus") || h.contains("oppo") || h.contains("vivo") || h.contains("realme") -> "Android Phone"
            (openPorts.contains(445) && openPorts.contains(22)) || v.contains("synology") ||
                v.contains("qnap") || h.contains("srv") || h.contains("server") || h.contains("nas") -> "Server"
            openPorts.contains(8008) || openPorts.contains(8009) || openPorts.contains(7000) ||
                openPorts.contains(32400) || v.contains("lg") || v.contains("sony") || v.contains("roku") ||
                h.contains("bravia") || h.contains("tv") || h.contains("chromecast") || h.contains("webos") ||
                h.contains("dial") -> "Smart TV"
            v.contains("espressif") || v.contains("raspberry") || v.contains("amazon") ||
                h.contains("echo") || h.contains("esp") || h.contains("iot") -> "IoT Device"
            openPorts.contains(445) || openPorts.contains(135) || openPorts.contains(139) ||
                openPorts.contains(3389) || openPorts.contains(5357) ||
                v.contains("dell") || v.contains("lenovo") || v.contains("hp") || h.contains("desktop") ||
                h.contains("win-") || h.contains("pc") -> "Desktop"
            openPorts.contains(53) && (openPorts.contains(80) || openPorts.contains(443)) -> "Router"
            openPorts.contains(22) -> "Server"
            else -> "Unknown"
        }
    }
}
