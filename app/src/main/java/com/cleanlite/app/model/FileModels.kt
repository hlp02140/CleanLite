package com.cleanlite.app.model

enum class FileCategory(
    val displayName: String,
    val shortHint: String
) {
    IMAGE("图片", "照片、截图、缓存图"),
    VIDEO("视频", "下载视频、录屏、短视频缓存"),
    AUDIO("音频", "音乐、录音、聊天语音"),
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

data class SecondaryUserProfile(
    val userId: Int,
    val label: String,
    val storageRoot: String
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
    val userId: Int = 0,
    val userLabel: String = "",
    val isChatMedia: Boolean = false,
    val advice: CleanAdvice = CleanAdvice(RiskLevel.REVIEW, "按需确认", "建议预览确认后再决定是否清理"),
    val requiresShizuku: Boolean,
    val detectedByMagic: Boolean = false,
    val isHidden: Boolean = false
) {
    val ownerAppKey: String?
        get() = ownerPackage?.let { "$userId:$it" }
}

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
    val userId: Int = 0,
    val userLabel: String = "",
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

data class DuplicateScopeSnapshot(
    val scopeKey: String,
    val scopeTitle: String?,
    val scannedAtMs: Long,
    val groups: List<DuplicateGroup>
)

data class DuplicateScanProgress(
    val isScanning: Boolean = false,
    val phaseLabel: String = "",
    val processedCandidates: Int = 0,
    val totalCandidates: Int = 0
)

data class AppStorageEntry(
    val packageName: String,
    val userId: Int = 0,
    val userLabel: String = "",
    val appName: String,
    val versionName: String,
    val isSystemApp: Boolean,
    val isInstalled: Boolean,
    val apkSizeBytes: Long,
    val fileCount: Int,
    val totalFileBytes: Long,
    val chatFileCount: Int = 0,
    val chatFileBytes: Long = 0L,
    val safeCleanCount: Int,
    val safeCleanBytes: Long,
    val categoryCounts: Map<FileCategory, Int>,
    val primaryRelativeDir: String?,
    val adviceSummary: String
) {
    val appKey: String get() = "$userId:$packageName"
    val isClone: Boolean get() = userId != 0
}

data class ScanProgress(
    val isScanning: Boolean = false,
    val phaseLabel: String = "",
    val currentPath: String = "",
    val scannedFiles: Int = 0,
    val scannedBytes: Long = 0L,
    val shizukuIncluded: Boolean = false,
    val clonedUsersScanned: Int = 0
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
    SIZE_ASC("体积从小到大"),
    TIME_DESC("修改时间最新"),
    TIME_ASC("修改时间最早"),
    NAME_ASC("名称排序")
}

data class DeleteReport(
    val requestedCount: Int,
    val deletedCount: Int,
    val failedCount: Int,
    val freedBytes: Long,
    val alreadyMissingCount: Int = 0
)
