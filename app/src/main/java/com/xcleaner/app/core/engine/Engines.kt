package com.xcleaner.app.core.engine

import com.xcleaner.app.core.model.ScanItem
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.util.UUID
import java.util.concurrent.TimeUnit

enum class ScanMode { ALL, TEMP, UNIMPORTANT, MEDIA, DOCUMENTS, INSTALLERS, LARGE, OLD, EMPTY, CHAT_APPS, RISKY }

class SystemCleanerEngine {
    private val categories = mapOf(
        "صور" to setOf("jpg","jpeg","png","gif","webp","bmp","heic","heif","tif","tiff","raw"),
        "فيديو" to setOf("mp4","mkv","mov","avi","webm","3gp","m4v","mpeg","mpg","ts"),
        "صوت وموسيقى" to setOf("mp3","m4a","aac","wav","flac","ogg","opus","wma","amr","mid","midi"),
        "مستندات" to setOf("pdf","doc","docx","xls","xlsx","ppt","pptx","txt","rtf","odt","csv"),
        "أرشيفات" to setOf("zip","rar","7z","tar","gz","bz2"),
        "تطبيقات" to setOf("apk","apks","xapk")
    )
    private val tempExtensions = setOf("tmp","temp","log","bak","part","partial","crdownload","cache","old")
    private val mediaExtensions = categories["صور"].orEmpty() + categories["فيديو"].orEmpty() + categories["صوت وموسيقى"].orEmpty()
    private val cacheFolderNames = setOf("cache", "caches", "temp", "tmp", "thumbnails", ".thumbnails", "logs")
    private val largeLimit = 100L * 1024L * 1024L

    suspend fun scan(root: File, olderThan: Long = 0L, mode: ScanMode = ScanMode.ALL): List<ScanItem> =
        withContext(Dispatchers.IO) {
            val results = mutableListOf<ScanItem>()
            val queue = ArrayDeque<Pair<File, Int>>()
            val cutoff = System.currentTimeMillis() - TimeUnit.DAYS.toMillis(180)
            val rootPath = runCatching { root.canonicalPath }.getOrDefault(root.absolutePath)
            queue.add(root to 0)

            while (queue.isNotEmpty() && results.size < 20000) {
                val (dir, depth) = queue.removeFirst()
                val children = try { dir.listFiles()?.toList().orEmpty() } catch (_: SecurityException) { emptyList() }
                for (file in children) {
                    if (file.isDirectory) {
                        if (depth < 14 && file.name !in setOf("data", "obb", ".GriffinTrash", "LOST.DIR")) {
                            queue.add(file to depth + 1)
                        }
                        continue
                    }
                    if (!file.isFile || !file.canRead()) continue
                    val ext = file.extension.lowercase()
                    val path = file.absolutePath.lowercase()
                    val cat = categories.entries.firstOrNull { ext in it.value }?.key
                    val isTempExtension = ext in tempExtensions && (olderThan == 0L || file.lastModified() < olderThan)
                    val inCacheFolder = file.parentFile?.name?.lowercase() in cacheFolderNames
                    val isUnimportant = isTempExtension || inCacheFolder
                    val isMedia = ext in mediaExtensions
                    val chat = (path.contains("/whatsapp/") || path.contains("/telegram/")) && isMedia
                    val doubleExtension = file.name.matches(
                        Regex("(?i).+\\.(jpg|jpeg|png|pdf|mp4|mp3)\\.(apk|dex|jar|sh|js|exe)")
                    )
                    val risky = doubleExtension ||
                        (ext in setOf("dex","jar","sh","so","js","apk","xapk") &&
                            (file.name.startsWith(".") || file.length() == 0L || file.name.contains("payload", true)))

                    val match = when (mode) {
                        ScanMode.ALL -> isUnimportant || cat != null
                        ScanMode.TEMP -> isTempExtension
                        ScanMode.UNIMPORTANT -> isUnimportant
                        ScanMode.MEDIA -> isMedia
                        ScanMode.DOCUMENTS -> ext in categories["مستندات"].orEmpty() || ext in categories["أرشيفات"].orEmpty()
                        ScanMode.INSTALLERS -> ext in categories["تطبيقات"].orEmpty()
                        ScanMode.LARGE -> file.length() >= largeLimit
                        ScanMode.OLD -> file.lastModified() in 1 until cutoff
                        ScanMode.EMPTY -> file.length() == 0L
                        ScanMode.CHAT_APPS -> chat
                        ScanMode.RISKY -> risky
                    }

                    if (match) {
                        val reason = when {
                            isTempExtension -> "مؤقت"
                            inCacheFolder -> "غير مهم محتمل"
                            mode == ScanMode.CHAT_APPS && path.contains("whatsapp") -> "وسائط واتساب"
                            mode == ScanMode.CHAT_APPS && path.contains("telegram") -> "وسائط تلجرام"
                            mode == ScanMode.RISKY -> "مؤشر خطورة - مراجعة يدوية"
                            mode == ScanMode.LARGE -> "ملفات كبيرة"
                            mode == ScanMode.OLD -> "ملفات قديمة"
                            mode == ScanMode.EMPTY -> "ملفات فارغة"
                            else -> cat ?: "ملف"
                        }
                        results.add(ScanItem(file, file.length(), reason))
                    }
                    if (results.size >= 20000) break
                }
            }
            results
        }

    fun trashRoot(root: File) = File(root, ".GriffinTrash").apply { mkdirs() }

    suspend fun moveToTrash(root: File, file: File) = withContext(Dispatchers.IO) {
        val safeRoot = runCatching { root.canonicalPath }.getOrDefault(root.absolutePath)
        val safeFile = runCatching { file.canonicalPath }.getOrDefault(file.absolutePath)
        if (!file.exists() || !file.isFile || !safeFile.startsWith(safeRoot + File.separator)) return@withContext false
        val trash = trashRoot(root)
        val id = UUID.randomUUID().toString()
        val destination = File(trash, id + "_" + file.name)
        val metadata = File(trash, id + ".path")
        try {
            metadata.writeText(file.absolutePath)
            if (file.renameTo(destination)) true else { metadata.delete(); false }
        } catch (_: Exception) {
            metadata.delete()
            false
        }
    }

    suspend fun listTrash(root: File) = withContext(Dispatchers.IO) {
        trashRoot(root).listFiles()?.filter { it.isFile && !it.extension.equals("path", true) }
            ?.sortedByDescending { it.lastModified() }.orEmpty()
    }

    suspend fun restoreFromTrash(root: File, trashed: File) = withContext(Dispatchers.IO) {
        val id = trashed.name.substringBefore("_")
        val metadata = File(trashRoot(root), id + ".path")
        if (!metadata.exists()) return@withContext false
        try {
            val original = File(metadata.readText())
            val safeRoot = runCatching { root.canonicalPath }.getOrDefault(root.absolutePath)
            val safeOriginal = runCatching { original.canonicalPath }.getOrDefault(original.absolutePath)
            if (!safeOriginal.startsWith(safeRoot + File.separator)) return@withContext false
            original.parentFile?.mkdirs()
            val target = if (original.exists()) File(original.parentFile, "restored_" + original.name) else original
            val restored = trashed.renameTo(target)
            if (restored) metadata.delete()
            restored
        } catch (_: Exception) { false }
    }

    suspend fun deletePermanently(file: File) = withContext(Dispatchers.IO) {
        try {
            val id = file.name.substringBefore("_")
            val deleted = file.delete()
            if (deleted) File(file.parentFile, id + ".path").delete()
            deleted
        } catch (_: Exception) { false }
    }
}
