package com.example.server

import android.util.Log
import com.example.data.UserPreferences
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import java.io.BufferedInputStream
import java.io.BufferedOutputStream
import java.io.BufferedReader
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.io.InputStreamReader
import java.io.OutputStreamWriter
import java.io.PrintWriter
import java.io.RandomAccessFile
import java.net.InetSocketAddress
import java.net.ServerSocket
import java.net.Socket
import java.nio.charset.StandardCharsets
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.TimeZone
import java.util.concurrent.atomic.AtomicInteger
import java.util.concurrent.atomic.AtomicLong

private const val TAG = "LocalFtpServer"
private const val BUFFER_SIZE = 32 * 1024

data class FtpLogEntry(
    val id: Long,
    val timestamp: String,
    val clientIp: String,
    val command: String,
    val detail: String,
    val replyCode: Int
)

data class FtpMetricsSnapshot(
    val activeClients: Int,
    val bytesUploaded: Long,
    val bytesDownloaded: Long,
    val filesTransferred: Long
)

/**
 * Pure-Kotlin RFC 959 / RFC 2428 / RFC 3659 embedded FTP server built on java.net.ServerSocket.
 * Supports PASV, EPSV, PORT, LIST, NLST, MLSD, MLST, RETR, STOR, APPE, REST, SIZE, MDTM,
 * MKD, RMD, DELE, RNFR/RNTO with canonical path containment inside [rootDir].
 */
class LocalFtpServer(
    private val rootDir: File,
    private val lanIpProvider: () -> String,
    private val prefsProvider: () -> UserPreferences,
    private val onLog: (FtpLogEntry) -> Unit,
    private val onMetricsChanged: (FtpMetricsSnapshot) -> Unit,
    private val onFilesChanged: () -> Unit,
    private val onStateChanged: (running: Boolean, activePort: Int, errorMessage: String?) -> Unit
) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val logId = AtomicLong(1L)
    private val activeClients = AtomicInteger(0)
    private val bytesUploaded = AtomicLong(0L)
    private val bytesDownloaded = AtomicLong(0L)
    private val filesTransferred = AtomicLong(0L)

    private var controlSocket: ServerSocket? = null
    private var acceptJob: Job? = null
    @Volatile
    private var startedAtMillis: Long = 0L

    private val canonicalRoot: File by lazy {
        if (!rootDir.exists()) rootDir.mkdirs()
        rootDir.canonicalFile
    }

    val uptimeMillis: Long
        get() = if (startedAtMillis > 0L && controlSocket?.isClosed == false) {
            (System.currentTimeMillis() - startedAtMillis).coerceAtLeast(0L)
        } else {
            0L
        }

    fun ensureRootPrepared(ownerName: String) {
        if (!rootDir.exists()) rootDir.mkdirs()
        val existing = rootDir.listFiles()
        if (existing.isNullOrEmpty()) {
            val readme = File(rootDir, "README_VENU_FTP.txt")
            runCatching {
                readme.writeText(
                    """
                    Welcome to Venu Server FTP!
                    Owner: $ownerName

                    Connect from FileZilla, WinSCP, Windows Explorer, Finder, or any FTP client:
                    - Protocol: FTP (Plain FTP over trusted LAN)
                    - Host: your phone's LAN IP shown in the app
                    - Port: 2121 (default)
                    - Username / Password: as shown in the FTP tab

                    All files uploaded here are safely stored inside Venu Server's shared directory.
                    """.trimIndent() + "\n"
                )
            }
        }
    }

    @Synchronized
    fun start(port: Int) {
        stopInternal(notify = false)
        ensureRootPrepared(prefsProvider().ownerName)
        try {
            val server = ServerSocket()
            server.reuseAddress = true
            server.bind(InetSocketAddress("0.0.0.0", port))
            controlSocket = server
            startedAtMillis = System.currentTimeMillis()
            onStateChanged(true, port, null)
            emitLog("local", "BOOT", "ftp://0.0.0.0:$port (root: ${canonicalRoot.name})", 220)

            acceptJob = scope.launch {
                while (isActive && !server.isClosed) {
                    try {
                        val client = server.accept()
                        launch { handleSession(client) }
                    } catch (e: Exception) {
                        if (!server.isClosed) {
                            Log.w(TAG, "FTP accept error on port $port", e)
                        }
                    }
                }
            }
        } catch (e: Exception) {
            Log.e(TAG, "Failed to bind FTP server on port $port", e)
            controlSocket = null
            startedAtMillis = 0L
            onStateChanged(false, port, e.localizedMessage ?: "Could not bind FTP port $port")
        }
    }

    @Synchronized
    fun stop() {
        stopInternal(notify = true)
    }

    private fun stopInternal(notify: Boolean) {
        val prevPort = controlSocket?.localPort ?: prefsProvider().ftpPort
        acceptJob?.cancel()
        acceptJob = null
        runCatching { controlSocket?.close() }
        controlSocket = null
        startedAtMillis = 0L
        if (notify) {
            emitLog("local", "STOP", "port:$prevPort", 221)
            onStateChanged(false, prevPort, null)
        }
    }

    private fun handleSession(socket: Socket) {
        val clientIp = socket.inetAddress?.hostAddress ?: "unknown"
        activeClients.incrementAndGet()
        publishMetrics()
        emitLog(clientIp, "CONN", "Client connected", 220)

        var pasvServer: ServerSocket? = null
        var activeDataTarget: InetSocketAddress? = null
        var pendingUser: String? = null
        var authenticated = false
        var currentVirtualDir = "/"
        var restartOffset = 0L
        var renameSource: File? = null
        var binaryMode = true

        try {
            socket.use { sock ->
                sock.soTimeout = 180_000
                val reader = BufferedReader(InputStreamReader(sock.getInputStream(), StandardCharsets.UTF_8))
                val writer = PrintWriter(OutputStreamWriter(sock.getOutputStream(), StandardCharsets.UTF_8), true)

                fun send(code: Int, message: String) {
                    writer.print("$code $message\r\n")
                    writer.flush()
                }

                fun sendRaw(line: String) {
                    writer.print("$line\r\n")
                    writer.flush()
                }

                fun closePasv() {
                    runCatching { pasvServer?.close() }
                    pasvServer = null
                }

                fun openDataSocket(): Socket? {
                    val pasv = pasvServer
                    if (pasv != null && !pasv.isClosed) {
                        pasv.soTimeout = 20_000
                        return try {
                            pasv.accept()
                        } finally {
                            closePasv()
                        }
                    }
                    val target = activeDataTarget
                    if (target != null) {
                        activeDataTarget = null
                        return Socket().apply {
                            connect(target, 15_000)
                        }
                    }
                    return null
                }

                val owner = prefsProvider().ownerName
                send(220, "Venu Server FTP ready (owner: $owner)")

                while (true) {
                    val rawLine = reader.readLine() ?: break
                    val trimmed = rawLine.trimEnd('\r', '\n')
                    if (trimmed.isEmpty()) continue

                    val spaceIdx = trimmed.indexOf(' ')
                    val cmd = (if (spaceIdx > 0) trimmed.substring(0, spaceIdx) else trimmed)
                        .uppercase(Locale.US)
                    val arg = if (spaceIdx > 0) trimmed.substring(spaceIdx + 1).trim() else ""

                    val prefs = prefsProvider()

                    when (cmd) {
                        "AUTH" -> {
                            send(502, "Plain FTP over LAN; TLS not enabled.")
                        }
                        "USER" -> {
                            pendingUser = arg
                            authenticated = false
                            if (prefs.ftpAllowAnonymous && (arg.equals("anonymous", true) || arg.equals("ftp", true))) {
                                send(331, "Anonymous login allowed, send any password.")
                            } else {
                                send(331, "User $arg OK. Password required.")
                            }
                            emitLog(clientIp, "USER", arg, 331)
                        }
                        "PASS" -> {
                            val user = pendingUser.orEmpty()
                            val isAnon = prefs.ftpAllowAnonymous &&
                                (user.equals("anonymous", true) || user.equals("ftp", true))
                            val validCreds = user == prefs.ftpUsername && arg == prefs.ftpPassword
                            if (isAnon || validCreds) {
                                authenticated = true
                                send(230, "Welcome to Venu Server, $user.")
                                emitLog(clientIp, "PASS", "Authenticated ($user)", 230)
                            } else {
                                authenticated = false
                                send(530, "Login incorrect.")
                                emitLog(clientIp, "PASS", "Failed login ($user)", 530)
                            }
                        }
                        "SYST" -> send(215, "UNIX Type: L8")
                        "FEAT" -> {
                            sendRaw("211-Features:")
                            sendRaw(" UTF8")
                            sendRaw(" SIZE")
                            sendRaw(" MDTM")
                            sendRaw(" PASV")
                            sendRaw(" EPSV")
                            sendRaw(" REST STREAM")
                            sendRaw(" MLST type*;size*;modify*;perm*;")
                            sendRaw(" MLSD")
                            send(211, "End")
                        }
                        "OPTS" -> {
                            if (arg.uppercase(Locale.US).startsWith("UTF8")) {
                                send(200, "UTF8 mode enabled.")
                            } else {
                                send(501, "Option not supported.")
                            }
                        }
                        "NOOP" -> send(200, "OK")
                        "HELP" -> send(214, "Venu Server FTP supports USER PASS PWD CWD CDUP LIST NLSD MLSD RETR STOR APPE DELE MKD RMD RNFR RNTO SIZE MDTM PASV EPSV PORT REST QUIT.")
                        "QUIT" -> {
                            send(221, "Goodbye from Venu Server.")
                            emitLog(clientIp, "QUIT", "Disconnected", 221)
                            break
                        }
                        else -> {
                            if (!authenticated) {
                                send(530, "Please log in with USER and PASS.")
                                continue
                            }

                            when (cmd) {
                                "PWD", "XPWD" -> send(257, "\"$currentVirtualDir\" is current directory.")
                                "TYPE" -> {
                                    binaryMode = !arg.uppercase(Locale.US).startsWith("A")
                                    send(200, "Type set to ${if (binaryMode) "I (Binary)" else "A (ASCII)"}.")
                                }
                                "MODE" -> {
                                    if (arg.equals("S", true)) send(200, "Mode set to Stream.")
                                    else send(504, "Only Stream mode is supported.")
                                }
                                "STRU" -> {
                                    if (arg.equals("F", true)) send(200, "Structure set to File.")
                                    else send(504, "Only File structure is supported.")
                                }
                                "CWD", "XCWD" -> {
                                    val target = resolveSafeFile(currentVirtualDir, arg.ifBlank { "/" })
                                    if (target != null && target.exists() && target.isDirectory) {
                                        currentVirtualDir = toVirtualPath(target)
                                        send(250, "Directory changed to $currentVirtualDir")
                                    } else {
                                        send(550, "Directory not found.")
                                    }
                                }
                                "CDUP", "XCUP" -> {
                                    val target = resolveSafeFile(currentVirtualDir, "..")
                                    currentVirtualDir = if (target != null) toVirtualPath(target) else "/"
                                    send(250, "Directory changed to $currentVirtualDir")
                                }
                                "PASV" -> {
                                    closePasv()
                                    activeDataTarget = null
                                    val dataServer = ServerSocket(0)
                                    pasvServer = dataServer
                                    val p = dataServer.localPort
                                    val localAddr = sock.localAddress?.hostAddress
                                        ?.takeIf { it.count { ch -> ch == '.' } == 3 && it != "0.0.0.0" }
                                        ?: lanIpProvider()
                                    val ipParts = localAddr.split(".")
                                    val formattedIp = if (ipParts.size == 4) ipParts.joinToString(",") else "127,0,0,1"
                                    send(227, "Entering Passive Mode ($formattedIp,${p / 256},${p % 256}).")
                                }
                                "EPSV" -> {
                                    closePasv()
                                    activeDataTarget = null
                                    val dataServer = ServerSocket(0)
                                    pasvServer = dataServer
                                    send(229, "Entering Extended Passive Mode (|||${dataServer.localPort}|)")
                                }
                                "PORT" -> {
                                    closePasv()
                                    val parsed = parsePortCommand(arg)
                                    if (parsed == null) {
                                        send(501, "Invalid PORT parameter.")
                                    } else if (parsed.first != clientIp && clientIp != "127.0.0.1") {
                                        // Guard against FTP bounce attacks
                                        send(504, "PORT address must match connected client.")
                                    } else {
                                        activeDataTarget = InetSocketAddress(parsed.first, parsed.second)
                                        send(200, "PORT command successful.")
                                    }
                                }
                                "REST" -> {
                                    val offset = arg.toLongOrNull()
                                    if (offset != null && offset >= 0L) {
                                        restartOffset = offset
                                        send(350, "Restarting at $offset.")
                                    } else {
                                        send(501, "Invalid restart offset.")
                                    }
                                }
                                "SIZE" -> {
                                    val file = resolveSafeFile(currentVirtualDir, arg)
                                    if (file != null && file.exists() && file.isFile) {
                                        send(213, file.length().toString())
                                    } else {
                                        send(550, "File not found.")
                                    }
                                }
                                "MDTM" -> {
                                    val file = resolveSafeFile(currentVirtualDir, arg)
                                    if (file != null && file.exists()) {
                                        send(213, formatMdtm(file.lastModified()))
                                    } else {
                                        send(550, "File not found.")
                                    }
                                }
                                "STAT" -> {
                                    if (arg.isBlank()) {
                                        send(211, "Venu Server FTP: ${activeClients.get()} active client(s).")
                                    } else {
                                        val target = resolveSafeFile(currentVirtualDir, arg)
                                        if (target != null && target.exists()) {
                                            sendRaw("213-Status of $arg:")
                                            val entries = if (target.isDirectory) {
                                                target.listFiles()?.sortedBy { it.name.lowercase() }.orEmpty()
                                            } else {
                                                listOf(target)
                                            }
                                            entries.forEach { sendRaw(" " + formatUnixListLine(it, prefs.ownerName)) }
                                            send(213, "End of status.")
                                        } else {
                                            send(550, "Not found.")
                                        }
                                    }
                                }
                                "MLST" -> {
                                    val target = resolveSafeFile(currentVirtualDir, arg.ifBlank { "." })
                                    if (target != null && target.exists()) {
                                        sendRaw("250-Listing ${target.name}")
                                        sendRaw(" " + formatMlsEntry(target, prefs.ftpReadOnly))
                                        send(250, "End")
                                    } else {
                                        send(550, "Not found.")
                                    }
                                }
                                "LIST", "NLST", "MLSD" -> {
                                    val cleanArg = arg.split(" ")
                                        .filterNot { it.startsWith("-") && cmd != "MLSD" }
                                        .joinToString(" ")
                                    val target = resolveSafeFile(currentVirtualDir, cleanArg.ifBlank { "." })
                                    if (target == null || !target.exists()) {
                                        send(550, "Path not found.")
                                        continue
                                    }
                                    send(150, "Opening data connection for directory listing.")
                                    val dataSock = openDataSocket()
                                    if (dataSock == null) {
                                        send(425, "Use PASV, EPSV, or PORT first.")
                                        continue
                                    }
                                    try {
                                        dataSock.use { ds ->
                                            val out = PrintWriter(OutputStreamWriter(ds.getOutputStream(), StandardCharsets.UTF_8), true)
                                            val files = if (target.isDirectory) {
                                                target.listFiles()
                                                    ?.sortedWith(compareByDescending<File> { it.isDirectory }.thenBy { it.name.lowercase() })
                                                    .orEmpty()
                                            } else {
                                                listOf(target)
                                            }
                                            for (f in files) {
                                                val line = when (cmd) {
                                                    "NLST" -> f.name
                                                    "MLSD" -> formatMlsEntry(f, prefs.ftpReadOnly)
                                                    else -> formatUnixListLine(f, prefs.ownerName)
                                                }
                                                out.print("$line\r\n")
                                            }
                                            out.flush()
                                        }
                                        send(226, "Directory transfer complete.")
                                    } catch (e: Exception) {
                                        send(426, "Connection closed; listing aborted.")
                                    }
                                }
                                "RETR" -> {
                                    val file = resolveSafeFile(currentVirtualDir, arg)
                                    val offset = restartOffset
                                    restartOffset = 0L
                                    if (file == null || !file.exists() || !file.isFile) {
                                        send(550, "File not found.")
                                        emitLog(clientIp, "RETR", "Missing: $arg", 550)
                                        continue
                                    }
                                    send(150, "Opening data connection for ${file.name} (${file.length()} bytes).")
                                    val dataSock = openDataSocket()
                                    if (dataSock == null) {
                                        send(425, "Use PASV, EPSV, or PORT first.")
                                        continue
                                    }
                                    var sentBytes = 0L
                                    try {
                                        dataSock.use { ds ->
                                            val out = BufferedOutputStream(ds.getOutputStream(), BUFFER_SIZE)
                                            val buffer = ByteArray(BUFFER_SIZE)
                                            if (offset > 0L) {
                                                RandomAccessFile(file, "r").use { raf ->
                                                    raf.seek(offset.coerceAtMost(file.length()))
                                                    while (true) {
                                                        val read = raf.read(buffer)
                                                        if (read <= 0) break
                                                        out.write(buffer, 0, read)
                                                        sentBytes += read
                                                    }
                                                }
                                            } else {
                                                BufferedInputStream(FileInputStream(file), BUFFER_SIZE).use { input ->
                                                    while (true) {
                                                        val read = input.read(buffer)
                                                        if (read <= 0) break
                                                        out.write(buffer, 0, read)
                                                        sentBytes += read
                                                    }
                                                }
                                            }
                                            out.flush()
                                        }
                                        bytesDownloaded.addAndGet(sentBytes)
                                        filesTransferred.incrementAndGet()
                                        publishMetrics()
                                        send(226, "Transfer complete.")
                                        emitLog(clientIp, "RETR", "${file.name} (${formatBytes(sentBytes)})", 226)
                                    } catch (e: Exception) {
                                        send(426, "Transfer aborted: ${e.localizedMessage ?: "I/O error"}")
                                        emitLog(clientIp, "RETR", "Aborted: ${file.name}", 426)
                                    }
                                }
                                "STOR", "APPE" -> {
                                    val offset = restartOffset
                                    restartOffset = 0L
                                    if (prefs.ftpReadOnly) {
                                        send(550, "Permission denied (read-only mode).")
                                        emitLog(clientIp, cmd, "Blocked (read-only): $arg", 550)
                                        continue
                                    }
                                    val file = resolveSafeFile(currentVirtualDir, arg)
                                    if (file == null || file.isDirectory || file.parentFile?.exists() != true) {
                                        send(553, "Invalid file path.")
                                        continue
                                    }
                                    send(150, "Ready to receive ${file.name}.")
                                    val dataSock = openDataSocket()
                                    if (dataSock == null) {
                                        send(425, "Use PASV, EPSV, or PORT first.")
                                        continue
                                    }
                                    var receivedBytes = 0L
                                    try {
                                        dataSock.use { ds ->
                                            val input = BufferedInputStream(ds.getInputStream(), BUFFER_SIZE)
                                            val buffer = ByteArray(BUFFER_SIZE)
                                            if (cmd == "STOR" && offset > 0L) {
                                                RandomAccessFile(file, "rw").use { raf ->
                                                    raf.seek(offset)
                                                    while (true) {
                                                        val read = input.read(buffer)
                                                        if (read <= 0) break
                                                        raf.write(buffer, 0, read)
                                                        receivedBytes += read
                                                    }
                                                }
                                            } else {
                                                BufferedOutputStream(
                                                    FileOutputStream(file, cmd == "APPE"),
                                                    BUFFER_SIZE
                                                ).use { out ->
                                                    while (true) {
                                                        val read = input.read(buffer)
                                                        if (read <= 0) break
                                                        out.write(buffer, 0, read)
                                                        receivedBytes += read
                                                    }
                                                    out.flush()
                                                }
                                            }
                                        }
                                        bytesUploaded.addAndGet(receivedBytes)
                                        filesTransferred.incrementAndGet()
                                        publishMetrics()
                                        onFilesChanged()
                                        send(226, "Upload complete (${formatBytes(receivedBytes)}).")
                                        emitLog(clientIp, cmd, "${file.name} (${formatBytes(receivedBytes)})", 226)
                                    } catch (e: Exception) {
                                        send(426, "Upload aborted: ${e.localizedMessage ?: "I/O error"}")
                                        emitLog(clientIp, cmd, "Aborted: ${file.name}", 426)
                                    }
                                }
                                "MKD", "XMKD" -> {
                                    if (prefs.ftpReadOnly) {
                                        send(550, "Permission denied (read-only mode).")
                                        continue
                                    }
                                    val dir = resolveSafeFile(currentVirtualDir, arg)
                                    if (dir != null && !dir.exists() && dir.mkdirs()) {
                                        onFilesChanged()
                                        send(257, "\"${toVirtualPath(dir)}\" directory created.")
                                        emitLog(clientIp, "MKD", dir.name, 257)
                                    } else {
                                        send(550, "Could not create directory.")
                                    }
                                }
                                "RMD", "XRMD" -> {
                                    if (prefs.ftpReadOnly) {
                                        send(550, "Permission denied (read-only mode).")
                                        continue
                                    }
                                    val dir = resolveSafeFile(currentVirtualDir, arg)
                                    if (dir != null && dir != canonicalRoot && dir.isDirectory && dir.delete()) {
                                        onFilesChanged()
                                        send(250, "Directory deleted.")
                                        emitLog(clientIp, "RMD", dir.name, 250)
                                    } else {
                                        send(550, "Directory not empty or cannot be removed.")
                                    }
                                }
                                "DELE" -> {
                                    if (prefs.ftpReadOnly) {
                                        send(550, "Permission denied (read-only mode).")
                                        continue
                                    }
                                    val file = resolveSafeFile(currentVirtualDir, arg)
                                    if (file != null && file.isFile && file.delete()) {
                                        onFilesChanged()
                                        send(250, "File deleted.")
                                        emitLog(clientIp, "DELE", file.name, 250)
                                    } else {
                                        send(550, "Could not delete file.")
                                    }
                                }
                                "RNFR" -> {
                                    if (prefs.ftpReadOnly) {
                                        send(550, "Permission denied (read-only mode).")
                                        continue
                                    }
                                    val src = resolveSafeFile(currentVirtualDir, arg)
                                    if (src != null && src != canonicalRoot && src.exists()) {
                                        renameSource = src
                                        send(350, "Ready for RNTO.")
                                    } else {
                                        renameSource = null
                                        send(550, "Source not found.")
                                    }
                                }
                                "RNTO" -> {
                                    val src = renameSource
                                    renameSource = null
                                    if (prefs.ftpReadOnly || src == null) {
                                        send(503, "Use RNFR first.")
                                        continue
                                    }
                                    val dst = resolveSafeFile(currentVirtualDir, arg)
                                    if (dst != null && dst != canonicalRoot && src.renameTo(dst)) {
                                        onFilesChanged()
                                        send(250, "Renamed successfully.")
                                        emitLog(clientIp, "RNTO", "${src.name} -> ${dst.name}", 250)
                                    } else {
                                        send(550, "Rename failed.")
                                    }
                                }
                                "ABOR" -> {
                                    closePasv()
                                    activeDataTarget = null
                                    send(226, "Abort successful.")
                                }
                                else -> send(502, "Command $cmd not implemented.")
                            }
                        }
                    }
                }
            }
        } catch (e: Exception) {
            Log.d(TAG, "FTP session ended ($clientIp): ${e.message}")
        } finally {
            runCatching { pasvServer?.close() }
            activeClients.decrementAndGet()
            publishMetrics()
        }
    }

    /**
     * Resolves a client path relative to [currentVirtualDir] strictly inside [canonicalRoot].
     * Rejects null bytes and any traversal attempting to escape the FTP root directory.
     */
    private fun resolveSafeFile(currentVirtualDir: String, rawPath: String): File? {
        if (rawPath.contains('\u0000')) return null
        val cleaned = rawPath.replace('\\', '/').trim()
        val combined = when {
            cleaned.isEmpty() || cleaned == "." -> currentVirtualDir
            cleaned.startsWith("/") -> cleaned
            currentVirtualDir == "/" -> "/$cleaned"
            else -> "$currentVirtualDir/$cleaned"
        }
        val candidate = File(canonicalRoot, combined.removePrefix("/"))
        val resolved = runCatching { candidate.canonicalFile }.getOrNull() ?: return null
        val rootPath = canonicalRoot.path
        return if (resolved.path == rootPath || resolved.path.startsWith("$rootPath/")) {
            resolved
        } else {
            null
        }
    }

    private fun toVirtualPath(file: File): String {
        val rootPath = canonicalRoot.path
        val path = file.canonicalPath
        if (path == rootPath) return "/"
        return path.removePrefix(rootPath).ifBlank { "/" }
    }

    private fun parsePortCommand(arg: String): Pair<String, Int>? {
        val parts = arg.split(",").mapNotNull { it.trim().toIntOrNull() }
        if (parts.size != 6 || parts.any { it !in 0..255 }) return null
        val ip = "${parts[0]}.${parts[1]}.${parts[2]}.${parts[3]}"
        val port = parts[4] * 256 + parts[5]
        return if (port in 1..65535) ip to port else null
    }

    private fun formatUnixListLine(file: File, owner: String): String {
        val safeOwner = owner.filter { it.isLetterOrDigit() }.ifBlank { "venu" }
        val perms = if (file.isDirectory) "drwxr-xr-x" else "-rw-r--r--"
        val size = if (file.isDirectory) 4096L else file.length()
        val dateFmt = SimpleDateFormat("MMM dd HH:mm", Locale.US)
        val dateStr = dateFmt.format(Date(file.lastModified()))
        return String.format(Locale.US, "%s 1 %s %s %12d %s %s", perms, safeOwner, safeOwner, size, dateStr, file.name)
    }

    private fun formatMlsEntry(file: File, readOnly: Boolean): String {
        val type = if (file.isDirectory) "dir" else "file"
        val size = if (file.isDirectory) 0L else file.length()
        val mod = formatMdtm(file.lastModified())
        val perm = when {
            file.isDirectory && readOnly -> "el"
            file.isDirectory -> "cdeflmp"
            readOnly -> "r"
            else -> "adfrw"
        }
        return "type=$type;size=$size;modify=$mod;perm=$perm; ${file.name}"
    }

    private fun formatMdtm(millis: Long): String {
        val fmt = SimpleDateFormat("yyyyMMddHHmmss", Locale.US)
        fmt.timeZone = TimeZone.getTimeZone("UTC")
        return fmt.format(Date(millis))
    }

    private fun publishMetrics() {
        onMetricsChanged(
            FtpMetricsSnapshot(
                activeClients = activeClients.get().coerceAtLeast(0),
                bytesUploaded = bytesUploaded.get(),
                bytesDownloaded = bytesDownloaded.get(),
                filesTransferred = filesTransferred.get()
            )
        )
    }

    private fun emitLog(clientIp: String, command: String, detail: String, code: Int) {
        val time = SimpleDateFormat("HH:mm:ss", Locale.US).format(Date())
        onLog(
            FtpLogEntry(
                id = logId.getAndIncrement(),
                timestamp = time,
                clientIp = clientIp,
                command = command,
                detail = detail,
                replyCode = code
            )
        )
    }

    companion object {
        fun formatBytes(bytes: Long): String {
            if (bytes < 1024L) return "$bytes B"
            val kb = bytes / 1024.0
            if (kb < 1024.0) return String.format(Locale.US, "%.1f KB", kb)
            val mb = kb / 1024.0
            if (mb < 1024.0) return String.format(Locale.US, "%.2f MB", mb)
            return String.format(Locale.US, "%.2f GB", mb / 1024.0)
        }
    }
}
