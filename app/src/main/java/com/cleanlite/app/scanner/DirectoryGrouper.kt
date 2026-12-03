package com.cleanlite.app.scanner

import com.cleanlite.app.model.ScannedFile
import com.cleanlite.app.model.SortOption

data class FileDirectoryGroup(
    val relativeDir: String,
    val areaLabel: String,
    val userId: Int = 0,
    val files: List<ScannedFile>,
    val totalBytes: Long,
    val latestModifiedMs: Long,
    val earliestModifiedMs: Long
)

/**
 * Groups files by logical directory (collapsing high-cardinality hex hash shards like
 * QQ chatpic/chatraw/e3a or WeChat image2/a1/b2) and sorts directory groups consistently
 * with the active [SortOption] so "Newest Modified" actually surfaces today's files first.
 */
object DirectoryGrouper {

    private val HEX_SHARD_REGEX = Regex("^[0-9a-fA-F]{1,3}$")
    private val WECHAT_STATUS_HASH_REGEX = Regex("^v\\d+_[0-9a-fA-F]{12,}$")

    fun logicalGroupDir(relativeDir: String): String {
        val parts = relativeDir.split('/').filter { it.isNotEmpty() }
        if (parts.size < 2) return relativeDir

        var end = parts.size
        // Strip up to 2 trailing short hex-bucket segments (e.g. chatraw/e3a, image2/a1/b2)
        repeat(2) {
            if (end > 2 && HEX_SHARD_REGEX.matches(parts[end - 1])) {
                end--
            }
        }
        // Collapse WeChat textstatus/v2_<hash> per-status subfolders
        if (end > 2 && parts[end - 2].equals("textstatus", ignoreCase = true) &&
            WECHAT_STATUS_HASH_REGEX.matches(parts[end - 1])
        ) {
            end--
        }
        return if (end == parts.size) relativeDir else parts.subList(0, end).joinToString("/")
    }

    fun groupAndSort(
        sortedFiles: List<ScannedFile>,
        sortOption: SortOption
    ): List<FileDirectoryGroup> {
        if (sortedFiles.isEmpty()) return emptyList()
        val groups = sortedFiles
            .groupBy { "${it.userId}:${logicalGroupDir(it.relativeDir)}" }
            .map { (_, list) ->
                val first = list.first()
                var totalBytes = 0L
                var maxMod = Long.MIN_VALUE
                var minMod = Long.MAX_VALUE
                for (f in list) {
                    totalBytes += f.sizeBytes
                    if (f.lastModifiedMs > maxMod) maxMod = f.lastModifiedMs
                    if (f.lastModifiedMs < minMod) minMod = f.lastModifiedMs
                }
                FileDirectoryGroup(
                    relativeDir = logicalGroupDir(first.relativeDir),
                    areaLabel = first.areaLabel,
                    userId = first.userId,
                    files = list,
                    totalBytes = totalBytes,
                    latestModifiedMs = if (maxMod == Long.MIN_VALUE) 0L else maxMod,
                    earliestModifiedMs = if (minMod == Long.MAX_VALUE) 0L else minMod
                )
            }

        return when (sortOption) {
            SortOption.SIZE_DESC -> groups.sortedByDescending { it.totalBytes }
            SortOption.SIZE_ASC -> groups.sortedBy { it.totalBytes }
            SortOption.TIME_DESC -> groups.sortedByDescending { it.latestModifiedMs }
            SortOption.TIME_ASC -> groups.sortedBy { it.earliestModifiedMs }
            SortOption.NAME_ASC -> groups.sortedBy { it.relativeDir.lowercase() }
        }
    }
}
