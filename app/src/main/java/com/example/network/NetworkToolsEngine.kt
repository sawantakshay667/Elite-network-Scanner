package com.example.network

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.BufferedReader
import java.io.InputStreamReader
import java.net.ConnectException
import java.net.DatagramPacket
import java.net.DatagramSocket
import java.net.Inet4Address
import java.net.InetAddress
import java.net.InetSocketAddress
import java.net.Socket
import java.net.SocketTimeoutException
import java.util.Locale
import java.util.concurrent.TimeUnit
import kotlin.coroutines.coroutineContext
import kotlin.math.abs
import kotlin.math.sqrt

data class PortScanResult(
    val port: Int,
    val isOpen: Boolean,
    val service: String,
    val latencyMs: Long,
    val state: String = if (isOpen) "OPEN" else "CLOSED",
)

data class SubnetCalculation(
    val inputIp: String,
    val prefixLength: Int,
    val subnetMask: String,
    val wildcardMask: String,
    val networkAddress: String,
    val broadcastAddress: String,
    val firstUsableIp: String,
    val lastUsableIp: String,
    val totalAddresses: Long,
    val usableHosts: Long,
    val ipClass: String,
    val scope: String,
)

data class SpeedTestResult(
    val downloadMbps: Double,
    val latencyMs: Long,
    val bytesTransferred: Long,
    val durationMs: Long,
    val note: String,
)

data class LatencyStats(
    val target: String,
    val samplesMs: List<Long>,
    val sent: Int,
    val received: Int,
    val minMs: Long,
    val avgMs: Double,
    val maxMs: Long,
    val jitterMs: Double,
    val packetLossPct: Double,
    val method: String,
)

class NetworkToolsEngine(private val networkInfoProvider: NetworkInfoProvider) {

    private val httpClient = OkHttpClient.Builder()
        .connectTimeout(8, TimeUnit.SECONDS)
        .readTimeout(15, TimeUnit.SECONDS)
        .retryOnConnectionFailure(true)
        .build()

    // 1. Ping (real ICMP via /system/bin/ping with accurate TCP open/RST fallback)
    suspend fun runPing(target: String, count: Int = 4): String = withContext(Dispatchers.IO) {
        val cleaned = normalizeHostInput(target)
        if (!NetworkInfoProvider.isValidHostnameOrIp(cleaned)) {
            return@withContext "Invalid hostname or IP address: '$target'"
        }
        val safeCount = count.coerceIn(1, 10)
        val (exitCode, systemOutput) = executeSafeCommand(
            listOf("/system/bin/ping", "-c", "$safeCount", "-W", "2", cleaned),
            timeoutSeconds = (safeCount * 3L + 5L).coerceAtMost(35L)
        )
        val icmpBlocked = systemOutput.isBlank() ||
            systemOutput.contains("not permitted", ignoreCase = true) ||
            systemOutput.contains("permission denied", ignoreCase = true) ||
            systemOutput.contains("socket:", ignoreCase = true)

        if (!icmpBlocked) {
            return@withContext systemOutput
        }

        // Fallback: per-probe ICMP/TCP open+RST/isReachable RTT measurement
        val sb = StringBuilder()
        sb.appendLine("ICMP binary restricted (exit $exitCode) — using TCP Open/RST & Reachability probe")
        sb.appendLine("Target: $cleaned")
        var received = 0
        val rtts = mutableListOf<Long>()
        for (i in 1..safeCount) {
            coroutineContext.ensureActive()
            val (rtt, method) = measureHostLatencyDetailed(cleaned, 700, tryIcmp = false)
            if (rtt >= 0) {
                received++
                rtts.add(rtt)
                sb.appendLine("Probe $i: reply from $cleaned time=${rtt} ms ($method)")
            } else {
                sb.appendLine("Probe $i: timeout")
            }
        }
        val lossPct = ((safeCount - received) * 100) / safeCount
        sb.appendLine("--- $cleaned summary: $safeCount sent, $received received, $lossPct% loss ---")
        if (rtts.isNotEmpty()) {
            sb.appendLine(String.format(Locale.US, "rtt min/avg/max = %d/%.1f/%d ms", rtts.min(), rtts.average(), rtts.max()))
        }
        sb.toString().trim()
    }

    // 2. TCP Port Scanner (concurrent, fast, distinguishes OPEN / CLOSED (RST) / FILTERED)
    suspend fun scanPorts(
        target: String,
        ports: List<Int>,
        timeoutMs: Int = 350,
    ): List<PortScanResult> = withContext(Dispatchers.IO) {
        val cleaned = normalizeHostInput(target)
        if (!NetworkInfoProvider.isValidHostnameOrIp(cleaned)) return@withContext emptyList()
        val resolvedIp = NetworkInfoProvider.resolveHostIp(cleaned) ?: cleaned
        val safePorts = ports.filter { it in 1..65535 }.distinct().sorted().take(128)
        val safeTimeout = timeoutMs.coerceIn(180, 1200)
        val semaphore = Semaphore(16)

        coroutineScope {
            safePorts.map { port ->
                async(Dispatchers.IO) {
                    semaphore.withPermit {
                        coroutineContext.ensureActive()
                        val start = System.nanoTime()
                        var isOpen = false
                        var state = "FILTERED"
                        var latency = -1L
                        try {
                            Socket().use { socket ->
                                socket.tcpNoDelay = true
                                socket.connect(InetSocketAddress(resolvedIp, port), safeTimeout)
                            }
                            isOpen = true
                            state = "OPEN"
                            latency = ((System.nanoTime() - start) / 1_000_000L).coerceAtLeast(1L)
                        } catch (e: ConnectException) {
                            val msg = e.message.orEmpty()
                            if (msg.contains("ECONNREFUSED", ignoreCase = true) ||
                                msg.contains("Connection refused", ignoreCase = true)
                            ) {
                                state = "CLOSED"
                                latency = ((System.nanoTime() - start) / 1_000_000L).coerceAtLeast(1L)
                            }
                        } catch (_: SocketTimeoutException) {
                            state = "FILTERED"
                        } catch (_: Throwable) {
                            state = "CLOSED"
                        }
                        PortScanResult(
                            port = port,
                            isOpen = isOpen,
                            service = commonServiceName(port),
                            latencyMs = latency,
                            state = state
                        )
                    }
                }
            }.awaitAll()
        }
    }

    // 3. Traceroute (TTL-stepping via ping with real wall-clock hop timing)
    suspend fun runTraceroute(target: String, maxHops: Int = 15): String = withContext(Dispatchers.IO) {
        val cleaned = normalizeHostInput(target)
        if (!NetworkInfoProvider.isValidHostnameOrIp(cleaned)) {
            return@withContext "Invalid hostname or IP address."
        }
        val destinationIp = NetworkInfoProvider.resolveHostIp(cleaned)
            ?: return@withContext "Unable to resolve $cleaned"
        val limit = maxHops.coerceIn(1, 20)
        val sb = StringBuilder()
        sb.appendLine("Traceroute to $cleaned ($destinationIp), max $limit hops:")
        sb.appendLine()
        var timeoutStreak = 0
        var sawAnyHop = false
        for (ttl in 1..limit) {
            coroutineContext.ensureActive()
            val start = System.nanoTime()
            val (_, out) = executeSafeCommand(
                listOf("/system/bin/ping", "-c", "1", "-t", "$ttl", "-W", "2", destinationIp),
                timeoutSeconds = 4L
            )
            val wallMs = ((System.nanoTime() - start) / 1_000_000L).coerceAtLeast(1L)
            val hopIp = extractHopIpFromPingOutput(out)
            val timeStr = extractTimeFromPingOutput(out) ?: "$wallMs ms"
            if (hopIp != null) {
                sawAnyHop = true
                timeoutStreak = 0
                val hostLabel = try {
                    val c = InetAddress.getByName(hopIp).canonicalHostName
                    if (c != hopIp && c.isNotBlank()) "$c ($hopIp)" else hopIp
                } catch (_: Throwable) {
                    hopIp
                }
                sb.appendLine(String.format(Locale.US, "%2d  %-32s %s", ttl, hostLabel, timeStr))
                if (hopIp == destinationIp) {
                    sb.appendLine("\nTrace complete.")
                    break
                }
            } else {
                timeoutStreak++
                sb.appendLine(String.format(Locale.US, "%2d  * * *  (No ICMP reply / filtered)", ttl))
                if (!sawAnyHop && timeoutStreak >= 4) {
                    sb.appendLine()
                    sb.appendLine("Note: This Android network or router appears to block ICMP TTL-exceeded replies.")
                    val (destRtt, method) = measureHostLatencyDetailed(destinationIp, 800, tryIcmp = true)
                    if (destRtt >= 0) {
                        sb.appendLine("Destination $destinationIp is reachable directly: $destRtt ms ($method).")
                    }
                    break
                }
            }
        }
        sb.toString().trim()
    }

    // 4. DNS Lookup
    suspend fun dnsLookup(hostname: String): String = withContext(Dispatchers.IO) {
        val cleaned = normalizeHostInput(hostname)
        if (!NetworkInfoProvider.isValidHostnameOrIp(cleaned)) return@withContext "Invalid domain name."
        return@withContext try {
            val start = System.nanoTime()
            val addrs = InetAddress.getAllByName(cleaned)
            val ms = ((System.nanoTime() - start) / 1_000_000L).coerceAtLeast(1L)
            buildString {
                appendLine("Domain: $cleaned")
                appendLine("Query Time: ${ms} ms")
                appendLine("Records found: ${addrs.size}")
                appendLine()
                addrs.forEach { addr ->
                    val type = if (addr is Inet4Address) "A (IPv4)" else "AAAA (IPv6)"
                    appendLine("• $type  ${addr.hostAddress}")
                }
                appendLine()
                appendLine("(Note: Android resolver returns A/AAAA records.)")
            }.trim()
        } catch (e: CancellationException) {
            throw e
        } catch (e: Throwable) {
            "DNS lookup failed for '$cleaned': ${e.localizedMessage ?: "Host not found"}"
        }
    }

    // 5. Reverse DNS Lookup (with NetBIOS LAN hostname fallback when PTR is missing)
    suspend fun reverseDnsLookup(ip: String): String = withContext(Dispatchers.IO) {
        val cleaned = normalizeHostInput(ip)
        if (!NetworkInfoProvider.isValidIpv4(cleaned)) return@withContext "Please enter a valid IPv4 address."
        return@withContext try {
            val start = System.nanoTime()
            val addr = InetAddress.getByName(cleaned)
            val ptr = addr.canonicalHostName
            val ms = ((System.nanoTime() - start) / 1_000_000L).coerceAtLeast(1L)
            if (ptr != cleaned && ptr.isNotBlank()) {
                "IP: $cleaned\nPTR Hostname: $ptr\nLookup Time: ${ms} ms"
            } else {
                val nb = queryNetbiosName(cleaned, 450)
                if (nb != null && nb.first.isNotBlank()) {
                    buildString {
                        appendLine("IP: $cleaned")
                        appendLine("DNS PTR: None")
                        appendLine("NetBIOS Name: ${nb.first}")
                        if (nb.second.isNotBlank()) appendLine("MAC Address: ${nb.second}")
                        appendLine("Lookup Time: ${ms} ms")
                    }.trim()
                } else {
                    "No PTR or NetBIOS name found for $cleaned (${ms} ms)"
                }
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Throwable) {
            "Reverse DNS failed: ${e.localizedMessage ?: "Unknown error"}"
        }
    }

    // 6. Public IP Checker
    suspend fun checkPublicIp(): String = withContext(Dispatchers.IO) {
        val (ip, meta) = networkInfoProvider.fetchPublicIpDetails()
        if (ip == "Offline / Unreachable") {
            "Could not reach public IP service.\nVerify internet connectivity and DNS resolution."
        } else {
            buildString {
                appendLine("Public IPv4: $ip")
                if (meta.isNotBlank()) appendLine("Provider / Region: $meta")
                appendLine("Source: ipinfo.io / api.ipify.org")
            }.trim()
        }
    }

    // 7. Internet Speed Test (warmed keep-alive latency + fallback download mirror)
    suspend fun runSpeedTest(): SpeedTestResult = withContext(Dispatchers.IO) {
        val endpoints = listOf(
            "https://speed.cloudflare.com/__down?bytes=2000000" to "speed.cloudflare.com (2 MB)",
            "https://proof.ovh.net/files/1Mb.dat" to "proof.ovh.net (1 MB)",
            "https://ash-speed.hetzner.com/1MB.bin" to "ash-speed.hetzner.com (1 MB)",
        )
        var lastError = "Internet unreachable — cannot run speed test."

        // Warm-up + measure latency via Cloudflare 1-byte endpoint (2nd request skips cold TLS setup)
        var latencyMs = -1L
        try {
            val warmReq = Request.Builder().url("https://speed.cloudflare.com/__down?bytes=1").build()
            httpClient.newCall(warmReq).execute().use { /* warm DNS/TCP/TLS */ }
            val startLat = System.nanoTime()
            val ok = httpClient.newCall(warmReq).execute().use { it.isSuccessful }
            if (ok) latencyMs = ((System.nanoTime() - startLat) / 1_000_000L).coerceAtLeast(1L)
        } catch (e: CancellationException) {
            throw e
        } catch (_: Throwable) {
            // Continue to fallback mirrors directly
        }

        for ((url, label) in endpoints) {
            coroutineContext.ensureActive()
            val start = System.nanoTime()
            var totalRead = 0L
            try {
                val req = Request.Builder()
                    .url(url)
                    .header("Cache-Control", "no-cache")
                    .build()
                httpClient.newCall(req).execute().use { resp ->
                    if (!resp.isSuccessful) {
                        lastError = "HTTP ${resp.code} from $label"
                        return@use
                    }
                    val stream = resp.body?.byteStream()
                    val buf = ByteArray(16 * 1024)
                    if (stream != null) {
                        while (true) {
                            coroutineContext.ensureActive()
                            val read = stream.read(buf)
                            if (read == -1) break
                            totalRead += read
                        }
                    }
                }
                if (totalRead > 0L) {
                    val elapsedMs = ((System.nanoTime() - start) / 1_000_000L).coerceAtLeast(1L)
                    if (latencyMs < 0L) latencyMs = elapsedMs
                    val mbps = (totalRead * 8.0) / (elapsedMs / 1000.0) / 1_000_000.0
                    return@withContext SpeedTestResult(
                        downloadMbps = mbps,
                        latencyMs = latencyMs,
                        bytesTransferred = totalRead,
                        durationMs = elapsedMs,
                        note = "Measured via HTTPS download from $label"
                    )
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Throwable) {
                lastError = "Failed on $label: ${e.localizedMessage ?: "Network error"}"
            }
        }
        SpeedTestResult(0.0, latencyMs, 0L, 0L, lastError)
    }

    // 8. Subnet Calculator (supports /1 through /32 including RFC 3021 /31 and /32 host routes)
    fun calculateSubnet(ip: String, prefix: Int): SubnetCalculation? {
        val ipLong = NetworkInfoProvider.ipToLong(ip) ?: return null
        val p = prefix.coerceIn(1, 32)
        val maskLong = (0xFFFFFFFFL shl (32 - p)) and 0xFFFFFFFFL
        val wildcardLong = maskLong.inv() and 0xFFFFFFFFL
        val networkLong = ipLong and maskLong
        val broadcastLong = networkLong or wildcardLong
        val total = broadcastLong - networkLong + 1
        val (usable, firstUsable, lastUsable) = when (p) {
            32 -> Triple(1L, networkLong, networkLong)
            31 -> Triple(2L, networkLong, broadcastLong)
            else -> Triple((total - 2).coerceAtLeast(0), networkLong + 1, broadcastLong - 1)
        }
        val firstOctet = ((ipLong shr 24) and 0xFF).toInt()
        val ipClass = when (firstOctet) {
            in 1..126 -> "Class A"
            127 -> "Loopback"
            in 128..191 -> "Class B"
            in 192..223 -> "Class C"
            in 224..239 -> "Class D (Multicast)"
            else -> "Class E (Reserved)"
        }
        val scope = if (NetworkInfoProvider.isPrivateIpv4(ip)) "Private (RFC 1918)" else "Public"
        return SubnetCalculation(
            inputIp = ip.trim(),
            prefixLength = p,
            subnetMask = NetworkInfoProvider.longToIp(maskLong),
            wildcardMask = NetworkInfoProvider.longToIp(wildcardLong),
            networkAddress = NetworkInfoProvider.longToIp(networkLong),
            broadcastAddress = NetworkInfoProvider.longToIp(broadcastLong),
            firstUsableIp = NetworkInfoProvider.longToIp(firstUsable),
            lastUsableIp = NetworkInfoProvider.longToIp(lastUsable),
            totalAddresses = total,
            usableHosts = usable,
            ipClass = ipClass,
            scope = scope,
        )
    }

    // 9. Wake-on-LAN Magic Packet (sends to both requested broadcast & directed subnet broadcast on ports 9 & 7)
    suspend fun sendWakeOnLan(macAddress: String, broadcastIp: String = "255.255.255.255", port: Int = 9): String =
        withContext(Dispatchers.IO) {
            val macBytes = parseMacBytes(macAddress)
                ?: return@withContext "Invalid MAC address format. Expected AA:BB:CC:DD:EE:FF."
            val packetBytes = ByteArray(6 + 16 * 6)
            for (i in 0 until 6) packetBytes[i] = 0xFF.toByte()
            for (i in 6 until packetBytes.size step 6) {
                System.arraycopy(macBytes, 0, packetBytes, i, 6)
            }
            val targets = linkedSetOf<String>()
            val requested = broadcastIp.trim().ifBlank { "255.255.255.255" }
            targets.add(requested)
            // Compute directed subnet broadcast (many Android Wi-Fi drivers drop 255.255.255.255)
            val info = networkInfoProvider.readLiveNetworkInfo()
            if (NetworkInfoProvider.isValidIpv4(info.localIp)) {
                val calc = calculateSubnet(info.localIp, info.prefixLength)
                if (calc != null && (requested == "255.255.255.255" || requested == calc.broadcastAddress)) {
                    targets.add(calc.broadcastAddress)
                }
            }
            return@withContext try {
                val sentTo = mutableListOf<String>()
                DatagramSocket().use { socket ->
                    socket.broadcast = true
                    for (t in targets) {
                        val addr = InetAddress.getByName(t)
                        val ports = listOf(port.coerceIn(1, 65535), 7).distinct()
                        for (p in ports) {
                            socket.send(DatagramPacket(packetBytes, packetBytes.size, addr, p))
                            sentTo.add("$t:$p")
                        }
                    }
                }
                "Magic packet (102 bytes) sent for $macAddress\nDestinations: ${sentTo.joinToString(", ")}\nNote: UDP Wake-on-LAN requires the target device to have WoL enabled in BIOS/NIC settings."
            } catch (e: CancellationException) {
                throw e
            } catch (e: Throwable) {
                "Failed to send Wake-on-LAN packet: ${e.localizedMessage ?: "Socket error"}"
            }
        }

    // 10. Gateway Detection (accurate ICMP/TCP Open/RST RTT + expanded admin ports)
    suspend fun detectGatewayDetails(): String = withContext(Dispatchers.IO) {
        val info = networkInfoProvider.readLiveNetworkInfo()
        if (info.gatewayIp == "Unavailable") {
            return@withContext "No default gateway detected. Connect to a Wi-Fi or Ethernet LAN."
        }
        val gw = info.gatewayIp
        val (rtt, method) = measureHostLatencyDetailed(gw, 700, tryIcmp = true)
        val openPorts = listOf(80, 443, 53, 22, 23, 8080, 8443, 5000).filter { port ->
            coroutineContext.ensureActive()
            try {
                Socket().use {
                    it.tcpNoDelay = true
                    it.connect(InetSocketAddress(gw, port), 350)
                }
                true
            } catch (_: Throwable) {
                false
            }
        }
        val ptr = try {
            val c = InetAddress.getByName(gw).canonicalHostName
            if (c != gw && c.isNotBlank()) c else "None"
        } catch (_: Throwable) { "None" }

        buildString {
            appendLine("Gateway IP: $gw")
            appendLine("Subnet: ${info.subnetCidr} (${info.subnetMask})")
            appendLine("Transport: ${info.transportType}")
            appendLine("DNS Servers: ${info.dnsServers.joinToString(", ").ifBlank { "None" }}")
            appendLine("Reachability: ${if (rtt >= 0) "Online (${rtt} ms via $method)" else "No response"}")
            appendLine("Reverse DNS: $ptr")
            appendLine("Open Admin/Service Ports: ${if (openPorts.isEmpty()) "None detected" else openPorts.joinToString(", ")}")
        }.trim()
    }

    // 11. Network Latency Test (real per-sample ICMP / TCP Open+RST jitter & loss)
    suspend fun runLatencyTest(target: String, samples: Int = 8): LatencyStats = withContext(Dispatchers.IO) {
        val cleaned = normalizeHostInput(target)
        val count = samples.coerceIn(3, 20)
        val times = mutableListOf<Long>()
        val usedMethods = linkedSetOf<String>()
        for (i in 1..count) {
            coroutineContext.ensureActive()
            val (rtt, method) = measureHostLatencyDetailed(cleaned, 800, tryIcmp = true)
            if (rtt >= 0) {
                times.add(rtt)
                usedMethods.add(method)
            }
        }
        val received = times.size
        val min = times.minOrNull() ?: 0L
        val max = times.maxOrNull() ?: 0L
        val avg = if (times.isNotEmpty()) times.average() else 0.0
        val jitter = if (times.size > 1) {
            val diffs = times.zipWithNext { a, b -> abs(a - b).toDouble() }
            sqrt(diffs.map { it * it }.average())
        } else 0.0
        val loss = ((count - received).toDouble() / count.toDouble()) * 100.0
        LatencyStats(
            target = cleaned,
            samplesMs = times,
            sent = count,
            received = received,
            minMs = min,
            avgMs = avg,
            maxMs = max,
            jitterMs = jitter,
            packetLossPct = loss,
            method = usedMethods.joinToString(" / ").ifBlank { "ICMP / TCP Open & RST Probe" }
        )
    }

    // 12. Wi-Fi Information
    fun readWifiReport(): String {
        val info = networkInfoProvider.readLiveNetworkInfo()
        return buildString {
            appendLine("Transport: ${info.transportType}")
            appendLine("Connected SSID: ${info.ssid}")
            if (info.ssidNote.isNotBlank()) appendLine("Note: ${info.ssidNote}")
            appendLine("AP BSSID: ${info.bssid}")
            appendLine("Local IP: ${info.localIp}")
            appendLine("Subnet CIDR: ${info.subnetCidr}")
            appendLine("Gateway IP: ${info.gatewayIp}")
            appendLine("DNS Servers: ${info.dnsServers.joinToString(", ").ifBlank { "Unavailable" }}")
            info.rssiDbm?.let { appendLine("Signal RSSI: $it dBm (${info.signalPercent ?: 0}%)") }
            info.frequencyMhz?.let { appendLine("Frequency: $it MHz (${info.frequencyBand}${info.estimatedChannel?.let { c -> ", Ch $c" } ?: ""})") }
            info.linkSpeedMbps?.let { appendLine("Link Speed: $it Mbps") }
            if (info.wifiStandard.isNotBlank()) appendLine("Wi-Fi Standard: ${info.wifiStandard}")
            appendLine("Interface: ${info.interfaceName.ifBlank { "Unknown" }}")
            appendLine("ARP Table Access: ${if (info.arpReadable) "Readable" else "Restricted by Android 10+ SELinux"}")
            appendLine("Device MAC: ${info.localMacAddress}")
        }.trim()
    }

    // 13. Hostname Lookup (both forward and reverse)
    suspend fun hostnameLookup(input: String): String = withContext(Dispatchers.IO) {
        val cleaned = normalizeHostInput(input)
        return@withContext if (NetworkInfoProvider.isValidIpv4(cleaned)) {
            reverseDnsLookup(cleaned)
        } else {
            dnsLookup(cleaned)
        }
    }

    /**
     * Accurately measures host RTT using:
     * 1. Real ICMP ping (/system/bin/ping -c 1 -W 1) when allowed.
     * 2. Per-port TCP Open OR TCP RST (ECONNREFUSED) probe — with fresh start timer per port!
     * 3. InetAddress.isReachable fallback.
     */
    private fun measureHostLatencyDetailed(
        host: String,
        timeoutMs: Int,
        tryIcmp: Boolean,
    ): Pair<Long, String> {
        if (!NetworkInfoProvider.isValidHostnameOrIp(host)) return -1L to "Invalid"
        if (tryIcmp) {
            val (code, out) = executeSafeCommand(listOf("/system/bin/ping", "-c", "1", "-W", "1", host), timeoutSeconds = 3L)
            if (code == 0) {
                val parsed = Regex("time[=<]([0-9.]+)\\s*ms", RegexOption.IGNORE_CASE)
                    .find(out)?.groupValues?.getOrNull(1)?.toDoubleOrNull()?.toLong()
                return (parsed ?: 1L).coerceAtLeast(1L) to "ICMP"
            }
        }

        // Resolve once so DNS time isn't added to every port retry
        val targetIp = NetworkInfoProvider.resolveHostIp(host) ?: return -1L to "Unresolved"

        for (port in listOf(443, 80, 53)) {
            val start = System.nanoTime()
            try {
                Socket().use {
                    it.tcpNoDelay = true
                    it.connect(InetSocketAddress(targetIp, port), timeoutMs)
                }
                return ((System.nanoTime() - start) / 1_000_000L).coerceAtLeast(1L) to "TCP:$port"
            } catch (e: ConnectException) {
                val msg = e.message.orEmpty()
                if (msg.contains("ECONNREFUSED", ignoreCase = true) ||
                    msg.contains("Connection refused", ignoreCase = true)
                ) {
                    return ((System.nanoTime() - start) / 1_000_000L).coerceAtLeast(1L) to "TCP RST:$port"
                }
            } catch (_: Throwable) {
                // Timeout or unreachable — try next port
            }
        }

        val start = System.nanoTime()
        return try {
            val isReach = InetAddress.getByName(targetIp).isReachable(timeoutMs)
            if (isReach) ((System.nanoTime() - start) / 1_000_000L).coerceAtLeast(1L) to "Reachable"
            else -1L to "Timeout"
        } catch (_: Throwable) {
            -1L to "Timeout"
        }
    }

    private fun queryNetbiosName(ip: String, timeoutMs: Int): Pair<String, String>? {
        var socket: DatagramSocket? = null
        return try {
            socket = DatagramSocket().apply { soTimeout = timeoutMs }
            val request = byteArrayOf(
                0x82.toByte(), 0x28, 0x00, 0x00, 0x00, 0x01,
                0x00, 0x00, 0x00, 0x00, 0x00, 0x00,
                0x20,
                0x43, 0x4B,
                0x41, 0x41, 0x41, 0x41, 0x41, 0x41, 0x41, 0x41, 0x41, 0x41,
                0x41, 0x41, 0x41, 0x41, 0x41, 0x41, 0x41, 0x41, 0x41, 0x41,
                0x41, 0x41, 0x41, 0x41, 0x41, 0x41, 0x41, 0x41, 0x41, 0x41,
                0x00, 0x00, 0x21, 0x00, 0x01
            )
            socket.send(DatagramPacket(request, request.size, InetAddress.getByName(ip), 137))
            val buf = ByteArray(1024)
            val resp = DatagramPacket(buf, buf.size)
            socket.receive(resp)
            if (resp.length < 57) return null
            val numNames = resp.data[56].toInt() and 0xFF
            var offset = 57
            var hostName = ""
            for (i in 0 until numNames) {
                if (offset + 18 > resp.length) break
                val name = String(resp.data, offset, 15, Charsets.US_ASCII).trim()
                val suffix = resp.data[offset + 15].toInt() and 0xFF
                val flags = ((resp.data[offset + 16].toInt() and 0xFF) shl 8) or (resp.data[offset + 17].toInt() and 0xFF)
                if ((flags and 0x8000) == 0 && name.isNotBlank() && (suffix == 0x00 || suffix == 0x20)) {
                    if (hostName.isBlank() || suffix == 0x00) hostName = name
                }
                offset += 18
            }
            val mac = if (offset + 6 <= resp.length) {
                (0 until 6).joinToString(":") { idx ->
                    String.format(Locale.US, "%02X", resp.data[offset + idx].toInt() and 0xFF)
                }.takeIf { it != "00:00:00:00:00:00" }.orEmpty()
            } else ""
            hostName to mac
        } catch (_: Throwable) {
            null
        } finally {
            socket?.close()
        }
    }

    private fun executeSafeCommand(args: List<String>, timeoutSeconds: Long = 10L): Pair<Int, String> {
        var process: Process? = null
        return try {
            process = ProcessBuilder(args)
                .redirectErrorStream(true)
                .start()
            val reader = BufferedReader(InputStreamReader(process.inputStream))
            val sb = StringBuilder()
            val finished = process.waitFor(timeoutSeconds, TimeUnit.SECONDS)
            while (reader.ready()) {
                val line = reader.readLine() ?: break
                sb.appendLine(line)
            }
            if (!finished) {
                process.destroyForcibly()
                return -1 to sb.toString().trim()
            }
            val rest = reader.readText()
            if (rest.isNotBlank()) sb.append(rest)
            process.exitValue() to sb.toString().trim()
        } catch (_: Throwable) {
            -1 to ""
        } finally {
            process?.destroy()
        }
    }

    private fun extractHopIpFromPingOutput(output: String): String? {
        // Match "From 1.2.3.4 icmp_seq=..." or "64 bytes from 1.2.3.4: icmp_seq=..."
        val ttlMatch = Regex("""From\s+(\d{1,3}(?:\.\d{1,3}){3})""", RegexOption.IGNORE_CASE).find(output)
        if (ttlMatch != null) return ttlMatch.groupValues[1]
        val replyMatch = Regex("""bytes\s+from\s+(\d{1,3}(?:\.\d{1,3}){3})""", RegexOption.IGNORE_CASE).find(output)
        return replyMatch?.groupValues?.getOrNull(1)
    }

    private fun extractTimeFromPingOutput(output: String): String? {
        val match = Regex("""time[=<]([\d.]+\s*ms)""", RegexOption.IGNORE_CASE).find(output)
        return match?.groupValues?.getOrNull(1)
    }

    private fun normalizeHostInput(raw: String): String {
        var cleaned = raw.trim()
        cleaned = cleaned.removePrefix("https://").removePrefix("http://")
        cleaned = cleaned.substringBefore("/").substringBefore("?")
        // Strip :port only when not IPv6
        if (cleaned.count { it == ':' } == 1 && !cleaned.startsWith("[")) {
            cleaned = cleaned.substringBefore(":")
        }
        return cleaned.trim()
    }

    private fun parseMacBytes(mac: String): ByteArray? {
        val clean = mac.trim().replace("-", ":").split(":")
        if (clean.size != 6) return null
        return try {
            ByteArray(6) { idx -> clean[idx].toInt(16).toByte() }
        } catch (_: Throwable) {
            null
        }
    }

    companion object {
        val COMMON_PORTS = listOf(21, 22, 23, 25, 53, 80, 110, 143, 443, 445, 554, 993, 3306, 3389, 5000, 5432, 8000, 8080, 8443, 9100)
        val CCTV_PORTS = listOf(80, 443, 554, 8000, 8080, 8443, 37777, 34567)

        fun commonServiceName(port: Int): String = when (port) {
            21 -> "FTP"
            22 -> "SSH"
            23 -> "Telnet"
            25 -> "SMTP"
            53 -> "DNS"
            80 -> "HTTP"
            110 -> "POP3"
            123 -> "NTP"
            143 -> "IMAP"
            443 -> "HTTPS"
            445 -> "SMB"
            554 -> "RTSP (CCTV)"
            993 -> "IMAPS"
            3306 -> "MySQL"
            3389 -> "RDP"
            5000 -> "HTTP-Alt / NAS"
            5432 -> "PostgreSQL"
            8000 -> "Hikvision / Alt HTTP"
            8080 -> "HTTP Proxy"
            8443 -> "HTTPS-Alt"
            9100 -> "RAW Printer"
            34567 -> "DVR Media"
            37777 -> "Dahua TCP"
            62078 -> "Apple Lockdown"
            else -> "TCP/$port"
        }
    }
}
