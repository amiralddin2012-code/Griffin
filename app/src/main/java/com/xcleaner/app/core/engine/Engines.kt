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
    private val safeTemporaryExtensions = setOf("tmp", "temp", "log", "bak", "part", "partial", "crdownload")

    suspend fun scan(dir: File, olderThan: Long) = withContext(Dispatchers.IO) {
        val excluded = setOf("Android", "DCIM", "Pictures", "Movies", "Music")
        val results = mutableListOf<ScanItem>()
        val queue = ArrayDeque<Pair<File, Int>>()
        queue.add(dir to 0)
        while (queue.isNotEmpty() && results.size < 5000) {
            val (current, depth) = queue.removeFirst()
            val children = try { current.listFiles()?.toList().orEmpty() } catch (_: SecurityException) { emptyList() }
            for (child in children) {
                if (child.isDirectory) {
                    if (depth < 5 && child.name !in excluded && child.name != "Android") queue.add(child to depth + 1)
                } else if (child.isFile && child.lastModified() < olderThan &&
                    child.extension.lowercase() in safeTemporaryExtensions) {
                    results.add(ScanItem(child, child.length(), "temporary"))
                    if (results.size >= 5000) break
                }
            }
        }
        results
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
