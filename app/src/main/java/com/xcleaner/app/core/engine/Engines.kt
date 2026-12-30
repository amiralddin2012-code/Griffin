package com.xcleaner.app.core.engine
import com.xcleaner.app.core.model.ScanItem
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.security.MessageDigest

class CorpseFinderEngine {
    private val pkg = Regex("^[a-z][a-z0-9_]*(\\.[a-zA-Z0-9_]+){2,}$")
    suspend fun scan(roots: List<File>, installed: Set<String>) = withContext(Dispatchers.IO) {
        roots.flatMap { it.listFiles()?.toList().orEmpty() }
            .filter { it.isDirectory && pkg.matches(it.name) && it.name !in installed }
            .map { d -> ScanItem(d, d.walkTopDown().filter { it.isFile }.sumOf { it.length() }, "orphan", d.name) }
    }
}
class SystemCleanerEngine {
    private val temp = setOf("tmp", "log", "bak", "old")
    suspend fun scan(dir: File, olderThan: Long) = withContext(Dispatchers.IO) {
        dir.walkTopDown().filter { it.isFile }.filter {
            it.extension.lowercase() in temp || (it.name.startsWith("Screenshot", true) && it.lastModified() < olderThan)
        }.map { ScanItem(it, it.length(), "rule") }.toList()
    }
}
class DeduplicatorEngine {
    suspend fun findDuplicates(files: List<File>) = withContext(Dispatchers.IO) {
        files.filter { it.isFile }.groupBy { it.length() }.values.filter { it.size > 1 }.flatten()
            .groupBy { sha256(it) }.filterValues { it.size > 1 }
    }
    private fun sha256(file: File): String {
        val d = MessageDigest.getInstance("SHA-256")
        file.inputStream().use { s ->
            val b = ByteArray(8192)
            while (true) { val n = s.read(b); if (n <= 0) break; d.update(b, 0, n) }
        }
        return d.digest().joinToString("") { "%02x".format(it) }
    }
}
