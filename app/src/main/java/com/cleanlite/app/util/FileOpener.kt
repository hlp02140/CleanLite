package com.cleanlite.app.util

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.BitmapFactory
import android.media.MediaMetadataRetriever
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.os.ParcelFileDescriptor
import android.provider.DocumentsContract
import android.provider.Settings
import androidx.core.content.FileProvider
import com.cleanlite.app.BuildConfig
import com.cleanlite.app.model.FileCategory
import com.cleanlite.app.model.ScannedFile
import com.cleanlite.app.scanner.FileClassifier
import com.cleanlite.app.shizuku.ShizukuBridge
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream

data class FileDetailInfo(
    val resolution: String? = null,
    val durationText: String? = null,
    val apkAppName: String? = null,
    val apkPackageName: String? = null,
    val apkVersionName: String? = null,
    val textSnippet: String? = null
)

object FileOpener {

    private const val MAX_TEXT_SNIPPET_BYTES = 16 * 1024
    private const val MAX_PREVIEW_CACHE_BYTES = 120L * 1024L * 1024L
    private val textLikeExts = setOf("txt", "md", "log", "json", "xml", "csv", "yaml", "yml", "html", "htm")

    suspend fun inspect(
        context: Context,
        shizukuBridge: ShizukuBridge,
        file: ScannedFile
    ): FileDetailInfo = withContext(Dispatchers.IO) {
        when (file.category) {
            FileCategory.IMAGE -> inspectImage(shizukuBridge, file)
            FileCategory.VIDEO, FileCategory.AUDIO -> inspectMedia(shizukuBridge, file)
            FileCategory.APK -> inspectApk(context, file)
            FileCategory.DOCUMENT, FileCategory.OTHER -> {
                if (file.extension in textLikeExts && file.sizeBytes in 1L..5L * 1024L * 1024L) {
                    inspectTextSnippet(shizukuBridge, file)
                } else {
                    FileDetailInfo()
                }
            }
            else -> FileDetailInfo()
        }
    }

    suspend fun openWithSystemApp(
        context: Context,
        shizukuBridge: ShizukuBridge,
        file: ScannedFile
    ): Result<Unit> = withContext(Dispatchers.IO) {
        try {
            val targetFile = if (!file.requiresShizuku) {
                File(file.path)
            } else {
                copyShizukuFileToPreviewCache(context, shizukuBridge, file)
                    ?: return@withContext Result.failure(IllegalStateException("无法通过 Shizuku 读取该私有目录文件"))
            }

            if (!targetFile.exists()) {
                return@withContext Result.failure(IllegalStateException("文件已不存在"))
            }

            val uri = FileProvider.getUriForFile(
                context,
                "${BuildConfig.APPLICATION_ID}.fileprovider",
                targetFile
            )
            val mime = FileClassifier.mimeTypeFor(file.extension, file.category)
            val intent = Intent(Intent.ACTION_VIEW).apply {
                setDataAndType(uri, mime)
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }

            withContext(Dispatchers.Main) {
                context.startActivity(Intent.createChooser(intent, "选择打开方式").apply {
                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                })
            }
            Result.success(Unit)
        } catch (_: Throwable) {
            Result.failure(IllegalStateException("没有找到可打开此类文件的系统应用"))
        }
    }

    /**
     * Jumps to a scanned directory inside an available File Manager on the device:
     * 1) Try direct DocumentsContract directory viewing intents
     * 2) Try power-user & OEM file managers (ColorOS/Oplus/OnePlus/MIUI/Huawei/Honor/vivo/Samsung/MT/Material Files)
     * 3) Dynamically discover any launcher app whose package or label matches a File Manager
     * Always copies the exact path to clipboard when deep-linking isn't natively honored by the OEM ROM.
     */
    fun openFolderInFileManager(
        context: Context,
        relativeDir: String,
        userId: Int = 0
    ): Result<String> {
        val cleanRel = relativeDir.trim('/').let {
            if (it == "内部存储根目录") "" else it
        }
        val rootPath = if (userId == 0) {
            Environment.getExternalStorageDirectory().absolutePath.trimEnd('/')
        } else {
            "/storage/emulated/$userId"
        }
        val fullPath = if (cleanRel.isEmpty()) rootPath else "$rootPath/$cleanRel"
        val isRestricted = userId != 0 ||
            cleanRel.startsWith("Android/data", ignoreCase = true) ||
            cleanRel.startsWith("Android/obb", ignoreCase = true)

        val docId = if (cleanRel.isEmpty()) "primary:" else "primary:$cleanRel"
        val docUri = DocumentsContract.buildDocumentUri(
            "com.android.externalstorage.documents",
            docId
        )

        // 1. Direct jump with Material Files / DocumentsContract directory URI
        val directIntents = mutableListOf<Intent>()
        if (isPackageInstalled(context, "me.zhanghai.android.files")) {
            directIntents.add(
                Intent(Intent.ACTION_VIEW).apply {
                    setPackage("me.zhanghai.android.files")
                    setDataAndType(docUri, DocumentsContract.Document.MIME_TYPE_DIR)
                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_GRANT_READ_URI_PERMISSION)
                }
            )
        }
        directIntents.add(
            Intent(Intent.ACTION_VIEW).apply {
                setDataAndType(docUri, DocumentsContract.Document.MIME_TYPE_DIR)
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_GRANT_READ_URI_PERMISSION)
            }
        )
        directIntents.add(
            Intent(Intent.ACTION_VIEW).apply {
                setDataAndType(docUri, "resource/folder")
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_GRANT_READ_URI_PERMISSION)
            }
        )

        for (intent in directIntents) {
            try {
                val resolved = context.packageManager.queryIntentActivities(intent, 0)
                if (resolved.isNotEmpty()) {
                    context.startActivity(intent)
                    if (isRestricted) copyText(context, fullPath)
                    val tip = if (isRestricted) {
                        "已跳转文件管理（Android/data 如受限，已同步复制路径）"
                    } else {
                        "已跳转到文件管理：${cleanRel.ifEmpty { "内部存储根目录" }}"
                    }
                    return Result.success(tip)
                }
            } catch (_: Throwable) {
                // Continue to OEM & dynamic launcher fallback
            }
        }

        // 2. Curated OEM + third-party file manager packages (ColorOS/Oplus/OnePlus/MIUI/Huawei/Honor/vivo/Samsung/MT/FV/etc.)
        copyText(context, fullPath)
        val curatedPackages = listOf(
            "bin.mt.plus",
            "bin.mt.plus.canary",
            "me.zhanghai.android.files",
            "com.folderv.file",
            "com.oplus.filemanager",
            "com.coloros.filemanager",
            "com.oneplus.filemanager",
            "com.heytap.filemanager",
            "com.android.fileexplorer",
            "com.mi.android.globalFileexplorer",
            "com.huawei.filemanager",
            "com.hihonor.filemanager",
            "com.vivo.filemanager",
            "com.iqoo.filemanager",
            "com.android.filemanager",
            "com.sec.android.app.myfiles",
            "com.flyme.filemanager",
            "com.meizu.filemanager",
            "com.nubia.myfile",
            "com.zui.filemanager",
            "com.google.android.apps.nbu.files",
            "ru.zdevs.zarchiver",
            "ru.zdevs.zarchiver.pro",
            "pl.solidexplorer2",
            "com.mixplorer",
            "com.mixplorer.silver",
            "com.cxinventor.file.explorer",
            "com.estrongs.android.pop",
            "com.google.android.documentsui",
            "com.android.documentsui"
        )

        for (pkg in curatedPackages) {
            val launched = launchFileManagerPackage(context, pkg, fullPath)
            if (launched != null) {
                return Result.success("已打开「$launched」并复制目录路径：${cleanRel.ifEmpty { fullPath }}")
            }
        }

        // 3. Dynamic discovery across ALL launcher apps by package/label keyword
        val discovered = discoverDynamicFileManager(context)
        if (discovered != null) {
            val launched = launchFileManagerPackage(context, discovered, fullPath)
            if (launched != null) {
                return Result.success("已打开「$launched」并复制目录路径：${cleanRel.ifEmpty { fullPath }}")
            }
        }

        // 4. Last-resort universal Android DocumentsUI picker (always exists on Android 7-15)
        try {
            val treeIntent = Intent(Intent.ACTION_OPEN_DOCUMENT_TREE).apply {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                    putExtra(DocumentsContract.EXTRA_INITIAL_URI, docUri)
                }
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            context.startActivity(treeIntent)
            return Result.success("已打开系统文件浏览器并复制路径：${cleanRel.ifEmpty { fullPath }}")
        } catch (_: Throwable) {
        }

        return Result.failure(IllegalStateException("未检测到可打开的文件管理器，已复制目录路径到剪贴板"))
    }

    private fun isPackageInstalled(context: Context, packageName: String): Boolean {
        return try {
            context.packageManager.getPackageInfo(packageName, 0)
            true
        } catch (_: Throwable) {
            false
        }
    }

    private fun launchFileManagerPackage(context: Context, packageName: String, fullPath: String): String? {
        val pm = context.packageManager
        val launch = pm.getLaunchIntentForPackage(packageName) ?: return null
        return try {
            launch.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            launch.putExtra("path", fullPath)
            launch.putExtra("current_directory", fullPath)
            launch.putExtra("explorer_path", fullPath)
            launch.putExtra("org.openintents.extra.ABSOLUTE_PATH", fullPath)
            context.startActivity(launch)
            val label = try {
                pm.getApplicationLabel(pm.getApplicationInfo(packageName, 0))?.toString()
            } catch (_: Throwable) {
                null
            }
            label?.takeIf { it.isNotBlank() } ?: "文件管理"
        } catch (_: Throwable) {
            null
        }
    }

    private fun discoverDynamicFileManager(context: Context): String? {
        val pm = context.packageManager
        val mainIntent = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)
        val activities = try {
            pm.queryIntentActivities(mainIntent, 0)
        } catch (_: Throwable) {
            return null
        }
        val pkgKeywords = listOf("filemanager", "fileexplorer", "myfiles", "myfile", "documentsui", "zarchiver")
        val labelKeywords = listOf("文件管理", "我的文件", "文件浏览", "文件管理器", "mt管理器", "files")
        for (ri in activities) {
            val pkg = ri.activityInfo?.packageName ?: continue
            if (pkg == context.packageName) continue
            val pkgLower = pkg.lowercase()
            val labelLower = ri.loadLabel(pm)?.toString()?.lowercase().orEmpty()
            if (pkgKeywords.any { pkgLower.contains(it) } || labelKeywords.any { labelLower.contains(it) }) {
                return pkg
            }
        }
        return null
    }

    fun openAppSystemSettings(context: Context, packageName: String): Boolean {
        return try {
            val intent = Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS).apply {
                data = Uri.parse("package:$packageName")
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            context.startActivity(intent)
            true
        } catch (_: Throwable) {
            false
        }
    }

    fun launchSystemUninstall(context: Context, packageName: String): Boolean {
        return try {
            val intent = Intent(Intent.ACTION_DELETE).apply {
                data = Uri.parse("package:$packageName")
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            context.startActivity(intent)
            true
        } catch (_: Throwable) {
            false
        }
    }

    fun openExternalUrl(context: Context, url: String): Result<String> {
        return try {
            val intent = Intent(Intent.ACTION_VIEW, Uri.parse(url)).apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            context.startActivity(intent)
            Result.success("已打开浏览器访问项目主页")
        } catch (_: Throwable) {
            copyText(context, url)
            Result.failure(IllegalStateException("未找到可用浏览器，已复制链接到剪贴板"))
        }
    }

    fun copyPlainText(context: Context, text: String) {
        copyText(context, text)
    }

    private fun copyText(context: Context, text: String) {
        try {
            val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
            cm?.setPrimaryClip(ClipData.newPlainText("folder_path", text))
        } catch (_: Throwable) {
        }
    }

    private suspend fun copyShizukuFileToPreviewCache(
        context: Context,
        shizukuBridge: ShizukuBridge,
        file: ScannedFile
    ): File? {
        val previewDir = File(context.cacheDir, "shizuku_preview").apply { mkdirs() }
        prunePreviewCacheIfNeeded(previewDir)

        val safeName = buildString {
            val base = file.name.replace(Regex("[^a-zA-Z0-9._\\-\\u4e00-\\u9fa5]"), "_")
            append(base.take(80).ifBlank { "preview_file" })
            if (file.extension.isNotEmpty() && !base.lowercase().endsWith(".${file.extension}")) {
                append('.').append(file.extension)
            }
        }
        val dest = File(previewDir, safeName)
        val pfd = shizukuBridge.openReadOnlyFd(file.path) ?: return null
        return try {
            ParcelFileDescriptor.AutoCloseInputStream(pfd).use { input ->
                FileOutputStream(dest).use { output ->
                    input.copyTo(output, bufferSize = 32 * 1024)
                }
            }
            dest
        } catch (_: Throwable) {
            dest.delete()
            null
        }
    }

    private fun prunePreviewCacheIfNeeded(dir: File) {
        val files = dir.listFiles() ?: return
        val total = files.sumOf { it.length() }
        if (total <= MAX_PREVIEW_CACHE_BYTES) return
        files.sortedBy { it.lastModified() }.forEach { it.delete() }
    }

    private suspend fun inspectImage(shizukuBridge: ShizukuBridge, file: ScannedFile): FileDetailInfo {
        val opts = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        try {
            if (!file.requiresShizuku) {
                BitmapFactory.decodeFile(file.path, opts)
            } else {
                shizukuBridge.openReadOnlyFd(file.path)?.use { pfd ->
                    BitmapFactory.decodeFileDescriptor(pfd.fileDescriptor, null, opts)
                }
            }
        } catch (_: Throwable) {
            return FileDetailInfo()
        }
        return if (opts.outWidth > 0 && opts.outHeight > 0) {
            FileDetailInfo(resolution = "${opts.outWidth} × ${opts.outHeight}")
        } else {
            FileDetailInfo()
        }
    }

    private suspend fun inspectMedia(shizukuBridge: ShizukuBridge, file: ScannedFile): FileDetailInfo {
        val retriever = MediaMetadataRetriever()
        return try {
            if (!file.requiresShizuku) {
                retriever.setDataSource(file.path)
            } else {
                val pfd = shizukuBridge.openReadOnlyFd(file.path) ?: return FileDetailInfo()
                pfd.use { retriever.setDataSource(it.fileDescriptor) }
            }
            val durationMs = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)?.toLongOrNull() ?: 0L
            val w = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_WIDTH)?.toIntOrNull()
            val h = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_HEIGHT)?.toIntOrNull()
            FileDetailInfo(
                resolution = if (w != null && h != null && w > 0 && h > 0) "$w × $h" else null,
                durationText = Formatters.formatDuration(durationMs).ifEmpty { null }
            )
        } catch (_: Throwable) {
            FileDetailInfo()
        } finally {
            try {
                retriever.release()
            } catch (_: Throwable) {
            }
        }
    }

    private fun inspectApk(context: Context, file: ScannedFile): FileDetailInfo {
        if (file.requiresShizuku || file.extension != "apk") return FileDetailInfo()
        return try {
            val pm = context.packageManager
            val pkgInfo = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                pm.getPackageArchiveInfo(file.path, PackageManager.PackageInfoFlags.of(0))
            } else {
                @Suppress("DEPRECATION")
                pm.getPackageArchiveInfo(file.path, 0)
            } ?: return FileDetailInfo()
            val appInfo = pkgInfo.applicationInfo
            val label = if (appInfo != null) {
                appInfo.sourceDir = file.path
                appInfo.publicSourceDir = file.path
                appInfo.loadLabel(pm)?.toString()
            } else {
                null
            }
            FileDetailInfo(
                apkAppName = label,
                apkPackageName = pkgInfo.packageName,
                apkVersionName = pkgInfo.versionName
            )
        } catch (_: Throwable) {
            FileDetailInfo()
        }
    }

    private suspend fun inspectTextSnippet(shizukuBridge: ShizukuBridge, file: ScannedFile): FileDetailInfo {
        val buf = ByteArray(MAX_TEXT_SNIPPET_BYTES)
        val read = try {
            if (!file.requiresShizuku) {
                FileInputStream(file.path).use { it.read(buf) }
            } else {
                shizukuBridge.openReadOnlyFd(file.path)?.let { pfd ->
                    ParcelFileDescriptor.AutoCloseInputStream(pfd).use { it.read(buf) }
                } ?: -1
            }
        } catch (_: Throwable) {
            -1
        }
        if (read <= 0) return FileDetailInfo()
        val raw = String(buf, 0, read, Charsets.UTF_8)
        val lines = raw.lineSequence().take(12).joinToString("\n").trim()
        return if (lines.isNotEmpty()) FileDetailInfo(textSnippet = lines) else FileDetailInfo()
    }
}
