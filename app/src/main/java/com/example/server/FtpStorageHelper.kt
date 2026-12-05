package com.example.server

import android.content.Context
import android.net.Uri
import android.provider.OpenableColumns
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.BufferedInputStream
import java.io.BufferedOutputStream
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

data class LocalFtpFileItem(
    val name: String,
    val relativePath: String,
    val absolutePath: String,
    val isDirectory: Boolean,
    val sizeBytes: Long,
    val lastModifiedLabel: String,
    val childCount: Int = 0
)

/**
 * Zero-permission file helper scoped strictly inside the app's dedicated FTP shared directory.
 */
object FtpStorageHelper {

    fun getRootDir(context: Context): File {
        val base = context.getExternalFilesDir("VenuFTP") ?: File(context.filesDir, "VenuFTP")
        if (!base.exists()) base.mkdirs()
        return base
    }

    fun resolveInsideRoot(root: File, relativePath: String): File? {
        val canonicalRoot = root.canonicalFile
        val cleaned = relativePath.replace('\\', '/').trim().removePrefix("/")
        val target = if (cleaned.isEmpty()) canonicalRoot else File(canonicalRoot, cleaned)
        val resolved = runCatching { target.canonicalFile }.getOrNull() ?: return null
        return if (resolved.path == canonicalRoot.path || resolved.path.startsWith("${canonicalRoot.path}/")) {
            resolved
        } else {
            null
        }
    }

    fun sanitizeName(raw: String): String =
        raw.trim()
            .replace('/', '_')
            .replace('\\', '_')
            .replace('\u0000', '_')
            .take(120)

    suspend fun listDirectory(root: File, relativeDir: String): List<LocalFtpFileItem> = withContext(Dispatchers.IO) {
        val dir = resolveInsideRoot(root, relativeDir) ?: return@withContext emptyList()
        if (!dir.exists() || !dir.isDirectory) return@withContext emptyList()
        val canonicalRoot = root.canonicalFile
        val fmt = SimpleDateFormat("MMM dd, HH:mm", Locale.US)
        dir.listFiles()
            ?.sortedWith(compareByDescending<File> { it.isDirectory }.thenBy { it.name.lowercase(Locale.US) })
            ?.map { file ->
                val rel = file.canonicalPath.removePrefix(canonicalRoot.path).ifBlank { "/" }
                LocalFtpFileItem(
                    name = file.name,
                    relativePath = rel,
                    absolutePath = file.canonicalPath,
                    isDirectory = file.isDirectory,
                    sizeBytes = if (file.isDirectory) 0L else file.length(),
                    lastModifiedLabel = fmt.format(Date(file.lastModified())),
                    childCount = if (file.isDirectory) file.list()?.size ?: 0 else 0
                )
            }
            .orEmpty()
    }

    suspend fun countAllFiles(root: File): Pair<Int, Long> = withContext(Dispatchers.IO) {
        if (!root.exists()) return@withContext 0 to 0L
        var count = 0
        var totalBytes = 0L
        root.walkTopDown().forEach { f ->
            if (f.isFile) {
                count++
                totalBytes += f.length()
            }
        }
        count to totalBytes
    }

    suspend fun createFolder(root: File, relativeDir: String, folderName: String): Result<String> =
        withContext(Dispatchers.IO) {
            val safe = sanitizeName(folderName)
            if (safe.isBlank() || safe == "." || safe == "..") {
                return@withContext Result.failure(IllegalArgumentException("Enter a valid folder name."))
            }
            val parent = resolveInsideRoot(root, relativeDir)
                ?: return@withContext Result.failure(SecurityException("Invalid path."))
            val target = resolveInsideRoot(root, "${parent.canonicalPath.removePrefix(root.canonicalPath)}/$safe")
                ?: return@withContext Result.failure(SecurityException("Invalid folder path."))
            if (target.exists()) {
                return@withContext Result.failure(IllegalStateException("Folder '$safe' already exists."))
            }
            if (target.mkdirs()) Result.success(safe)
            else Result.failure(IllegalStateException("Could not create folder '$safe'."))
        }

    suspend fun createTextFile(root: File, relativeDir: String, fileName: String, content: String): Result<String> =
        withContext(Dispatchers.IO) {
            val rawSafe = sanitizeName(fileName)
            if (rawSafe.isBlank() || rawSafe == "." || rawSafe == "..") {
                return@withContext Result.failure(IllegalArgumentException("Enter a valid file name."))
            }
            val safe = if ('.' in rawSafe) rawSafe else "$rawSafe.txt"
            val parent = resolveInsideRoot(root, relativeDir)
                ?: return@withContext Result.failure(SecurityException("Invalid path."))
            val target = File(parent, safe)
            if (resolveInsideRoot(root, target.path.removePrefix(root.canonicalPath)) == null) {
                return@withContext Result.failure(SecurityException("Invalid file path."))
            }
            runCatching {
                target.writeText(content)
                safe
            }
        }

    suspend fun importUris(
        context: Context,
        root: File,
        relativeDir: String,
        uris: List<Uri>
    ): Pair<Int, Long> = withContext(Dispatchers.IO) {
        val parent = resolveInsideRoot(root, relativeDir) ?: return@withContext 0 to 0L
        var imported = 0
        var totalBytes = 0L
        for (uri in uris) {
            runCatching {
                val displayName = queryDisplayName(context, uri)
                    ?: "import_${System.currentTimeMillis()}"
                val safeName = uniqueFileName(parent, sanitizeName(displayName))
                val dest = File(parent, safeName)
                context.contentResolver.openInputStream(uri)?.use { input ->
                    BufferedOutputStream(FileOutputStream(dest), 32 * 1024).use { output ->
                        val buf = ByteArray(32 * 1024)
                        while (true) {
                            val r = input.read(buf)
                            if (r <= 0) break
                            output.write(buf, 0, r)
                            totalBytes += r
                        }
                        output.flush()
                    }
                }
                imported++
            }
        }
        imported to totalBytes
    }

    suspend fun exportToUri(context: Context, root: File, relativePath: String, targetUri: Uri): Result<Long> =
        withContext(Dispatchers.IO) {
            val file = resolveInsideRoot(root, relativePath)
                ?: return@withContext Result.failure(SecurityException("Invalid file path."))
            if (!file.exists() || !file.isFile) {
                return@withContext Result.failure(IllegalStateException("File not found."))
            }
            runCatching {
                var written = 0L
                context.contentResolver.openOutputStream(targetUri)?.use { output ->
                    BufferedInputStream(FileInputStream(file), 32 * 1024).use { input ->
                        val buf = ByteArray(32 * 1024)
                        while (true) {
                            val r = input.read(buf)
                            if (r <= 0) break
                            output.write(buf, 0, r)
                            written += r
                        }
                        output.flush()
                    }
                } ?: error("Could not open destination stream.")
                written
            }
        }

    suspend fun renameItem(root: File, relativePath: String, newName: String): Result<String> =
        withContext(Dispatchers.IO) {
            val safe = sanitizeName(newName)
            if (safe.isBlank() || safe == "." || safe == "..") {
                return@withContext Result.failure(IllegalArgumentException("Enter a valid name."))
            }
            val src = resolveInsideRoot(root, relativePath)
                ?: return@withContext Result.failure(SecurityException("Invalid path."))
            if (src == root.canonicalFile || !src.exists()) {
                return@withContext Result.failure(IllegalStateException("Item not found."))
            }
            val dst = File(src.parentFile, safe)
            if (dst.exists()) {
                return@withContext Result.failure(IllegalStateException("'$safe' already exists."))
            }
            if (src.renameTo(dst)) Result.success(safe)
            else Result.failure(IllegalStateException("Rename failed."))
        }

    suspend fun deleteItem(root: File, relativePath: String): Boolean = withContext(Dispatchers.IO) {
        val target = resolveInsideRoot(root, relativePath) ?: return@withContext false
        if (target == root.canonicalFile || !target.exists()) return@withContext false
        if (target.isDirectory) target.deleteRecursively() else target.delete()
    }

    private fun queryDisplayName(context: Context, uri: Uri): String? {
        return runCatching {
            context.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { cursor ->
                if (cursor.moveToFirst()) {
                    val idx = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                    if (idx >= 0) cursor.getString(idx) else null
                } else null
            }
        }.getOrNull()
    }

    private fun uniqueFileName(parent: File, baseName: String): String {
        if (!File(parent, baseName).exists()) return baseName
        val dot = baseName.lastIndexOf('.')
        val stem = if (dot > 0) baseName.substring(0, dot) else baseName
        val ext = if (dot > 0) baseName.substring(dot) else ""
        var counter = 1
        while (File(parent, "${stem}_$counter$ext").exists()) {
            counter++
        }
        return "${stem}_$counter$ext"
    }
}
