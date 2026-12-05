package com.example.server

import android.util.Log
import com.example.data.DeviceVitals
import com.example.data.ModuleCatalog
import com.example.data.UserPreferences
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import org.json.JSONArray
import org.json.JSONObject
import java.io.BufferedReader
import java.io.InputStreamReader
import java.io.OutputStreamWriter
import java.net.InetSocketAddress
import java.net.ServerSocket
import java.net.Socket
import java.nio.charset.StandardCharsets
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.concurrent.atomic.AtomicLong

private const val TAG = "LocalWebServer"

data class ServerAccessLog(
    val id: Long,
    val timestamp: String,
    val method: String,
    val path: String,
    val remoteAddress: String,
    val statusCode: Int
)

/**
 * Lightweight embedded LAN HTTP/1.1 server built on java.net.ServerSocket.
 * Serves Venu's live Web Dashboard at / plus JSON telemetry endpoints (/api/overview, /api/modules, /health).
 */
class LocalWebServer(
    private val vitalsProvider: () -> DeviceVitals,
    private val prefsProvider: () -> UserPreferences,
    private val ftpStatusProvider: () -> Triple<Boolean, Int, Int> = { Triple(false, 2121, 0) },
    private val onAccessLog: (ServerAccessLog) -> Unit,
    private val onStateChanged: (running: Boolean, activePort: Int, errorMessage: String?) -> Unit
) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val logIdCounter = AtomicLong(1L)
    private val requestCounter = AtomicLong(0L)
    private var serverSocket: ServerSocket? = null
    private var acceptJob: Job? = null
    @Volatile
    private var startedAtMillis: Long = 0L

    val totalRequestsServed: Long
        get() = requestCounter.get()

    val serverUptimeMillis: Long
        get() = if (startedAtMillis > 0L && serverSocket?.isClosed == false) {
            (System.currentTimeMillis() - startedAtMillis).coerceAtLeast(0L)
        } else {
            0L
        }

    @Synchronized
    fun start(port: Int) {
        stopInternal(notify = false)
        try {
            val socket = ServerSocket()
            socket.reuseAddress = true
            socket.bind(InetSocketAddress("0.0.0.0", port))
            serverSocket = socket
            startedAtMillis = System.currentTimeMillis()
            onStateChanged(true, port, null)
            appendSystemLog("BOOT", "http://0.0.0.0:$port", "local", 200)

            acceptJob = scope.launch {
                while (isActive && !socket.isClosed) {
                    try {
                        val client = socket.accept()
                        launch { handleClient(client) }
                    } catch (e: Exception) {
                        if (!socket.isClosed) {
                            Log.w(TAG, "Accept error on port $port", e)
                        }
                    }
                }
            }
        } catch (e: Exception) {
            Log.e(TAG, "Failed to bind HTTP server on port $port", e)
            serverSocket = null
            startedAtMillis = 0L
            onStateChanged(false, port, e.localizedMessage ?: "Could not bind port $port")
        }
    }

    @Synchronized
    fun stop() {
        stopInternal(notify = true)
    }

    private fun stopInternal(notify: Boolean) {
        val prevPort = serverSocket?.localPort ?: prefsProvider().serverPort
        acceptJob?.cancel()
        acceptJob = null
        runCatching { serverSocket?.close() }
        serverSocket = null
        startedAtMillis = 0L
        if (notify) {
            appendSystemLog("STOP", "port:$prevPort", "local", 200)
            onStateChanged(false, prevPort, null)
        }
    }

    private fun handleClient(client: Socket) {
        client.use { sock ->
            sock.soTimeout = 5000
            val remote = sock.inetAddress?.hostAddress ?: "unknown"
            val reader = BufferedReader(InputStreamReader(sock.getInputStream(), StandardCharsets.UTF_8))
            val requestLine = reader.readLine() ?: return
            val parts = requestLine.split(" ")
            val method = parts.getOrNull(0)?.uppercase(Locale.US) ?: "GET"
            val rawTarget = parts.getOrNull(1) ?: "/"

            val headers = mutableMapOf<String, String>()
            var line = reader.readLine()
            while (!line.isNullOrEmpty()) {
                val colon = line.indexOf(':')
                if (colon > 0) {
                    val key = line.substring(0, colon).trim().lowercase(Locale.US)
                    val value = line.substring(colon + 1).trim()
                    headers[key] = value
                }
                line = reader.readLine()
            }

            val pathOnly = rawTarget.substringBefore('?')
            val queryString = rawTarget.substringAfter('?', "")
            val prefs = prefsProvider()

            // Optional token gate (health stays open for basic liveness probes)
            if (prefs.requireAuthToken && pathOnly != "/health") {
                val bearer = headers["authorization"]?.removePrefix("Bearer ")?.trim()
                val queryToken = queryString.split("&")
                    .mapNotNull { kv ->
                        val eq = kv.indexOf('=')
                        if (eq > 0 && kv.substring(0, eq) == "token") kv.substring(eq + 1) else null
                    }
                    .firstOrNull()
                if (bearer != prefs.authToken && queryToken != prefs.authToken) {
                    writeResponse(
                        sock,
                        401,
                        "Unauthorized",
                        "application/json; charset=utf-8",
                        JSONObject()
                            .put("error", "unauthorized")
                            .put("hint", "Append ?token=<token> or pass Authorization: Bearer <token>")
                            .toString()
                    )
                    recordLog(method, pathOnly, remote, 401)
                    return
                }
            }

            requestCounter.incrementAndGet()

            when {
                method != "GET" && method != "HEAD" -> {
                    writeResponse(sock, 405, "Method Not Allowed", "application/json; charset=utf-8", "{\"error\":\"method_not_allowed\"}")
                    recordLog(method, pathOnly, remote, 405)
                }
                pathOnly == "/health" -> {
                    val body = JSONObject()
                        .put("status", "ok")
                        .put("app", "Venu Server")
                        .put("owner", prefs.ownerName)
                        .put("requestsServed", requestCounter.get())
                        .put("serverUptimeMs", serverUptimeMillis)
                        .toString()
                    writeResponse(sock, 200, "OK", "application/json; charset=utf-8", body, headOnly = method == "HEAD")
                    recordLog(method, pathOnly, remote, 200)
                }
                pathOnly == "/api/overview" -> {
                    val body = buildOverviewJson(vitalsProvider(), prefs)
                    writeResponse(sock, 200, "OK", "application/json; charset=utf-8", body, headOnly = method == "HEAD")
                    recordLog(method, pathOnly, remote, 200)
                }
                pathOnly == "/api/modules" -> {
                    val body = buildModulesJson(vitalsProvider(), prefs)
                    writeResponse(sock, 200, "OK", "application/json; charset=utf-8", body, headOnly = method == "HEAD")
                    recordLog(method, pathOnly, remote, 200)
                }
                pathOnly == "/api/ftp" -> {
                    val (ftpOn, ftpPort, fileCount) = ftpStatusProvider()
                    val v = vitalsProvider()
                    val body = JSONObject()
                        .put("running", ftpOn)
                        .put("port", ftpPort)
                        .put("url", "ftp://${prefs.ftpUsername}@${v.lanIpAddress}:$ftpPort")
                        .put("readOnly", prefs.ftpReadOnly)
                        .put("allowAnonymous", prefs.ftpAllowAnonymous)
                        .put("sharedFiles", fileCount)
                        .toString()
                    writeResponse(sock, 200, "OK", "application/json; charset=utf-8", body, headOnly = method == "HEAD")
                    recordLog(method, pathOnly, remote, 200)
                }
                pathOnly == "/" || pathOnly == "/index.html" -> {
                    val html = buildDashboardHtml(vitalsProvider(), prefs)
                    writeResponse(sock, 200, "OK", "text/html; charset=utf-8", html, headOnly = method == "HEAD")
                    recordLog(method, pathOnly, remote, 200)
                }
                else -> {
                    writeResponse(sock, 404, "Not Found", "application/json; charset=utf-8", "{\"error\":\"not_found\"}")
                    recordLog(method, pathOnly, remote, 404)
                }
            }
        }
    }

    private fun writeResponse(
        socket: Socket,
        statusCode: Int,
        statusText: String,
        contentType: String,
        body: String,
        headOnly: Boolean = false
    ) {
        val bytes = body.toByteArray(StandardCharsets.UTF_8)
        val header = buildString {
            append("HTTP/1.1 $statusCode $statusText\r\n")
            append("Content-Type: $contentType\r\n")
            append("Content-Length: ${bytes.size}\r\n")
            append("Cache-Control: no-store\r\n")
            append("Connection: close\r\n")
            append("X-Powered-By: Venu-Server\r\n")
            append("\r\n")
        }
        val out = socket.getOutputStream()
        out.write(header.toByteArray(StandardCharsets.UTF_8))
        if (!headOnly) {
            out.write(bytes)
        }
        out.flush()
    }

    private fun recordLog(method: String, path: String, remote: String, status: Int) {
        val time = SimpleDateFormat("HH:mm:ss", Locale.US).format(Date())
        onAccessLog(
            ServerAccessLog(
                id = logIdCounter.getAndIncrement(),
                timestamp = time,
                method = method,
                path = path,
                remoteAddress = remote,
                statusCode = status
            )
        )
    }

    private fun appendSystemLog(method: String, path: String, remote: String, status: Int) {
        recordLog(method, path, remote, status)
    }

    private fun buildOverviewJson(vitals: DeviceVitals, prefs: UserPreferences): String {
        return JSONObject()
            .put("app", "Venu Server")
            .put("owner", prefs.ownerName)
            .put("deviceModel", vitals.deviceModel)
            .put("androidVersion", vitals.androidVersion)
            .put("abi", vitals.primaryAbi)
            .put("cpuCores", vitals.cpuCores)
            .put("lanIp", vitals.lanIpAddress)
            .put("port", prefs.serverPort)
            .put("ramUsedMb", vitals.usedRamMb)
            .put("ramTotalMb", vitals.totalRamMb)
            .put("ramPercent", (vitals.ramUsageFraction * 100).toInt())
            .put("storageUsedGb", String.format(Locale.US, "%.1f", vitals.usedStorageGb))
            .put("storageTotalGb", String.format(Locale.US, "%.1f", vitals.totalStorageGb))
            .put("storagePercent", (vitals.storageUsageFraction * 100).toInt())
            .put("batteryPercent", vitals.batteryPercent)
            .put("batteryTempC", String.format(Locale.US, "%.1f", vitals.batteryTempC))
            .put("isCharging", vitals.isCharging)
            .put("uptime", vitals.uptimeFormatted)
            .put("requestsServed", requestCounter.get())
            .put("enabledModules", prefs.enabledModuleIds.size)
            .toString()
    }

    private fun buildModulesJson(vitals: DeviceVitals, prefs: UserPreferences): String {
        val arr = JSONArray()
        for (mod in ModuleCatalog.all) {
            arr.put(
                JSONObject()
                    .put("id", mod.id)
                    .put("name", mod.name)
                    .put("category", mod.category.label)
                    .put("port", mod.defaultPort)
                    .put("memory", mod.memoryRangeLabel)
                    .put("cpu", mod.cpuProfile.label)
                    .put("enabled", mod.id in prefs.enabledModuleIds)
                    .put("fit", ModuleCatalog.evaluateRamFit(mod, vitals).label)
            )
        }
        return JSONObject()
            .put("owner", prefs.ownerName)
            .put("modules", arr)
            .toString()
    }

    private fun buildDashboardHtml(vitals: DeviceVitals, prefs: UserPreferences): String {
        val accentHex = String.format(Locale.US, "#%06X", (prefs.accentPalette.previewHex and 0xFFFFFFL))
        val safeOwner = escapeHtml(prefs.ownerName)
        val safeModel = escapeHtml(vitals.deviceModel)
        val tokenSuffix = if (prefs.requireAuthToken) "?token=${escapeHtml(prefs.authToken)}" else ""
        return """
            <!doctype html>
            <html lang="en">
            <head>
              <meta charset="utf-8" />
              <meta name="viewport" content="width=device-width,initial-scale=1" />
              <title>Venu Server — $safeOwner</title>
              <style>
                :root { --accent: $accentHex; --bg: #081214; --card: #0f1d20; --border: #1e3338; --text: #e6f2f4; --muted: #8aa4aa; }
                * { box-sizing: border-box; margin: 0; padding: 0; }
                body { font-family: system-ui, -apple-system, sans-serif; background: var(--bg); color: var(--text); padding: 24px; max-width: 960px; margin: 0 auto; }
                header { display: flex; justify-content: space-between; align-items: center; gap: 16px; border-bottom: 1px solid var(--border); padding-bottom: 18px; margin-bottom: 24px; flex-wrap: wrap; }
                .badge { display: inline-flex; align-items: center; gap: 8px; padding: 6px 12px; border-radius: 999px; background: color-mix(in srgb, var(--accent) 16%, transparent); color: var(--accent); font-weight: 600; font-size: 13px; border: 1px solid color-mix(in srgb, var(--accent) 40%, transparent); }
                .dot { width: 8px; height: 8px; border-radius: 50%; background: var(--accent); }
                h1 { font-size: 24px; letter-spacing: -0.02em; }
                .sub { color: var(--muted); font-size: 14px; margin-top: 4px; }
                .grid { display: grid; grid-template-columns: repeat(auto-fit, minmax(200px, 1fr)); gap: 14px; margin-bottom: 24px; }
                .card { background: var(--card); border: 1px solid var(--border); border-radius: 14px; padding: 16px; }
                .label { color: var(--muted); font-size: 12px; text-transform: uppercase; letter-spacing: 0.08em; }
                .val { font-size: 26px; font-weight: 700; margin-top: 8px; color: var(--text); font-variant-numeric: tabular-nums; }
                .meta { color: var(--muted); font-size: 13px; margin-top: 4px; }
                .bar { height: 6px; border-radius: 99px; background: #192b2f; overflow: hidden; margin-top: 10px; }
                .fill { height: 100%; background: var(--accent); border-radius: 99px; transition: width 0.4s ease; }
                table { width: 100%; border-collapse: collapse; margin-top: 12px; font-size: 14px; }
                th, td { text-align: left; padding: 10px 8px; border-bottom: 1px solid var(--border); }
                th { color: var(--muted); font-weight: 600; font-size: 12px; text-transform: uppercase; }
                .pill-on { color: var(--accent); font-weight: 600; }
                .pill-off { color: var(--muted); }
                footer { margin-top: 28px; color: var(--muted); font-size: 12px; text-align: center; }
              </style>
            </head>
            <body>
              <header>
                <div>
                  <h1>Venu Server</h1>
                  <div class="sub">Owner: <strong>$safeOwner</strong> &middot; $safeModel &middot; <span id="uptime">${escapeHtml(vitals.uptimeFormatted)}</span></div>
                </div>
                <div class="badge"><span class="dot"></span> LIVE LAN NODE</div>
              </header>
              <section class="grid">
                <div class="card">
                  <div class="label">Memory (RAM)</div>
                  <div class="val" id="ramPct">${(vitals.ramUsageFraction * 100).toInt()}%</div>
                  <div class="meta" id="ramMeta">${vitals.usedRamMb} / ${vitals.totalRamMb} MB</div>
                  <div class="bar"><div class="fill" id="ramBar" style="width:${(vitals.ramUsageFraction * 100).toInt()}%"></div></div>
                </div>
                <div class="card">
                  <div class="label">Storage</div>
                  <div class="val" id="stoPct">${(vitals.storageUsageFraction * 100).toInt()}%</div>
                  <div class="meta" id="stoMeta">${String.format(Locale.US, "%.1f", vitals.usedStorageGb)} / ${String.format(Locale.US, "%.1f", vitals.totalStorageGb)} GB</div>
                  <div class="bar"><div class="fill" id="stoBar" style="width:${(vitals.storageUsageFraction * 100).toInt()}%"></div></div>
                </div>
                <div class="card">
                  <div class="label">Battery &amp; Thermal</div>
                  <div class="val" id="batPct">${if (vitals.batteryPercent >= 0) "${vitals.batteryPercent}%" else "N/A"}</div>
                  <div class="meta" id="batMeta">${String.format(Locale.US, "%.1f", vitals.batteryTempC)} &deg;C</div>
                </div>
                <div class="card">
                  <div class="label">HTTP Requests</div>
                  <div class="val" id="reqs">${requestCounter.get()}</div>
                  <div class="meta" id="addr">${escapeHtml(vitals.lanIpAddress)}:${prefs.serverPort}</div>
                </div>
              </section>
              <section class="card">
                <div class="label">Tracked Server Modules</div>
                <table>
                  <thead><tr><th>Module</th><th>Port</th><th>Memory</th><th>Fit</th><th>Status</th></tr></thead>
                  <tbody id="modBody"><tr><td colspan="5" class="meta">Loading modules&hellip;</td></tr></tbody>
                </table>
              </section>
              <footer>Served directly from $safeOwner&rsquo;s Android device &middot; Auto-refreshes every 5s &middot; API: /api/overview, /api/modules, /health</footer>
              <script>
                const suffix = "$tokenSuffix";
                async function refresh() {
                  try {
                    const [ov, mods] = await Promise.all([
                      fetch("/api/overview" + suffix).then(r => r.json()),
                      fetch("/api/modules" + suffix).then(r => r.json())
                    ]);
                    document.getElementById("ramPct").textContent = ov.ramPercent + "%";
                    document.getElementById("ramMeta").textContent = ov.ramUsedMb + " / " + ov.ramTotalMb + " MB";
                    document.getElementById("ramBar").style.width = ov.ramPercent + "%";
                    document.getElementById("stoPct").textContent = ov.storagePercent + "%";
                    document.getElementById("stoMeta").textContent = ov.storageUsedGb + " / " + ov.storageTotalGb + " GB";
                    document.getElementById("stoBar").style.width = ov.storagePercent + "%";
                    document.getElementById("batPct").textContent = ov.batteryPercent >= 0 ? ov.batteryPercent + "%" : "N/A";
                    document.getElementById("batMeta").textContent = ov.batteryTempC + " °C" + (ov.isCharging ? " · Charging" : "");
                    document.getElementById("reqs").textContent = ov.requestsServed;
                    document.getElementById("uptime").textContent = "Uptime " + ov.uptime;
                    const tb = document.getElementById("modBody");
                    tb.textContent = "";
                    for (const m of mods.modules.filter(x => x.enabled)) {
                      const tr = document.createElement("tr");
                      const cells = [m.name, m.port, m.memory, m.fit, m.enabled ? "Tracked" : "Off"];
                      cells.forEach((val, idx) => {
                        const td = document.createElement("td");
                        td.textContent = val;
                        if (idx === 4) td.className = m.enabled ? "pill-on" : "pill-off";
                        tr.appendChild(td);
                      });
                      tb.appendChild(tr);
                    }
                  } catch (e) {}
                }
                refresh();
                setInterval(refresh, 5000);
              </script>
            </body>
            </html>
        """.trimIndent()
    }

    private fun escapeHtml(raw: String): String = buildString(raw.length) {
        for (ch in raw) {
            when (ch) {
                '<' -> append("&lt;")
                '>' -> append("&gt;")
                '&' -> append("&amp;")
                '"' -> append("&quot;")
                '\'' -> append("&#39;")
                else -> append(ch)
            }
        }
    }
}
