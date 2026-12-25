package com.example.network

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.net.wifi.WifiInfo
import android.net.wifi.WifiManager
import android.os.Build
import androidx.core.content.ContextCompat
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONObject
import java.net.Inet4Address
import java.net.InetAddress
import java.net.NetworkInterface
import java.util.concurrent.TimeUnit

data class LiveNetworkInfo(
    val isConnected: Boolean = false,
    val transportType: String = "Disconnected", // Wi-Fi, Ethernet, Cellular, None
    val hasInternet: Boolean = false,
    val ssid: String = "Unavailable",
    val ssidNote: String = "",
    val bssid: String = "Unavailable",
    val localIp: String = "Unavailable",
    val gatewayIp: String = "Unavailable",
    val subnetMask: String = "Unavailable",
    val prefixLength: Int = 24,
    val subnetCidr: String = "Unavailable",
    val dnsServers: List<String> = emptyList(),
    val publicIp: String = "Not checked",
    val publicIspInfo: String = "",
    val rssiDbm: Int? = null,
    val linkSpeedMbps: Int? = null,
    val frequencyMhz: Int? = null,
    val wifiStandard: String = "",
    val localMacAddress: String = "Restricted by Android",
    val interfaceName: String = "",
    val locationPermissionGranted: Boolean = false,
    val nearbyWifiPermissionGranted: Boolean = false,
    val notificationPermissionGranted: Boolean = false,
    val arpReadable: Boolean = false,
    val refreshedAt: Long = System.currentTimeMillis(),
) {
    val primaryDns: String
        get() = dnsServers.firstOrNull() ?: "Unavailable"

    val signalPercent: Int?
        get() = rssiDbm?.let { rssi ->
            when {
                rssi >= -50 -> 100
                rssi <= -100 -> 0
                else -> 2 * (rssi + 100)
            }
        }

    val frequencyBand: String
        get() = when {
            frequencyMhz == null -> ""
            frequencyMhz in 2400..2500 -> "2.4 GHz"
            frequencyMhz in 4900..5900 -> "5 GHz"
            frequencyMhz >= 5925 -> "6 GHz"
            else -> "$frequencyMhz MHz"
        }

    val estimatedChannel: Int?
        get() = frequencyMhz?.let { freq ->
            when {
                freq == 2484 -> 14
                freq in 2412..2472 -> (freq - 2407) / 5
                freq in 5170..5825 -> (freq - 5000) / 5
                freq in 5955..7115 -> (freq - 5950) / 5
                else -> null
            }
        }
}

class NetworkInfoProvider(private val context: Context) {

    private val httpClient = OkHttpClient.Builder()
        .connectTimeout(5, TimeUnit.SECONDS)
        .readTimeout(6, TimeUnit.SECONDS)
        .build()

    fun hasLocationPermission(): Boolean {
        return ContextCompat.checkSelfPermission(
            context,
            Manifest.permission.ACCESS_FINE_LOCATION
        ) == PackageManager.PERMISSION_GRANTED
    }

    fun hasNearbyWifiPermission(): Boolean {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            ContextCompat.checkSelfPermission(
                context,
                Manifest.permission.NEARBY_WIFI_DEVICES
            ) == PackageManager.PERMISSION_GRANTED
        } else true
    }

    fun hasNotificationPermission(): Boolean {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            ContextCompat.checkSelfPermission(
                context,
                Manifest.permission.POST_NOTIFICATIONS
            ) == PackageManager.PERMISSION_GRANTED
        } else true
    }

    fun canReadArpTable(): Boolean {
        return try {
            val file = java.io.File("/proc/net/arp")
            file.exists() && file.canRead() && file.bufferedReader().use { it.readLine() != null }
        } catch (_: Throwable) {
            false
        }
    }

    @Suppress("DEPRECATION")
    fun readLiveNetworkInfo(cachedPublicIp: String = "Not checked", cachedIsp: String = ""): LiveNetworkInfo {
        val cm = context.getSystemService(ConnectivityManager::class.java)
        val wifiManager = context.applicationContext.getSystemService(WifiManager::class.java)
        val locationOk = hasLocationPermission()
        val nearbyOk = hasNearbyWifiPermission()
        val notifOk = hasNotificationPermission()

        val defaultNetwork = cm?.activeNetwork
        val defaultCaps = defaultNetwork?.let { cm.getNetworkCapabilities(it) }
        val activeNetwork = if (defaultCaps?.hasTransport(NetworkCapabilities.TRANSPORT_VPN) == true) {
            cm.allNetworks.firstOrNull { net ->
                val c = cm.getNetworkCapabilities(net)
                c != null && !c.hasTransport(NetworkCapabilities.TRANSPORT_VPN) &&
                    (c.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) || c.hasTransport(NetworkCapabilities.TRANSPORT_ETHERNET))
            } ?: defaultNetwork
        } else {
            defaultNetwork
        }
        val caps = activeNetwork?.let { cm.getNetworkCapabilities(it) }
        val linkProps = activeNetwork?.let { cm.getLinkProperties(it) }

        val transport = when {
            caps == null -> "Disconnected"
            caps.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) -> "Wi-Fi"
            caps.hasTransport(NetworkCapabilities.TRANSPORT_ETHERNET) -> "Ethernet"
            caps.hasTransport(NetworkCapabilities.TRANSPORT_CELLULAR) -> "Cellular"
            caps.hasTransport(NetworkCapabilities.TRANSPORT_VPN) -> "VPN"
            else -> "Other"
        }

        val hasInternet = caps?.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET) == true &&
            caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_VALIDATED)

        // Local IP & Prefix Length from LinkProperties first, fallback to NetworkInterface
        var localIp = "Unavailable"
        var prefixLength = 24
        var ifaceName = linkProps?.interfaceName ?: ""

        linkProps?.linkAddresses?.firstOrNull { addr ->
            addr.address is Inet4Address && !addr.address.isLoopbackAddress
        }?.let { linkAddr ->
            localIp = linkAddr.address.hostAddress ?: "Unavailable"
            prefixLength = linkAddr.prefixLength.coerceIn(8, 30)
        }

        if (localIp == "Unavailable") {
            val found = findActiveIpv4Interface()
            if (found != null) {
                localIp = found.first
                prefixLength = found.second.coerceIn(8, 30)
                ifaceName = found.third
            }
        }

        val subnetMask = prefixLengthToMask(prefixLength)
        val subnetCidr = if (localIp != "Unavailable") {
            "${computeNetworkAddress(localIp, prefixLength)}/$prefixLength"
        } else "Unavailable"

        // Gateway IP from LinkProperties routes first, fallback to DhcpInfo
        var gatewayIp = "Unavailable"
        linkProps?.routes?.firstOrNull { route ->
            route.isDefaultRoute && route.gateway is Inet4Address && route.gateway?.hostAddress != "0.0.0.0"
        }?.gateway?.hostAddress?.let { gw ->
            gatewayIp = gw
        }

        if (gatewayIp == "Unavailable" && transport == "Wi-Fi") {
            try {
                val dhcp = wifiManager?.dhcpInfo
                if (dhcp != null && dhcp.gateway != 0) {
                    gatewayIp = intToIp(dhcp.gateway)
                }
            } catch (_: SecurityException) {
            }
        }

        // DNS Servers
        val dnsList = linkProps?.dnsServers
            ?.mapNotNull { it.hostAddress }
            ?.distinct()
            ?: emptyList()

        // Wi-Fi Telemetry
        var ssid = "Unavailable"
        var ssidNote = ""
        var bssid = "Unavailable"
        var rssi: Int? = null
        var linkSpeed: Int? = null
        var freq: Int? = null
        var wifiStandard = ""

        if (transport == "Wi-Fi") {
            val wifiInfo: WifiInfo? = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                (caps?.transportInfo as? WifiInfo) ?: try {
                    wifiManager?.connectionInfo
                } catch (_: SecurityException) {
                    null
                }
            } else {
                try {
                    wifiManager?.connectionInfo
                } catch (_: SecurityException) {
                    null
                }
            }

            if (wifiInfo != null) {
                val rawSsid = wifiInfo.ssid?.removeSurrounding("\"") ?: ""
                when {
                    rawSsid.isBlank() || rawSsid == "<unknown ssid>" -> {
                        ssid = if (!locationOk) "Permission Required" else "Hidden / Unavailable"
                        ssidNote = if (!locationOk) {
                            "Grant Fine Location to display the connected Wi-Fi SSID (Android requirement)."
                        } else {
                            "Android may hide SSID when Location services are disabled."
                        }
                    }
                    else -> ssid = rawSsid
                }

                val rawBssid = wifiInfo.bssid ?: ""
                bssid = if (rawBssid.isBlank() || rawBssid == "02:00:00:00:00:00") {
                    "Restricted / Unavailable"
                } else rawBssid.uppercase()

                if (wifiInfo.rssi in -120..-1) rssi = wifiInfo.rssi
                if (wifiInfo.linkSpeed > 0) linkSpeed = wifiInfo.linkSpeed
                if (wifiInfo.frequency > 0) freq = wifiInfo.frequency

                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                    wifiStandard = when (wifiInfo.wifiStandard) {
                        4 -> "Wi-Fi 4 (802.11n)"
                        5 -> "Wi-Fi 5 (802.11ac)"
                        6 -> "Wi-Fi 6 (802.11ax)"
                        7 -> "Wi-Fi 7 (802.11be)"
                        1 -> "802.11a/b/g"
                        else -> ""
                    }
                }
            }
        } else if (transport == "Ethernet") {
            ssid = "Wired Ethernet"
        } else if (transport == "Cellular") {
            ssid = "Mobile Data (LAN scan unavailable)"
        }

        val localMacNote = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
            "Randomized / Restricted (Android ${Build.VERSION.RELEASE})"
        } else {
            readOwnMacFallback()
        }

        return LiveNetworkInfo(
            isConnected = activeNetwork != null && transport != "Disconnected",
            transportType = transport,
            hasInternet = hasInternet,
            ssid = ssid,
            ssidNote = ssidNote,
            bssid = bssid,
            localIp = localIp,
            gatewayIp = gatewayIp,
            subnetMask = subnetMask,
            prefixLength = prefixLength,
            subnetCidr = subnetCidr,
            dnsServers = dnsList,
            publicIp = cachedPublicIp,
            publicIspInfo = cachedIsp,
            rssiDbm = rssi,
            linkSpeedMbps = linkSpeed,
            frequencyMhz = freq,
            wifiStandard = wifiStandard,
            localMacAddress = localMacNote,
            interfaceName = ifaceName,
            locationPermissionGranted = locationOk,
            nearbyWifiPermissionGranted = nearbyOk,
            notificationPermissionGranted = notifOk,
            arpReadable = canReadArpTable(),
            refreshedAt = System.currentTimeMillis(),
        )
    }

    suspend fun fetchPublicIpDetails(): Pair<String, String> = withContext(Dispatchers.IO) {
        // Primary: ipinfo.io JSON (gives IP + Org/City/Country)
        try {
            val req = Request.Builder()
                .url("https://ipinfo.io/json")
                .header("Accept", "application/json")
                .build()
            httpClient.newCall(req).execute().use { resp ->
                if (resp.isSuccessful) {
                    val body = resp.body?.string().orEmpty()
                    val json = JSONObject(body)
                    val ip = json.optString("ip", "")
                    if (ip.isNotBlank()) {
                        val org = json.optString("org", "")
                        val city = json.optString("city", "")
                        val country = json.optString("country", "")
                        val meta = listOf(org, listOf(city, country).filter { it.isNotBlank() }.joinToString(", "))
                            .filter { it.isNotBlank() }
                            .joinToString(" • ")
                        return@withContext ip to meta
                    }
                }
            }
        } catch (_: Throwable) {
        }

        // Fallback: api.ipify.org plain text
        try {
            val req = Request.Builder().url("https://api.ipify.org").build()
            httpClient.newCall(req).execute().use { resp ->
                if (resp.isSuccessful) {
                    val ip = resp.body?.string()?.trim().orEmpty()
                    if (ip.isNotBlank()) {
                        return@withContext ip to ""
                    }
                }
            }
        } catch (_: Throwable) {
        }

        "Offline / Unreachable" to ""
    }

    private fun findActiveIpv4Interface(): Triple<String, Int, String>? {
        return try {
            val interfaces = NetworkInterface.getNetworkInterfaces() ?: return null
            while (interfaces.hasMoreElements()) {
                val iface = interfaces.nextElement()
                if (!iface.isUp || iface.isLoopback) continue
                for (addr in iface.interfaceAddresses) {
                    val inet = addr.address
                    if (inet is Inet4Address && !inet.isLoopbackAddress) {
                        val host = inet.hostAddress ?: continue
                        return Triple(host, addr.networkPrefixLength.toInt(), iface.name)
                    }
                }
            }
            null
        } catch (_: Throwable) {
            null
        }
    }

    private fun readOwnMacFallback(): String {
        return try {
            val wlan = NetworkInterface.getByName("wlan0") ?: return "Unavailable"
            val bytes = wlan.hardwareAddress ?: return "Unavailable"
            bytes.joinToString(":") { "%02X".format(it) }
        } catch (_: Throwable) {
            "Unavailable"
        }
    }

    companion object {
        fun intToIp(ip: Int): String {
            return "${ip and 0xFF}.${ip shr 8 and 0xFF}.${ip shr 16 and 0xFF}.${ip shr 24 and 0xFF}"
        }

        fun ipToLong(ip: String): Long? {
            val parts = ip.trim().split(".")
            if (parts.size != 4) return null
            var result = 0L
            for (part in parts) {
                val num = part.toIntOrNull() ?: return null
                if (num !in 0..255) return null
                result = (result shl 8) or num.toLong()
            }
            return result
        }

        fun longToIp(value: Long): String {
            return "${(value shr 24) and 0xFF}.${(value shr 16) and 0xFF}.${(value shr 8) and 0xFF}.${value and 0xFF}"
        }

        fun prefixLengthToMask(prefix: Int): String {
            val clamped = prefix.coerceIn(0, 32)
            val mask = if (clamped == 0) 0L else (0xFFFFFFFFL shl (32 - clamped)) and 0xFFFFFFFFL
            return longToIp(mask)
        }

        fun computeNetworkAddress(ip: String, prefix: Int): String {
            val ipLong = ipToLong(ip) ?: return ip
            val clamped = prefix.coerceIn(0, 32)
            val mask = if (clamped == 0) 0L else (0xFFFFFFFFL shl (32 - clamped)) and 0xFFFFFFFFL
            return longToIp(ipLong and mask)
        }

        fun isValidIpv4(ip: String): Boolean = ipToLong(ip) != null

        fun isValidHostnameOrIp(target: String): Boolean {
            val cleaned = target.trim()
            if (cleaned.isEmpty() || cleaned.length > 253) return false
            if (cleaned.contains(" ") || cleaned.contains(";") || cleaned.contains("&") || cleaned.contains("|")) return false
            return isValidIpv4(cleaned) || Regex("^[a-zA-Z0-9._-]+$").matches(cleaned)
        }

        fun isPrivateIpv4(ip: String): Boolean {
            val parts = ip.split(".").mapNotNull { it.toIntOrNull() }
            if (parts.size != 4) return false
            return parts[0] == 10 ||
                (parts[0] == 172 && parts[1] in 16..31) ||
                (parts[0] == 192 && parts[1] == 168)
        }

        fun resolveHostIp(target: String): String? {
            return try {
                InetAddress.getByName(target.trim()).hostAddress
            } catch (_: Throwable) {
                null
            }
        }
    }
}
