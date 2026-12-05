package com.example.data

import android.app.ActivityManager
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.os.BatteryManager
import android.os.Build
import android.os.Environment
import android.os.StatFs
import android.os.SystemClock
import java.net.Inet4Address
import java.net.NetworkInterface
import java.util.Locale

data class DeviceVitals(
    val deviceModel: String = "${Build.MANUFACTURER} ${Build.MODEL}".trim(),
    val androidVersion: String = "Android ${Build.VERSION.RELEASE} (API ${Build.VERSION.SDK_INT})",
    val primaryAbi: String = Build.SUPPORTED_ABIS.firstOrNull() ?: "unknown",
    val is64Bit: Boolean = Build.SUPPORTED_64_BIT_ABIS.isNotEmpty(),
    val cpuCores: Int = Runtime.getRuntime().availableProcessors(),
    val totalRamMb: Long = 0L,
    val usedRamMb: Long = 0L,
    val availableRamMb: Long = 0L,
    val ramUsageFraction: Float = 0f,
    val isLowMemory: Boolean = false,
    val totalStorageGb: Float = 0f,
    val usedStorageGb: Float = 0f,
    val freeStorageGb: Float = 0f,
    val storageUsageFraction: Float = 0f,
    val batteryPercent: Int = -1,
    val batteryTempC: Float = 0f,
    val isCharging: Boolean = false,
    val batteryChargeSource: String = "Battery",
    val batteryVoltageMv: Int = 0,
    val lanIpAddress: String = "127.0.0.1",
    val networkInterfaceName: String = "lo",
    val uptimeMillis: Long = 0L,
    val appHeapUsedMb: Float = 0f,
    val appHeapMaxMb: Float = 0f
) {
    val totalRamGbFormatted: String
        get() = String.format(Locale.US, "%.1f GB", totalRamMb / 1024f)

    val usedRamGbFormatted: String
        get() = String.format(Locale.US, "%.1f GB", usedRamMb / 1024f)

    val freeRamGbFormatted: String
        get() = String.format(Locale.US, "%.1f GB", availableRamMb / 1024f)

    val uptimeFormatted: String
        get() {
            val totalSeconds = uptimeMillis / 1000L
            val days = totalSeconds / 86400
            val hours = (totalSeconds % 86400) / 3600
            val minutes = (totalSeconds % 3600) / 60
            return when {
                days > 0 -> "${days}d ${hours}h ${minutes}m"
                hours > 0 -> "${hours}h ${minutes}m"
                else -> "${minutes}m ${totalSeconds % 60}s"
            }
        }

    val thermalStatusLabel: String
        get() = when {
            batteryTempC <= 0f -> "Unknown"
            batteryTempC < 34f -> "Cool"
            batteryTempC < 40f -> "Optimal"
            batteryTempC < 44f -> "Warm"
            else -> "Hot"
        }

    fun toAiContextSummary(ownerName: String, serverRunning: Boolean, serverPort: Int, enabledCount: Int): String {
        val ramPct = (ramUsageFraction * 100).toInt()
        val storagePct = (storageUsageFraction * 100).toInt()
        return buildString {
            appendLine("Live Venu Server Node Telemetry:")
            appendLine("- Owner: $ownerName")
            appendLine("- Device: $deviceModel ($androidVersion, ABI: $primaryAbi, 64-bit: $is64Bit, CPU cores: $cpuCores)")
            appendLine("- RAM: $usedRamMb MB / $totalRamMb MB used ($ramPct%, $availableRamMb MB free)")
            appendLine("- Internal Storage: ${String.format(Locale.US, "%.1f", usedStorageGb)} GB / ${String.format(Locale.US, "%.1f", totalStorageGb)} GB ($storagePct% used, ${String.format(Locale.US, "%.1f", freeStorageGb)} GB free)")
            if (batteryPercent >= 0) {
                appendLine("- Battery: $batteryPercent% (${if (isCharging) "Charging via $batteryChargeSource" else "Discharging"}), Temp: ${String.format(Locale.US, "%.1f", batteryTempC)}°C ($thermalStatusLabel)")
            }
            appendLine("- LAN IP: $lanIpAddress (interface: $networkInterfaceName)")
            appendLine("- Device Uptime: $uptimeFormatted")
            appendLine("- Embedded HTTP Dashboard Server: ${if (serverRunning) "ONLINE at http://$lanIpAddress:$serverPort" else "STOPPED (configured port $serverPort)"}")
            appendLine("- Tracked Server Modules: $enabledCount enabled in dashboard catalog")
        }
    }
}

object DeviceVitalsReader {

    fun read(context: Context): DeviceVitals {
        val activityManager = context.getSystemService(Context.ACTIVITY_SERVICE) as? ActivityManager
        val memInfo = ActivityManager.MemoryInfo()
        activityManager?.getMemoryInfo(memInfo)

        val totalRamMb = memInfo.totalMem / (1024L * 1024L)
        val availRamMb = memInfo.availMem / (1024L * 1024L)
        val usedRamMb = (totalRamMb - availRamMb).coerceAtLeast(0L)
        val ramFraction = if (totalRamMb > 0L) (usedRamMb.toFloat() / totalRamMb.toFloat()).coerceIn(0f, 1f) else 0f

        val statFs = runCatching { StatFs(Environment.getDataDirectory().path) }.getOrNull()
        val totalBytes = statFs?.totalBytes ?: 0L
        val availBytes = statFs?.availableBytes ?: 0L
        val usedBytes = (totalBytes - availBytes).coerceAtLeast(0L)
        val bytesPerGb = 1024f * 1024f * 1024f
        val storageFraction = if (totalBytes > 0L) (usedBytes.toFloat() / totalBytes.toFloat()).coerceIn(0f, 1f) else 0f

        val batteryIntent = runCatching {
            context.registerReceiver(null, IntentFilter(Intent.ACTION_BATTERY_CHANGED))
        }.getOrNull()

        val level = batteryIntent?.getIntExtra(BatteryManager.EXTRA_LEVEL, -1) ?: -1
        val scale = batteryIntent?.getIntExtra(BatteryManager.EXTRA_SCALE, 100) ?: 100
        val batteryPct = if (level >= 0 && scale > 0) ((level * 100f) / scale).toInt().coerceIn(0, 100) else -1
        val tempTenths = batteryIntent?.getIntExtra(BatteryManager.EXTRA_TEMPERATURE, 0) ?: 0
        val tempC = tempTenths / 10f
        val status = batteryIntent?.getIntExtra(BatteryManager.EXTRA_STATUS, -1) ?: -1
        val isCharging = status == BatteryManager.BATTERY_STATUS_CHARGING || status == BatteryManager.BATTERY_STATUS_FULL
        val plugged = batteryIntent?.getIntExtra(BatteryManager.EXTRA_PLUGGED, 0) ?: 0
        val source = when (plugged) {
            BatteryManager.BATTERY_PLUGGED_AC -> "AC Power"
            BatteryManager.BATTERY_PLUGGED_USB -> "USB"
            BatteryManager.BATTERY_PLUGGED_WIRELESS -> "Wireless"
            else -> "Battery"
        }
        val voltage = batteryIntent?.getIntExtra(BatteryManager.EXTRA_VOLTAGE, 0) ?: 0

        val (ip, iface) = readLanAddress()

        val runtime = Runtime.getRuntime()
        val heapUsed = (runtime.totalMemory() - runtime.freeMemory()) / (1024f * 1024f)
        val heapMax = runtime.maxMemory() / (1024f * 1024f)

        val modelName = buildString {
            val mfg = Build.MANUFACTURER.orEmpty().trim()
            val mdl = Build.MODEL.orEmpty().trim()
            if (mdl.lowercase(Locale.US).startsWith(mfg.lowercase(Locale.US))) {
                append(mdl)
            } else {
                append(mfg.replaceFirstChar { it.uppercase(Locale.US) })
                if (mfg.isNotEmpty() && mdl.isNotEmpty()) append(" ")
                append(mdl)
            }
        }.ifBlank { "Android Node" }

        return DeviceVitals(
            deviceModel = modelName,
            totalRamMb = totalRamMb,
            usedRamMb = usedRamMb,
            availableRamMb = availRamMb,
            ramUsageFraction = ramFraction,
            isLowMemory = memInfo.lowMemory,
            totalStorageGb = totalBytes / bytesPerGb,
            usedStorageGb = usedBytes / bytesPerGb,
            freeStorageGb = availBytes / bytesPerGb,
            storageUsageFraction = storageFraction,
            batteryPercent = batteryPct,
            batteryTempC = tempC,
            isCharging = isCharging,
            batteryChargeSource = source,
            batteryVoltageMv = voltage,
            lanIpAddress = ip,
            networkInterfaceName = iface,
            uptimeMillis = SystemClock.elapsedRealtime(),
            appHeapUsedMb = heapUsed,
            appHeapMaxMb = heapMax
        )
    }

    private fun readLanAddress(): Pair<String, String> {
        return runCatching {
            val candidates = mutableListOf<Pair<String, String>>()
            val interfaces = NetworkInterface.getNetworkInterfaces() ?: return "127.0.0.1" to "lo"
            while (interfaces.hasMoreElements()) {
                val iface = interfaces.nextElement()
                if (!iface.isUp || iface.isLoopback) continue
                val addrs = iface.inetAddresses
                while (addrs.hasMoreElements()) {
                    val addr = addrs.nextElement()
                    if (addr is Inet4Address && !addr.isLoopbackAddress) {
                        val host = addr.hostAddress ?: continue
                        candidates.add(host to iface.name)
                    }
                }
            }
            // Prefer Wi-Fi / Ethernet over cellular / virtual
            candidates.firstOrNull { (_, name) ->
                name.startsWith("wlan") || name.startsWith("eth") || name.startsWith("en")
            } ?: candidates.firstOrNull() ?: ("127.0.0.1" to "lo")
        }.getOrDefault("127.0.0.1" to "lo")
    }
}
