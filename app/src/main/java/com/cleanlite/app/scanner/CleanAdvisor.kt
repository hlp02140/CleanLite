package com.cleanlite.app.scanner

import com.cleanlite.app.model.CleanAdvice
import com.cleanlite.app.model.FileCategory
import com.cleanlite.app.model.RiskLevel

/**
 * Pure rule-based cleanup advisor that evaluates each file's directory, ownership,
 * install status, and type into clear risk tiers and plain-Chinese guidance.
 */
object CleanAdvisor {

    private val cachePathMarkers = listOf(
        "/cache/", "/code_cache/", "/temp/", "/tmp/", "/logs/", "/log/",
        "/crash/", "/.thumbnails/", "/thumbnails/", "/thumb/", "/splash/",
        "/ad_cache/", "/ads/", "/preload/", "/exo_cache/", "/glide/",
        "/fresco/", "/image_manager_disk_cache/", "/okhttp/", "/webview/",
        "/tbslog/", "/xlog/", "/qlog/", "/avatar/", "/sticker_cache/"
    )

    private val safeJunkExts = setOf("tmp", "temp", "log", "crash", "dmp", "tombstone", "cache")

    private val criticalDataExts = setOf(
        "db", "db-wal", "db-shm", "db-journal", "sqlite", "sqlite3",
        "realm", "mmkv", "key", "keystore", "jks", "pem", "p12", "pfx", "obb"
    )

    private val criticalPathMarkers = listOf(
        "/databases/", "/shared_prefs/", "/backup/", "/backups/", "/msgbackup/",
        "/chatstorage/", "/account/", "/wallet/", "/keystore/"
    )

    fun evaluate(
        relativeDir: String,
        fileName: String,
        extension: String,
        category: FileCategory,
        ownerPackage: String?,
        ownerAppName: String?,
        ownerInstalled: Boolean,
        detectedByMagic: Boolean
    ): CleanAdvice {
        val dirNorm = "/${relativeDir.lowercase().trim('/')}/"
        val ext = extension.lowercase()
        val appDisplay = ownerAppName ?: ownerPackage ?: "该应用"

        // 1. High-risk: Camera originals (irreplaceable personal memories)
        if (dirNorm.startsWith("/dcim/camera/") || dirNorm == "/dcim/camera/") {
            return CleanAdvice(
                level = RiskLevel.HIGH_RISK,
                summary = "相机原片慎删",
                detail = "属于手机相机拍摄的原始照片或视频，删除后无法恢复，请确认已备份到云端或电脑。"
            )
        }

        // 2. High-risk: Databases, keys, backups, active OBB game packs
        if (ownerInstalled && (ext in criticalDataExts || criticalPathMarkers.any { dirNorm.contains(it) })) {
            val extra = if (ext == "obb") "已安装应用的数据包，删除会导致游戏/软件无法运行" else "可能包含应用配置、数据库、聊天记录或密钥，误删会导致数据丢失"
            return CleanAdvice(
                level = RiskLevel.HIGH_RISK,
                summary = "核心数据慎删",
                detail = "$appDisplay 的核心文件：$extra。"
            )
        }

        // 3. Safe-clean: Uninstalled residual app data/obb
        if (!ownerInstalled && ownerPackage != null &&
            (dirNorm.startsWith("/android/data/") || dirNorm.startsWith("/android/obb/") || dirNorm.startsWith("/android/media/"))
        ) {
            return CleanAdvice(
                level = RiskLevel.SAFE_CLEAN,
                summary = "已卸载残留 · 建议清理",
                detail = "对应软件（$appDisplay）已从手机卸载，此目录为遗留数据或缓存，通常可直接清理释放空间。"
            )
        }

        // 4. Safe-clean: Cache / temp / log / thumbnail directories
        if (cachePathMarkers.any { dirNorm.contains(it) } ||
            relativeDir.endsWith("/cache", ignoreCase = true) ||
            relativeDir.equals("cache", ignoreCase = true) ||
            ext in safeJunkExts
        ) {
            return CleanAdvice(
                level = RiskLevel.SAFE_CLEAN,
                summary = "缓存/日志 · 建议清理",
                detail = "$appDisplay 产生的临时缓存、缩略图或日志文件，清理后软件需要时会自动重建，一般不影响核心数据。"
            )
        }

        // 5. Safe-clean: APK installers
        if (category == FileCategory.APK) {
            return CleanAdvice(
                level = RiskLevel.SAFE_CLEAN,
                summary = "安装包 · 建议清理",
                detail = "软件安装包文件；如果对应应用已经安装完成，删除安装包不会影响已装好的软件。"
            )
        }

        // 6. Safe-clean: Disguised cache media inside Android/data
        if (detectedByMagic && dirNorm.startsWith("/android/data/")) {
            return CleanAdvice(
                level = RiskLevel.SAFE_CLEAN,
                summary = "隐藏媒体缓存 · 建议清理",
                detail = "$appDisplay 在私有目录中隐藏保存的无后缀媒体缓存，预览确认不需要后可直接清理。"
            )
        }

        // 7. Review: Chat / social media / downloads / screenshots / archives
        if (ownerPackage in setOf("com.tencent.mm", "com.tencent.mobileqq", "org.telegram.messenger", "org.telegram.messenger.web", "com.whatsapp")) {
            return CleanAdvice(
                level = RiskLevel.REVIEW,
                summary = "聊天媒体 · 按需清理",
                detail = "$appDisplay 聊天收发或缓存的${category.displayName}，清理前请先点击预览确认无需保留。"
            )
        }

        if (dirNorm.startsWith("/pictures/screenshots/") || dirNorm.startsWith("/dcim/screenshots/")) {
            return CleanAdvice(
                level = RiskLevel.REVIEW,
                summary = "屏幕截图 · 按需清理",
                detail = "系统截图文件，通常大量堆积旧截图，建议筛选保留重要凭证后批量清理。"
            )
        }

        if (dirNorm.startsWith("/download/") || dirNorm.startsWith("/downloads/")) {
            return CleanAdvice(
                level = RiskLevel.REVIEW,
                summary = "下载文件 · 按需清理",
                detail = "通过浏览器或软件下载的${category.displayName}，确认已使用完毕后可安全删除。"
            )
        }

        if (category == FileCategory.ARCHIVE) {
            return CleanAdvice(
                level = RiskLevel.REVIEW,
                summary = "压缩包 · 确认后删",
                detail = "压缩归档文件，如果已经解压且不再需要原始压缩包，可删除释放空间。"
            )
        }

        if (category == FileCategory.DOCUMENT) {
            return CleanAdvice(
                level = RiskLevel.REVIEW,
                summary = "文档资料 · 确认后删",
                detail = "$appDisplay 相关的文档文件，删除前请确认不含重要资料或工作文件。"
            )
        }

        return CleanAdvice(
            level = RiskLevel.REVIEW,
            summary = "按需确认",
            detail = "归属于 $appDisplay 的${category.displayName}，建议点击预览确认用途后按需删除。"
        )
    }

    fun summarizeForApp(
        appName: String,
        isInstalled: Boolean,
        totalBytes: Long,
        safeCleanBytes: Long,
        fileCount: Int
    ): String {
        if (!isInstalled) {
            return "$appName 已卸载，但仍残留 $fileCount 个文件，建议直接一键清理全部残留。"
        }
        if (fileCount == 0) {
            return "未在外部存储检索到该应用产生的大体积文件。"
        }
        val ratio = if (totalBytes > 0L) safeCleanBytes.toDouble() / totalBytes.toDouble() else 0.0
        return when {
            safeCleanBytes >= 100L * 1024L * 1024L || ratio >= 0.35 ->
                "检测到较多缓存/临时文件，推荐先点击「一键清缓存」，其余媒体文件按需筛选删除。"
            safeCleanBytes > 0L ->
                "含少量可安全清理缓存，主体为下载或聊天媒体文件，建议按分类预览后有选择地删除。"
            else ->
                "当前主要是下载/保存的业务文件（图片、视频或文档），请先预览确认不需要再清理。"
        }
    }
}
