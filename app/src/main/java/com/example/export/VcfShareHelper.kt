package com.example.export

import android.content.ClipData
import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.core.content.FileProvider
import java.io.File
import java.io.FileOutputStream

data class PreparedShareFile(
    val file: File,
    val contentUri: Uri,
    val writeResult: VcfWriteResult.Success
)

/**
 * Safely writes a combined VCF file to app-private cache/exports/ using an atomic temp rename
 * and shares it through FileProvider with temporary read-only URI permission.
 */
object VcfShareHelper {

    const val EXPORT_DIR_NAME = "exports"
    const val VCF_MIME_TYPE = "text/x-vcard"

    fun prepareShareFile(
        context: Context,
        plan: VcfExportPlan,
        fileName: String = VcfExporter.buildDefaultFileName(),
        isCancelled: () -> Boolean = { false }
    ): Result<PreparedShareFile> {
        val safeName = fileName.replace(Regex("[^A-Za-z0-9._-]"), "_")
        val exportDir = File(context.cacheDir, EXPORT_DIR_NAME)
        if (!exportDir.exists() && !exportDir.mkdirs()) {
            return Result.failure(IllegalStateException("Could not create private export directory."))
        }

        val tempFile = File(exportDir, "$safeName.tmp")
        val targetFile = File(exportDir, safeName)

        val result = FileOutputStream(tempFile).use { stream ->
            VcfExporter.writeVcfToStream(
                plan = plan,
                outputStream = stream,
                fileName = safeName,
                isCancelled = isCancelled
            )
        }

        return when (result) {
            is VcfWriteResult.Success -> {
                if (targetFile.exists()) targetFile.delete()
                if (!tempFile.renameTo(targetFile)) {
                    tempFile.copyTo(targetFile, overwrite = true)
                    tempFile.delete()
                }
                val uri = FileProvider.getUriForFile(
                    context,
                    "${context.packageName}.fileprovider",
                    targetFile
                )
                Result.success(
                    PreparedShareFile(
                        file = targetFile,
                        contentUri = uri,
                        writeResult = result
                    )
                )
            }

            is VcfWriteResult.Failure -> {
                if (tempFile.exists()) tempFile.delete()
                Result.failure(IllegalStateException(result.message))
            }
        }
    }

    fun buildShareIntent(context: Context, contentUri: Uri, fileName: String): Intent {
        val sendIntent = Intent(Intent.ACTION_SEND).apply {
            type = VCF_MIME_TYPE
            putExtra(Intent.EXTRA_STREAM, contentUri)
            putExtra(Intent.EXTRA_SUBJECT, fileName)
            clipData = ClipData.newUri(context.contentResolver, fileName, contentUri)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        return Intent.createChooser(sendIntent, "Share VCF Contacts").apply {
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
    }

    fun launchShareChooser(context: Context, contentUri: Uri, fileName: String): Boolean {
        val chooser = buildShareIntent(context, contentUri, fileName).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        return runCatching {
            context.startActivity(chooser)
            true
        }.getOrDefault(false)
    }

    data class GeneratedExportFile(
        val fileName: String,
        val sizeBytes: Long,
        val lastModifiedMillis: Long
    )

    /**
     * Lists user-generated temporary VCF export files stored inside app-private cache/exports/
     * without exposing unrestricted filesystem paths.
     */
    fun listGeneratedExportFiles(context: Context): List<GeneratedExportFile> {
        val exportDir = File(context.cacheDir, EXPORT_DIR_NAME)
        if (!exportDir.exists() || !exportDir.isDirectory) return emptyList()
        return exportDir.listFiles()
            ?.filter { it.isFile && !it.name.endsWith(".tmp") }
            ?.sortedByDescending { it.lastModified() }
            ?.map { file ->
                GeneratedExportFile(
                    fileName = file.name,
                    sizeBytes = file.length(),
                    lastModifiedMillis = file.lastModified()
                )
            }
            ?: emptyList()
    }

    /**
     * Deletes a single generated export file strictly confined inside cache/exports/.
     * Rejects path traversal attempts (e.g., "../databases/...").
     */
    fun deleteGeneratedExportFile(context: Context, fileName: String): Boolean {
        if (fileName.isBlank() || fileName.contains('/') || fileName.contains('\\') || fileName.contains("..")) {
            return false
        }
        val exportDir = File(context.cacheDir, EXPORT_DIR_NAME)
        if (!exportDir.exists()) return false
        return runCatching {
            val baseCanonical = exportDir.canonicalPath + File.separator
            val candidate = File(exportDir, fileName)
            val candidateCanonical = candidate.canonicalPath
            if (!candidateCanonical.startsWith(baseCanonical)) {
                return false
            }
            candidate.exists() && candidate.isFile && candidate.delete()
        }.getOrDefault(false)
    }

    /**
     * Deletes all generated temporary VCF export files inside cache/exports/.
     */
    fun deleteAllGeneratedExportFiles(context: Context): Int {
        val exportDir = File(context.cacheDir, EXPORT_DIR_NAME)
        if (!exportDir.exists() || !exportDir.isDirectory) return 0
        val baseCanonical = runCatching { exportDir.canonicalPath + File.separator }.getOrNull() ?: return 0
        var deleted = 0
        exportDir.listFiles()?.forEach { file ->
            val insideDir = runCatching { file.canonicalPath.startsWith(baseCanonical) }.getOrDefault(false)
            if (insideDir && file.isFile && file.delete()) {
                deleted++
            }
        }
        return deleted
    }
}
