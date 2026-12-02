package com.cleanlite.app.model

enum class FileCategory(
    val displayName: String,
    val shortHint: String
) {
    IMAGE("图片", "照片、截图、缓存图"),
    VIDEO("视频", "下载视频、录屏、短视频缓存"),
    AUDIO("音频", "音乐、录音、语音"),
    DOCUMENT("文档", "PDF、Office、电子书、文本"),
    ARCHIVE("压缩包", "ZIP、RAR、7Z、TAR"),
    APK("安装包", "APK、APKS、XAPK"),
    OTHER("其他文件", "未归类与自定义后缀文件")
}

enum class RiskLevel(val badgeLabel: String, val filterLabel: String) {
    SAFE_CLEAN("建议清理", "建议清理"),
    REVIEW("按需确认", "按需确认"),
    HIGH_RISK("高风险慎删", "高风险")
}

data class CleanAdvice(
    val level: RiskLevel,
    val summary: String,
    val detail: String
)

data class ScannedFile(
    val path: String,
    val name: String,
    val extension: String,
    val sizeBytes: Long,
    val lastModifiedMs: Long,
    val category: FileCategory,
    val relativeDir: String,
    val areaKey: String,
    val areaLabel: String,
    val ownerPackage: String? = null,
    val ownerAppName: String? = null,
    val ownerInstalled: Boolean = true,
    val advice: CleanAdvice = CleanAdvice(RiskLevel.REVIEW, "按需确认", "建议预览确认后再决定是否清理"),
    val requiresShizuku: Boolean,
    val detectedByMagic: Boolean = false,
    val isHidden: Boolean = false
)

data class CategorySummary(
    val category: FileCategory,
    val count: Int,
    val totalBytes: Long
)

data class FolderAreaSummary(
    val areaKey: String,
    val areaLabel: String,
    val sampleRelativeDir: String,
    val ownerPackage: String? = null,
    val count: Int,
    val totalBytes: Long,
    val safeCleanBytes: Long = 0L,
    val requiresShizuku: Boolean
)

data class DuplicateGroup(
    val hash: String,
    val sizeBytes: Long,
    val category: FileCategory,
    val files: List<ScannedFile>,
    val keepPath: String
) {
    val redundantCount: Int get() = (files.size - 1).coerceAtLeast(0)
    val reclaimableBytes: Long get() = sizeBytes * redundantCount
}

data class DuplicateScanProgress(
    val isScanning: Boolean = false,
    val phaseLabel: String = "",
    val processedCandidates: Int = 0,
    val totalCandidates: Int = 0
)

data class AppStorageEntry(
    val packageName: String,
    val appName: String,
    val versionName: String,
    val isSystemApp: Boolean,
    val isInstalled: Boolean,
    val apkSizeBytes: Long,
    val fileCount: Int,
    val totalFileBytes: Long,
    val safeCleanCount: Int,
    val safeCleanBytes: Long,
    val categoryCounts: Map<FileCategory, Int>,
    val primaryRelativeDir: String?,
    val adviceSummary: String
)

data class ScanProgress(
    val isScanning: Boolean = false,
    val phaseLabel: String = "",
    val currentPath: String = "",
    val scannedFiles: Int = 0,
    val scannedBytes: Long = 0L,
    val shizukuIncluded: Boolean = false
)

data class StorageStats(
    val totalBytes: Long = 0L,
    val usedBytes: Long = 0L,
    val freeBytes: Long = 0L
)

enum class ShizukuStatus {
    NOT_INSTALLED,
    NOT_RUNNING,
    PERMISSION_REQUIRED,
    CONNECTING,
    READY,
    UNSUPPORTED_VERSION
}

enum class SortOption(val label: String) {
    SIZE_DESC("体积从大到小"),
    TIME_DESC("时间最新"),
    NAME_ASC("名称排序")
}

data class DeleteReport(
    val requestedCount: Int,
    val deletedCount: Int,
    val failedCount: Int,
    val freedBytes: Long
)
