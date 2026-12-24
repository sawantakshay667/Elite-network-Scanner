package com.example.network

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.BufferedReader
import java.io.InputStreamReader
import java.net.DatagramPacket
import java.net.DatagramSocket
import java.net.InetAddress
import java.net.InetSocketAddress
import java.net.Socket
import java.util.concurrent.TimeUnit
import kotlin.math.sqrt

data class PortScanResult(
    val port: Int,
    val isOpen: Boolean,
    val service: String,
    val latencyMs: Long,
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
        .build()

    // 1. Ping
    suspend fun runPing(target: String, count: Int = 4): String = withContext(Dispatchers.IO) {
        val cleaned = target.trim()
        if (!NetworkInfoProvider.isValidHostnameOrIp(cleaned)) {
            return@withContext "Invalid hostname or IP address."
        }
        val safeCount = count.coerceIn(1, 10)
        val systemOutput = executeSafeCommand(listOf("/system/bin/ping", "-c", "$safeCount", "-W", "2", cleaned))
        if (systemOutput.isNotBlank() && !systemOutput.contains("not permitted", ignoreCase = true)) {
            return@withContext systemOutput
        }
        // Fallback: Java InetAddress + TCP port RTT check
        val sb = StringBuilder()
        sb.appendLine("ICMP binary restricted — using TCP/Java reachability probe")
        sb.appendLine("Target: $cleaned")
        var received = 0
        for (i in 1..safeCount) {
            val rtt = measureHostLatency(cleaned, 700)
            if (rtt >= 0) {
                received++
                sb.appendLine("Probe $i: reply from $cleaned time=${rtt} ms")
            } else {
                sb.appendLine("Probe $i: timeout")
            }
        }
        sb.appendLine("--- $cleaned summary: $safeCount sent, $received received ---")
        sb.toString().trim()
    }

    // 2. TCP Port Scanner
    suspend fun scanPorts(
        target: String,
        ports: List<Int>,
        timeoutMs: Int = 350,
    ): List<PortScanResult> = withContext(Dispatchers.IO) {
        val cleaned = target.trim()
        if (!NetworkInfoProvider.isValidHostnameOrIp(cleaned)) return@withContext emptyList()
        val safePorts = ports.filter { it in 1..65535 }.distinct().take(128)
        safePorts.map { port ->
            val start = System.nanoTime()
            val open = try {
                Socket().use { socket ->
                    socket.connect(InetSocketAddress(cleaned, port), timeoutMs.coerceIn(150, 1500))
                }
                true
            } catch (_: Throwable) {
                false
            }
            val latency = if (open) ((System.nanoTime() - start) / 1_000_000L).coerceAtLeast(1L) else -1L
            PortScanResult(
                port = port,
                isOpen = open,
                service = commonServiceName(port),
                latencyMs = latency
            )
        }
    }

    // 3. Traceroute (TTL-stepping via ping)
    suspend fun runTraceroute(target: String, maxHops: Int = 15): String = withContext(Dispatchers.IO) {
        val cleaned = target.trim()
        if (!NetworkInfoProvider.isValidHostnameOrIp(cleaned)) {
            return@withContext "Invalid hostname or IP address."
        }
        val destinationIp = NetworkInfoProvider.resolveHostIp(cleaned) ?: return@withContext "Unable to resolve $cleaned"
        val sb = StringBuilder()
        sb.appendLine("Traceroute to $cleaned ($destinationIp), max ${maxHops.coerceIn(1, 20)} hops:")
        sb.appendLine()
        for (ttl in 1..maxHops.coerceIn(1, 20)) {
            val out = executeSafeCommand(listOf("/system/bin/ping", "-c", "1", "-t", "$ttl", "-W", "2", destinationIp))
            val hopIp = extractIpFromPingOutput(out)
            val timeStr = extractTimeFromPingOutput(out)
            if (hopIp != null) {
                val hostLabel = try {
                    val c = InetAddress.getByName(hopIp).canonicalHostName
                    if (c != hopIp && c.isNotBlank()) "$c ($hopIp)" else hopIp
                } catch (_: Throwable) {
                    hopIp
                }
                sb.appendLine(String.format("%2d  %-32s %s", ttl, hostLabel, timeStr))
                if (hopIp == destinationIp) {
                    sb.appendLine("\nTrace complete.")
                    break
                }
            } else {
                sb.appendLine(String.format("%2d  * * *  (Request timed out or filtered)", ttl))
            }
        }
        sb.toString().trim()
    }

    // 4. DNS Lookup
    suspend fun dnsLookup(hostname: String): String = withContext(Dispatchers.IO) {
        val cleaned = hostname.trim()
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
                    val type = if (addr is java.net.Inet4Address) "A (IPv4)" else "AAAA (IPv6)"
                    appendLine("• $type  ${addr.hostAddress}")
                }
            }.trim()
        } catch (e: Throwable) {
            "DNS lookup failed for '$cleaned': ${e.localizedMessage ?: "Host not found"}"
        }
    }

    // 5. Reverse DNS Lookup
    suspend fun reverseDnsLookup(ip: String): String = withContext(Dispatchers.IO) {
        val cleaned = ip.trim()
        if (!NetworkInfoProvider.isValidIpv4(cleaned)) return@withContext "Please enter a valid IPv4 address."
        return@withContext try {
            val start = System.nanoTime()
            val addr = InetAddress.getByName(cleaned)
            val ptr = addr.canonicalHostName
            val ms = ((System.nanoTime() - start) / 1_000_000L).coerceAtLeast(1L)
            if (ptr == cleaned || ptr.isBlank()) {
                "No PTR record found for $cleaned (${ms} ms)"
            } else {
                "IP: $cleaned\nPTR Hostname: $ptr\nLookup Time: ${ms} ms"
            }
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

    // 7. Internet Speed Test (real HTTPS payload download)
    suspend fun runSpeedTest(): SpeedTestResult = withContext(Dispatchers.IO) {
        val latencyStart = System.nanoTime()
        val latencyOk = try {
            httpClient.newCall(
                Request.Builder().url("https://speed.cloudflare.com/__down?bytes=1").build()
            ).execute().use { it.isSuccessful }
        } catch (_: Throwable) {
            false
        }
        val latencyMs = if (latencyOk) ((System.nanoTime() - latencyStart) / 1_000_000L).coerceAtLeast(1L) else -1L
        if (!latencyOk) {
            return@withContext SpeedTestResult(0.0, -1L, 0L, 0L, "Internet unreachable — cannot run speed test.")
        }

        val targetBytes = 2_000_000 // 2 MB payload for fast, data-respectful measurement
        val start = System.nanoTime()
        var totalRead = 0L
        return@withContext try {
            val req = Request.Builder()
                .url("https://speed.cloudflare.com/__down?bytes=$targetBytes")
                .build()
            httpClient.newCall(req).execute().use { resp ->
                if (!resp.isSuccessful) {
                    return@withContext SpeedTestResult(0.0, latencyMs, 0L, 0L, "HTTP ${resp.code} from test server.")
                }
                val stream = resp.body?.byteStream()
                val buf = ByteArray(16 * 1024)
                if (stream != null) {
                    while (true) {
                        val read = stream.read(buf)
                        if (read == -1) break
                        totalRead += read
                    }
                }
            }
            val elapsedMs = ((System.nanoTime() - start) / 1_000_000L).coerceAtLeast(1L)
            val mbps = (totalRead * 8.0) / (elapsedMs / 1000.0) / 1_000_000.0
            SpeedTestResult(
                downloadMbps = mbps,
                latencyMs = latencyMs,
                bytesTransferred = totalRead,
                durationMs = elapsedMs,
                note = "Measured via 2 MB HTTPS transfer (speed.cloudflare.com)"
            )
        } catch (e: Throwable) {
            SpeedTestResult(0.0, latencyMs, totalRead, 0L, "Speed test failed: ${e.localizedMessage ?: "Network error"}")
        }
    }

    // 8. Subnet Calculator
    fun calculateSubnet(ip: String, prefix: Int): SubnetCalculation? {
        val ipLong = NetworkInfoProvider.ipToLong(ip) ?: return null
        val p = prefix.coerceIn(1, 30)
        val maskLong = (0xFFFFFFFFL shl (32 - p)) and 0xFFFFFFFFL
        val wildcardLong = maskLong.inv() and 0xFFFFFFFFL
        val networkLong = ipLong and maskLong
        val broadcastLong = networkLong or wildcardLong
        val total = broadcastLong - networkLong + 1
        val usable = (total - 2).coerceAtLeast(0)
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
            firstUsableIp = NetworkInfoProvider.longToIp(networkLong + 1),
            lastUsableIp = NetworkInfoProvider.longToIp(broadcastLong - 1),
            totalAddresses = total,
            usableHosts = usable,
            ipClass = ipClass,
            scope = scope,
        )
    }

    // 9. Wake-on-LAN Magic Packet
    suspend fun sendWakeOnLan(macAddress: String, broadcastIp: String = "255.255.255.255", port: Int = 9): String =
        withContext(Dispatchers.IO) {
            val macBytes = parseMacBytes(macAddress)
                ?: return@withContext "Invalid MAC address format. Expected AA:BB:CC:DD:EE:FF."
            val packetBytes = ByteArray(6 + 16 * 6)
            for (i in 0 until 6) packetBytes[i] = 0xFF.toByte()
            for (i in 6 until packetBytes.size step 6) {
                System.arraycopy(macBytes, 0, packetBytes, i, 6)
            }
            return@withContext try {
                val target = InetAddress.getByName(broadcastIp.ifBlank { "255.255.255.255" })
                DatagramSocket().use { socket ->
                    socket.broadcast = true
                    val packet = DatagramPacket(packetBytes, packetBytes.size, target, port.coerceIn(1, 65535))
                    socket.send(packet)
                }
                "Magic packet (102 bytes) sent to $macAddress via ${broadcastIp}:$port"
            } catch (e: Throwable) {
                "Failed to send Wake-on-LAN packet: ${e.localizedMessage ?: "Socket error"}"
            }
        }

    // 10. Gateway Detection
    suspend fun detectGatewayDetails(): String = withContext(Dispatchers.IO) {
        val info = networkInfoProvider.readLiveNetworkInfo()
        if (info.gatewayIp == "Unavailable") {
            return@withContext "No default gateway detected. Connect to a Wi-Fi or Ethernet LAN."
        }
        val gw = info.gatewayIp
        val rtt = measureHostLatency(gw, 700)
        val openPorts = listOf(80, 443, 53, 22, 23, 8080, 8443).filter { port ->
            try {
                Socket().use { it.connect(InetSocketAddress(gw, port), 350) }
                true
            } catch (_: Throwable) {
                false
            }
        }
        val ptr = try {
            val c = InetAddress.getByName(gw).canonicalHostName
            if (c != gw) c else "None"
        } catch (_: Throwable) { "None" }

        buildString {
            appendLine("Gateway IP: $gw")
            appendLine("Subnet: ${info.subnetCidr} (${info.subnetMask})")
            appendLine("Transport: ${info.transportType}")
            appendLine("DNS Servers: ${info.dnsServers.joinToString(", ").ifBlank { "None" }}")
            appendLine("Reachability: ${if (rtt >= 0) "Online (${rtt} ms)" else "No response"}")
            appendLine("Reverse DNS: $ptr")
            appendLine("Open Admin/Service Ports: ${if (openPorts.isEmpty()) "None detected" else openPorts.joinToString(", ")}")
        }.trim()
    }

    // 11. Network Latency Test (multi-sample jitter & loss)
    suspend fun runLatencyTest(target: String, samples: Int = 8): LatencyStats = withContext(Dispatchers.IO) {
        val cleaned = target.trim()
        val count = samples.coerceIn(3, 20)
        val times = mutableListOf<Long>()
        for (i in 1..count) {
            val rtt = measureHostLatency(cleaned, 800)
            if (rtt >= 0) times.add(rtt)
        }
        val received = times.size
        val min = times.minOrNull() ?: 0L
        val max = times.maxOrNull() ?: 0L
        val avg = if (times.isNotEmpty()) times.average() else 0.0
        val jitter = if (times.size > 1) {
            val diffs = times.zipWithNext { a, b -> kotlin.math.abs(a - b).toDouble() }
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
            method = "TCP / Reachability RTT Probe"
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
        val cleaned = input.trim()
        return@withContext if (NetworkInfoProvider.isValidIpv4(cleaned)) {
            reverseDnsLookup(cleaned)
        } else {
            dnsLookup(cleaned)
        }
    }

    private fun measureHostLatency(host: String, timeoutMs: Int): Long {
        val start = System.nanoTime()
        // Try TCP port 443, 80, 53 quickly for reliable latency on Android where ICMP may be blocked
        for (port in listOf(443, 80, 53)) {
            try {
                Socket().use { it.connect(InetSocketAddress(host, port), timeoutMs) }
                return ((System.nanoTime() - start) / 1_000_000L).coerceAtLeast(1L)
            } catch (_: Throwable) {
            }
        }
        return try {
            val isReach = InetAddress.getByName(host).isReachable(timeoutMs)
            if (isReach) ((System.nanoTime() - start) / 1_000_000L).coerceAtLeast(1L) else -1L
        } catch (_: Throwable) {
            -1L
        }
    }

    private fun executeSafeCommand(args: List<String>): String {
        return try {
            val process = ProcessBuilder(args)
                .redirectErrorStream(true)
                .start()
            val reader = BufferedReader(InputStreamReader(process.inputStream))
            val output = reader.readText()
            process.waitFor(10, TimeUnit.SECONDS)
            process.destroy()
            output.trim()
        } catch (_: Throwable) {
            ""
        }
    }

    private fun extractIpFromPingOutput(output: String): String? {
        val match = Regex("""From\s+(\d{1,3}(?:\.\d{1,3}){3})|from\s+(\d{1,3}(?:\.\d{1,3}){3})""").find(output)
        return match?.groups?.get(1)?.value ?: match?.groups?.get(2)?.value
    }

    private fun extractTimeFromPingOutput(output: String): String {
        val match = Regex("""time=([\d.]+\s*ms)""").find(output)
        return match?.groups?.get(1)?.value ?: "<1 ms"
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
