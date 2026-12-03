package com.cleanlite.app.scanner

import com.cleanlite.app.model.DuplicateGroup
import com.cleanlite.app.model.DuplicateScanProgress
import com.cleanlite.app.model.RiskLevel
import com.cleanlite.app.model.ScannedFile
import com.cleanlite.app.shizuku.ShizukuBridge
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import java.io.File
import kotlin.coroutines.coroutineContext

/**
 * Three-stage exact duplicate detector:
 * 1) Exact byte size grouping (instant, 0 I/O)
 * 2) Partial head+tail 16KB SHA-256 fingerprint (eliminates >99% collisions)
 * 3) Full SHA-256 verification (100% exact, supports Shizuku Android/data in-process hashing)
 */
class DuplicateScanner(private val shizukuBridge: ShizukuBridge) {

    companion object {
        const val DEFAULT_MIN_SIZE_BYTES = 1024L

        /**
         * Selects the single best copy to KEEP in a duplicate group:
         * prefers non-cache, non-hidden user folders (e.g. DCIM/Camera, Pictures)
         * over app private/cache copies, then shorter directory path, then oldest copy.
         */
        fun chooseBestKeepPath(files: List<ScannedFile>): String {
            return files.minWith(
                compareBy<ScannedFile>(
                    { keepPriorityRank(it) },
                    { if (it.requiresShizuku) 1 else 0 },
                    { if (it.isHidden) 1 else 0 },
                    { it.relativeDir.length },
                    { if (it.lastModifiedMs > 0L) it.lastModifiedMs else Long.MAX_VALUE },
                    { it.path }
                )
            ).path
        }

        private fun keepPriorityRank(file: ScannedFile): Int {
            val dir = file.relativeDir.lowercase()
            return when {
                dir.startsWith("dcim/camera") -> 0
                dir.startsWith("dcim") || dir.startsWith("pictures") ||
                    dir.startsWith("movies") || dir.startsWith("music") ||
                    dir.startsWith("documents") -> 1
                file.advice.level == RiskLevel.HIGH_RISK -> 2
                file.advice.level == RiskLevel.REVIEW && !file.requiresShizuku -> 3
                file.advice.level == RiskLevel.REVIEW -> 4
                else -> 5
            }
        }
    }

    suspend fun findDuplicates(
        files: List<ScannedFile>,
        minSizeBytes: Long = DEFAULT_MIN_SIZE_BYTES,
        onProgress: (DuplicateScanProgress) -> Unit
    ): List<DuplicateGroup> = withContext(Dispatchers.IO) {
        onProgress(DuplicateScanProgress(isScanning = true, phaseLabel = "第 1/3 步：按文件大小初筛..."))

        // Stage 1: Group by exact file size
        val sizeCandidates = files
            .asSequence()
            .filter { it.sizeBytes >= minSizeBytes }
            .groupBy { it.sizeBytes }
            .values
            .filter { it.size >= 2 }
            .flatten()
            .toList()

        if (sizeCandidates.isEmpty()) {
            onProgress(DuplicateScanProgress(isScanning = false, phaseLabel = "查重完成"))
            return@withContext emptyList()
        }

        // Stage 2: Fast partial head+tail hash
        onProgress(
            DuplicateScanProgress(
                isScanning = true,
                phaseLabel = "第 2/3 步：快速提取文件特征...",
                processedCandidates = 0,
                totalCandidates = sizeCandidates.size
            )
        )
        val partialHashes = computeHashesForFiles(sizeCandidates, fullHash = false) { done ->
            onProgress(
                DuplicateScanProgress(
                    isScanning = true,
                    phaseLabel = "第 2/3 步：快速提取文件特征...",
                    processedCandidates = done,
                    totalCandidates = sizeCandidates.size
                )
            )
        }

        val partialCandidates = sizeCandidates
            .mapNotNull { file -> partialHashes[file.path]?.let { h -> "${file.sizeBytes}:$h" to file } }
            .groupBy({ it.first }, { it.second })
            .values
            .filter { it.size >= 2 }
            .flatten()

        if (partialCandidates.isEmpty()) {
            onProgress(DuplicateScanProgress(isScanning = false, phaseLabel = "查重完成"))
            return@withContext emptyList()
        }

        // Stage 3: Full SHA-256 verification only for files > 16KB (<= 16KB were already read in full in Stage 2)
        val (smallExact, largeCandidates) = partialCandidates.partition {
            it.sizeBytes <= FileHasher.FULL_READ_PARTIAL_LIMIT_BYTES
        }
        val finalHashes = HashMap<String, String>(partialCandidates.size)
        for (file in smallExact) {
            val ph = partialHashes[file.path] ?: continue
            finalHashes[file.path] = "s:$ph"
        }

        if (largeCandidates.isNotEmpty()) {
            onProgress(
                DuplicateScanProgress(
                    isScanning = true,
                    phaseLabel = "第 3/3 步：SHA-256 精确比对...",
                    processedCandidates = 0,
                    totalCandidates = largeCandidates.size
                )
            )
            val fullHashes = computeHashesForFiles(largeCandidates, fullHash = true) { done ->
                onProgress(
                    DuplicateScanProgress(
                        isScanning = true,
                        phaseLabel = "第 3/3 步：SHA-256 精确比对...",
                        processedCandidates = done,
                        totalCandidates = largeCandidates.size
                    )
                )
            }
            finalHashes.putAll(fullHashes)
        }

        val groups = partialCandidates
            .mapNotNull { file -> finalHashes[file.path]?.let { h -> h to file } }
            .groupBy({ it.first }, { it.second })
            .mapNotNull { (hash, dupFiles) ->
                if (dupFiles.size < 2) return@mapNotNull null
                val keepPath = chooseBestKeepPath(dupFiles)
                val sorted = dupFiles.sortedWith(
                    compareBy<ScannedFile> { if (it.path == keepPath) 0 else 1 }
                        .thenBy { it.relativeDir }
                )
                DuplicateGroup(
                    hash = hash,
                    sizeBytes = sorted.first().sizeBytes,
                    category = sorted.first().category,
                    files = sorted,
                    keepPath = keepPath
                )
            }
            .sortedByDescending { it.reclaimableBytes }

        onProgress(
            DuplicateScanProgress(
                isScanning = false,
                phaseLabel = "查重完成",
                processedCandidates = largeCandidates.size.coerceAtLeast(partialCandidates.size),
                totalCandidates = largeCandidates.size.coerceAtLeast(partialCandidates.size)
            )
        )
        groups
    }

    private suspend fun computeHashesForFiles(
        candidates: List<ScannedFile>,
        fullHash: Boolean,
        onProcessed: (Int) -> Unit
    ): Map<String, String> {
        val result = HashMap<String, String>(candidates.size)
        val normal = candidates.filter { !it.requiresShizuku }
        val shizuku = candidates.filter { it.requiresShizuku }

        var processed = 0
        var lastEmit = 0L

        for (file in normal) {
            coroutineContext.ensureActive()
            val h = FileHasher.compute(File(file.path), fullHash)
            if (!h.isNullOrEmpty()) {
                result[file.path] = h
            }
            processed++
            val now = System.currentTimeMillis()
            if (now - lastEmit >= 120L) {
                lastEmit = now
                onProcessed(processed)
            }
        }

        if (shizuku.isNotEmpty()) {
            for (batch in shizuku.chunked(100)) {
                coroutineContext.ensureActive()
                val batchMap = shizukuBridge.computeHashes(batch.map { it.path }, fullHash)
                result.putAll(batchMap)
                processed += batch.size
                onProcessed(processed)
            }
        }
        onProcessed(processed)
        return result
    }
}
