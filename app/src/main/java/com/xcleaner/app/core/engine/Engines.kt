package com.xcleaner.app.core.engine

import com.xcleaner.app.core.model.ScanItem
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.util.UUID
import java.util.concurrent.TimeUnit

enum class ScanMode { ALL, TEMP, MEDIA, DOCUMENTS, INSTALLERS, LARGE, OLD, EMPTY }

class SystemCleanerEngine {
    private val categories = mapOf(
        "صور" to setOf("jpg","jpeg","png","gif","webp","bmp","heic","heif","tif","tiff","raw"),
        "فيديو" to setOf("mp4","mkv","mov","avi","webm","3gp","m4v","mpeg","mpg","ts"),
        "صوت وموسيقى" to setOf("mp3","m4a","aac","wav","flac","ogg","opus","wma","amr","mid","midi"),
        "مستندات" to setOf("pdf","doc","docx","xls","xlsx","ppt","pptx","txt","rtf","odt","csv"),
        "أرشيفات" to setOf("zip","rar","7z","tar","gz","bz2"),
        "تطبيقات" to setOf("apk","apks","xapk")
    )
    private val temp = setOf("tmp","temp","log","bak","part","partial","crdownload")
    private val mediaExtensions = categories["صور"].orEmpty() + categories["فيديو"].orEmpty() + categories["صوت وموسيقى"].orEmpty()
    private val largeLimit = 100L * 1024L * 1024L
    private val oldLimit = TimeUnit.DAYS.toMillis(180)

    suspend fun scan(root: File, olderThan: Long = 0L, mode: ScanMode = ScanMode.ALL): List<ScanItem> = withContext(Dispatchers.IO) {
        val excluded = setOf("Android", ".GriffinTrash", "LOST.DIR")
        val results = mutableListOf<ScanItem>()
        val queue = ArrayDeque<Pair<File, Int>>()
        val cutoff = if (olderThan > 0L) olderThan else System.currentTimeMillis() - oldLimit
        queue.add(root to 0)
        while (queue.isNotEmpty() && results.size < 20000) {
            val (dir, depth) = queue.removeFirst()
            val children = try { dir.listFiles()?.toList().orEmpty() } catch (_: SecurityException) { emptyList() }
            for (file in children) {
                if (file.name.startsWith(".") && file.isDirectory) continue
                if (file.isDirectory) {
                    if (depth < 12 && file.name !in excluded) queue.add(file to depth + 1)
                    continue
                }
                if (!file.isFile || !file.canRead()) continue
                val ext = file.extension.lowercase()
                val category = categories.entries.firstOrNull { ext in it.value }?.key
                val isTemp = ext in temp && (olderThan == 0L || file.lastModified() < olderThan)
                val isMedia = ext in mediaExtensions
                val isDocument = ext in categories["مستندات"].orEmpty() || ext in categories["أرشيفات"].orEmpty()
                val isInstaller = ext in categories["تطبيقات"].orEmpty()
                val isLarge = file.length() >= largeLimit
                val isOld = file.lastModified() in 1 until cutoff
                val isEmpty = file.length() == 0L
                val matches = when (mode) {
                    ScanMode.ALL -> isTemp || category != null
                    ScanMode.TEMP -> isTemp
                    ScanMode.MEDIA -> isMedia
                    ScanMode.DOCUMENTS -> isDocument
                    ScanMode.INSTALLERS -> isInstaller
                    ScanMode.LARGE -> isLarge
                    ScanMode.OLD -> isOld
                    ScanMode.EMPTY -> isEmpty
                }
                if (matches) {
                    val reason = when (mode) {
                        ScanMode.TEMP -> "مؤقت"
                        ScanMode.MEDIA -> category ?: "وسائط"
                        ScanMode.DOCUMENTS -> category ?: "مستندات"
                        ScanMode.INSTALLERS -> "تطبيقات"
                        ScanMode.LARGE -> "ملفات كبيرة"
                        ScanMode.OLD -> "ملفات قديمة"
                        ScanMode.EMPTY -> "ملفات فارغة"
                        ScanMode.ALL -> if (isTemp) "مؤقت" else category ?: "ملف"
                    }
                    results.add(ScanItem(file, file.length(), reason))
                }
                if (results.size >= 20000) break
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
            if (file.renameTo(destination)) true else { metadata.delete(); false }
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
