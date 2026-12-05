package com.example.server

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.BufferedInputStream
import java.io.BufferedOutputStream
import java.io.BufferedReader
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.io.InputStreamReader
import java.io.OutputStreamWriter
import java.io.PrintWriter
import java.net.InetSocketAddress
import java.net.Socket
import java.nio.charset.StandardCharsets

data class RemoteFtpEntry(
    val name: String,
    val isDirectory: Boolean,
    val sizeBytes: Long,
    val rawLine: String
)

data class FtpClientResult<T>(
    val success: Boolean,
    val message: String,
    val data: T? = null
)

/**
 * Lightweight passive-mode FTP client for transferring files with remote LAN FTP servers.
 */
object SimpleFtpClient {

    private val PASV_REGEX = Regex("\\((\\d+),(\\d+),(\\d+),(\\d+),(\\d+),(\\d+)\\)")

    suspend fun listDirectory(
        host: String,
        port: Int,
        username: String,
        password: String,
        remotePath: String = "/"
    ): FtpClientResult<List<RemoteFtpEntry>> = withContext(Dispatchers.IO) {
        withSession(host, port, username, password) { session ->
            if (remotePath.isNotBlank() && remotePath != "/") {
                val (cwdCode, cwdMsg) = session.command("CWD $remotePath")
                if (cwdCode !in 200..299) {
                    return@withSession FtpClientResult(false, "CWD failed: $cwdMsg")
                }
            }
            val dataAddr = session.enterPassive()
                ?: return@withSession FtpClientResult(false, "Server refused PASV mode.")
            val entries = mutableListOf<RemoteFtpEntry>()
            Socket().use { dataSock ->
                dataSock.connect(dataAddr, 10_000)
                dataSock.soTimeout = 15_000
                val (listCode, listMsg) = session.command("LIST")
                if (listCode !in 100..199) {
                    return@withSession FtpClientResult(false, "LIST failed: $listMsg")
                }
                val reader = BufferedReader(InputStreamReader(dataSock.getInputStream(), StandardCharsets.UTF_8))
                while (true) {
                    val line = reader.readLine() ?: break
                    if (line.isBlank()) continue
                    entries.add(parseUnixLine(line))
                }
            }
            session.readReply() // 226 Transfer complete
            val sorted = entries.sortedWith(
                compareByDescending<RemoteFtpEntry> { it.isDirectory }.thenBy { it.name.lowercase() }
            )
            FtpClientResult(true, "Listed ${sorted.size} item(s) in $remotePath", sorted)
        }
    }

    suspend fun downloadFile(
        host: String,
        port: Int,
        username: String,
        password: String,
        remoteFilePath: String,
        destinationFile: File
    ): FtpClientResult<Long> = withContext(Dispatchers.IO) {
        withSession(host, port, username, password) { session ->
            session.command("TYPE I")
            val dataAddr = session.enterPassive()
                ?: return@withSession FtpClientResult(false, "Server refused PASV mode.")
            var total = 0L
            Socket().use { dataSock ->
                dataSock.connect(dataAddr, 10_000)
                dataSock.soTimeout = 30_000
                val (code, msg) = session.command("RETR $remoteFilePath")
                if (code !in 100..199) {
                    return@withSession FtpClientResult(false, "Download rejected: $msg")
                }
                BufferedInputStream(dataSock.getInputStream(), 32 * 1024).use { input ->
                    BufferedOutputStream(FileOutputStream(destinationFile), 32 * 1024).use { output ->
                        val buf = ByteArray(32 * 1024)
                        while (true) {
                            val r = input.read(buf)
                            if (r <= 0) break
                            output.write(buf, 0, r)
                            total += r
                        }
                        output.flush()
                    }
                }
            }
            val (doneCode, doneMsg) = session.readReply()
            if (doneCode in 200..299) {
                FtpClientResult(true, "Downloaded ${destinationFile.name} (${LocalFtpServer.formatBytes(total)})", total)
            } else {
                FtpClientResult(false, "Transfer ended with: $doneMsg", total)
            }
        }
    }

    suspend fun uploadFile(
        host: String,
        port: Int,
        username: String,
        password: String,
        remoteDir: String,
        localFile: File
    ): FtpClientResult<Long> = withContext(Dispatchers.IO) {
        if (!localFile.exists() || !localFile.isFile) {
            return@withContext FtpClientResult(false, "Local file not found.")
        }
        withSession(host, port, username, password) { session ->
            session.command("TYPE I")
            if (remoteDir.isNotBlank() && remoteDir != "/") {
                val (cwdCode, cwdMsg) = session.command("CWD $remoteDir")
                if (cwdCode !in 200..299) {
                    return@withSession FtpClientResult(false, "Remote folder error: $cwdMsg")
                }
            }
            val dataAddr = session.enterPassive()
                ?: return@withSession FtpClientResult(false, "Server refused PASV mode.")
            var total = 0L
            Socket().use { dataSock ->
                dataSock.connect(dataAddr, 10_000)
                dataSock.soTimeout = 30_000
                val (code, msg) = session.command("STOR ${localFile.name}")
                if (code !in 100..199) {
                    return@withSession FtpClientResult(false, "Upload rejected: $msg")
                }
                BufferedInputStream(FileInputStream(localFile), 32 * 1024).use { input ->
                    BufferedOutputStream(dataSock.getOutputStream(), 32 * 1024).use { output ->
                        val buf = ByteArray(32 * 1024)
                        while (true) {
                            val r = input.read(buf)
                            if (r <= 0) break
                            output.write(buf, 0, r)
                            total += r
                        }
                        output.flush()
                    }
                }
            }
            val (doneCode, doneMsg) = session.readReply()
            if (doneCode in 200..299) {
                FtpClientResult(true, "Uploaded ${localFile.name} (${LocalFtpServer.formatBytes(total)})", total)
            } else {
                FtpClientResult(false, "Upload ended with: $doneMsg", total)
            }
        }
    }

    private fun <T> withSession(
        rawHost: String,
        port: Int,
        username: String,
        password: String,
        block: (FtpControlSession) -> FtpClientResult<T>
    ): FtpClientResult<T> {
        val host = rawHost.trim().removePrefix("ftp://").substringBefore('/').substringBefore(':')
        if (host.isBlank() || port !in 1..65535) {
            return FtpClientResult(false, "Enter a valid FTP host and port (1–65535).")
        }
        return try {
            Socket().use { sock ->
                sock.connect(InetSocketAddress(host, port), 8_000)
                sock.soTimeout = 15_000
                val session = FtpControlSession(sock, host)
                val (greetCode, greetMsg) = session.readReply()
                if (greetCode !in 200..299) {
                    return FtpClientResult(false, "Unexpected greeting: $greetMsg")
                }
                val user = username.trim().ifBlank { "anonymous" }
                val (userCode, userMsg) = session.command("USER $user")
                if (userCode == 331) {
                    val (passCode, passMsg) = session.command("PASS $password")
                    if (passCode !in 200..299) {
                        return FtpClientResult(false, "Login failed: $passMsg")
                    }
                } else if (userCode !in 200..299) {
                    return FtpClientResult(false, "USER failed: $userMsg")
                }
                val result = block(session)
                runCatching { session.command("QUIT") }
                result
            }
        } catch (e: Exception) {
            FtpClientResult(false, "FTP error: ${e.localizedMessage ?: e.javaClass.simpleName}")
        }
    }

    private class FtpControlSession(socket: Socket, private val fallbackHost: String) {
        private val reader = BufferedReader(InputStreamReader(socket.getInputStream(), StandardCharsets.UTF_8))
        private val writer = PrintWriter(OutputStreamWriter(socket.getOutputStream(), StandardCharsets.UTF_8), true)

        fun command(cmd: String): Pair<Int, String> {
            writer.print("$cmd\r\n")
            writer.flush()
            return readReply()
        }

        fun readReply(): Pair<Int, String> {
            val first = reader.readLine() ?: return 0 to "Connection closed"
            val code = first.take(3).toIntOrNull() ?: 0
            if (first.length >= 4 && first[3] == '-') {
                val endPrefix = "$code "
                var last = first
                while (true) {
                    val line = reader.readLine() ?: break
                    last = line
                    if (line.startsWith(endPrefix)) break
                }
                return code to last
            }
            return code to first
        }

        fun enterPassive(): InetSocketAddress? {
            val (code, msg) = command("PASV")
            if (code != 227) return null
            val match = PASV_REGEX.find(msg) ?: return null
            val nums = match.groupValues.drop(1).mapNotNull { it.toIntOrNull() }
            if (nums.size != 6) return null
            val ip = "${nums[0]}.${nums[1]}.${nums[2]}.${nums[3]}"
            val targetHost = if (ip == "0.0.0.0") fallbackHost else ip
            val port = nums[4] * 256 + nums[5]
            return InetSocketAddress(targetHost, port)
        }
    }

    private fun parseUnixLine(line: String): RemoteFtpEntry {
        val isDir = line.startsWith("d") || line.contains("<DIR>", ignoreCase = true)
        val tokens = line.trim().split(Regex("\\s+"), limit = 9)
        if (tokens.size >= 9) {
            val size = tokens[4].toLongOrNull() ?: 0L
            return RemoteFtpEntry(
                name = tokens[8],
                isDirectory = isDir,
                sizeBytes = size,
                rawLine = line
            )
        }
        return RemoteFtpEntry(
            name = line.substringAfterLast(' ').ifBlank { line },
            isDirectory = isDir,
            sizeBytes = 0L,
            rawLine = line
        )
    }
}
