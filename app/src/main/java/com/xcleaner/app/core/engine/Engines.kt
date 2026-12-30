package com.xcleaner.app.core.engine

import android.content.Context
import com.xcleaner.app.core.model.ScanItem
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.util.UUID

class SystemCleanerEngine(private val context: Context? = null) {
    private val categories = mapOf(
        "صور" to setOf("jpg","jpeg","png","gif","webp","bmp","heic","heif","tif","tiff","raw"),
        "فيديو" to setOf("mp4","mkv","mov","avi","webm","3gp","m4v","mpeg","mpg","ts"),
        "صوت وموسيقى" to setOf("mp3","m4a","aac","wav","flac","ogg","opus","wma","amr","mid","midi"),
        "مستندات" to setOf("pdf","doc","docx","xls","xlsx","ppt","pptx","txt","rtf","odt","csv"),
        "أرشيفات" to setOf("zip","rar","7z","tar","gz","bz2"),
        "تطبيقات" to setOf("apk","apks","xapk")
    )
    private val temp = setOf("tmp","temp","log","bak","part","partial","crdownload")

    suspend fun scan(root: File, olderThan: Long = 0L): List<ScanItem> = withContext(Dispatchers.IO) {
        val excluded = setOf("Android", ".GriffinTrash", "LOST.DIR")
        val results = mutableListOf<ScanItem>()
        val queue = ArrayDeque<Pair<File, Int>>()
        queue.add(root to 0)
        while (queue.isNotEmpty() && results.size < 20000) {
            val (dir, depth) = queue.removeFirst()
            val children = try { dir.listFiles()?.toList().orEmpty() } catch (_: SecurityException) { emptyList() }
            for (file in children) {
                if (file.name.startsWith(".") && file.isDirectory) continue
                if (file.isDirectory) {
                    if (depth < 12 && file.name !in excluded) queue.add(file to depth + 1)
                } else if (file.isFile && file.canRead()) {
                    val ext = file.extension.lowercase()
                    val category = categories.entries.firstOrNull { ext in it.value }?.key
                    val reason = when {
                        ext in temp && (olderThan == 0L || file.lastModified() < olderThan) -> "مؤقت"
                        category != null -> category
                        else -> null
                    }
                    if (reason != null) results.add(ScanItem(file, file.length(), reason))
                    if (results.size >= 20000) break
                }
            }
        }
        results
    }

    fun trashRoot(root: File): File = File(root, ".GriffinTrash").apply { mkdirs() }

    suspend fun moveToTrash(root: File, file: File): Boolean = withContext(Dispatchers.IO) {
        if (!file.exists() || !file.isFile || !file.absolutePath.startsWith(root.canonicalPath + File.separator)) return@withContext false
        val trash = trashRoot(root)
        val id = UUID.randomUUID().toString()
        val destination = File(trash, id + "_" + file.name)
        val metadata = File(trash, id + ".path")
        try {
            metadata.writeText(file.absolutePath)
            if (file.renameTo(destination)) true else {
                metadata.delete()
                false
            }
        } catch (_: Exception) { metadata.delete(); false }
    }

    suspend fun listTrash(root: File): List<File> = withContext(Dispatchers.IO) {
        trashRoot(root).listFiles()?.filter { it.isFile && !it.extension.equals("path", true) }?.sortedByDescending { it.lastModified() }.orEmpty()
    }

    suspend fun restoreFromTrash(root: File, trashed: File): Boolean = withContext(Dispatchers.IO) {
        val id = trashed.name.substringBefore("_")
        val meta = File(trashRoot(root), "$id.path")
        if (!meta.exists()) return@withContext false
        try {
            val original = File(meta.readText())
            if (!original.absolutePath.startsWith(root.canonicalPath + File.separator)) return@withContext false
            original.parentFile?.mkdirs()
            val restored = if (original.exists()) File(original.parentFile, "restored_${original.name}") else original
            val ok = trashed.renameTo(restored)
            if (ok) meta.delete()
            ok
        } catch (_: Exception) { false }
    }

    suspend fun deletePermanently(file: File): Boolean = withContext(Dispatchers.IO) {
        try {
            val id = file.name.substringBefore("_")
            val ok = file.delete()
            if (ok) File(file.parentFile, "$id.path").delete()
            ok
        } catch (_: Exception) { false }
    }
}
