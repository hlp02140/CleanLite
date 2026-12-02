package com.cleanlite.app.util

import android.content.Context
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.drawable.BitmapDrawable
import android.media.MediaMetadataRetriever
import android.os.Build
import coil.ImageLoader
import coil.decode.DataSource
import coil.fetch.DrawableResult
import coil.fetch.FetchResult
import coil.fetch.Fetcher
import coil.request.Options
import coil.size.Dimension
import com.cleanlite.app.model.FileCategory
import com.cleanlite.app.model.ScannedFile
import com.cleanlite.app.shizuku.ShizukuBridge
import java.io.File

/**
 * Custom Coil Fetcher for:
 * 1) Images & videos inside Android/data (read directly via Shizuku ParcelFileDescriptor, no full copy)
 * 2) Local APK icons parsed via PackageManager
 */
class FileMediaFetcher(
    private val item: ScannedFile,
    private val options: Options,
    private val shizukuBridge: ShizukuBridge
) : Fetcher {

    override suspend fun fetch(): FetchResult? {
        val targetWidth = (options.size.width as? Dimension.Pixels)?.px ?: 256
        val targetHeight = (options.size.height as? Dimension.Pixels)?.px ?: 256

        return when {
            !item.requiresShizuku && item.category == FileCategory.APK && item.extension == "apk" -> {
                loadApkIcon(options.context, item.path)
            }
            item.requiresShizuku && item.category == FileCategory.IMAGE -> {
                decodeShizukuImage(options.context, item.path, targetWidth, targetHeight)
            }
            item.requiresShizuku && item.category == FileCategory.VIDEO -> {
                decodeShizukuVideoFrame(options.context, item.path, targetWidth, targetHeight)
            }
            else -> null
        }
    }

    private fun loadApkIcon(context: Context, path: String): FetchResult? {
        val file = File(path)
        if (!file.exists() || !file.canRead()) return null
        return try {
            val pm = context.packageManager
            val pkgInfo = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                pm.getPackageArchiveInfo(path, PackageManager.PackageInfoFlags.of(0))
            } else {
                @Suppress("DEPRECATION")
                pm.getPackageArchiveInfo(path, 0)
            } ?: return null
            val appInfo = pkgInfo.applicationInfo ?: return null
            appInfo.sourceDir = path
            appInfo.publicSourceDir = path
            val icon = appInfo.loadIcon(pm) ?: return null
            DrawableResult(drawable = icon, isSampled = false, dataSource = DataSource.DISK)
        } catch (_: Throwable) {
            null
        }
    }

    private suspend fun decodeShizukuImage(
        context: Context,
        path: String,
        reqWidth: Int,
        reqHeight: Int
    ): FetchResult? {
        val boundsPfd = shizukuBridge.openReadOnlyFd(path) ?: return null
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        try {
            boundsPfd.use {
                BitmapFactory.decodeFileDescriptor(it.fileDescriptor, null, bounds)
            }
        } catch (_: Throwable) {
            return null
        }
        if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return null

        val sampleSize = calculateInSampleSize(bounds.outWidth, bounds.outHeight, reqWidth, reqHeight)
        val decodePfd = shizukuBridge.openReadOnlyFd(path) ?: return null
        val bitmap: Bitmap = try {
            decodePfd.use {
                val opts = BitmapFactory.Options().apply {
                    inSampleSize = sampleSize
                    inPreferredConfig = Bitmap.Config.RGB_565
                }
                BitmapFactory.decodeFileDescriptor(it.fileDescriptor, null, opts)
            }
        } catch (_: Throwable) {
            null
        } ?: return null

        return DrawableResult(
            drawable = BitmapDrawable(context.resources, bitmap),
            isSampled = sampleSize > 1,
            dataSource = DataSource.DISK
        )
    }

    private suspend fun decodeShizukuVideoFrame(
        context: Context,
        path: String,
        reqWidth: Int,
        reqHeight: Int
    ): FetchResult? {
        val pfd = shizukuBridge.openReadOnlyFd(path) ?: return null
        val retriever = MediaMetadataRetriever()
        return try {
            pfd.use {
                retriever.setDataSource(it.fileDescriptor)
                val bitmap = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O_MR1) {
                    retriever.getScaledFrameAtTime(
                        0L,
                        MediaMetadataRetriever.OPTION_CLOSEST_SYNC,
                        reqWidth.coerceAtMost(512),
                        reqHeight.coerceAtMost(512)
                    )
                } else {
                    retriever.getFrameAtTime(0L, MediaMetadataRetriever.OPTION_CLOSEST_SYNC)
                } ?: return null
                DrawableResult(
                    drawable = BitmapDrawable(context.resources, bitmap),
                    isSampled = true,
                    dataSource = DataSource.DISK
                )
            }
        } catch (_: Throwable) {
            null
        } finally {
            try {
                retriever.release()
            } catch (_: Throwable) {
            }
        }
    }

    private fun calculateInSampleSize(width: Int, height: Int, reqWidth: Int, reqHeight: Int): Int {
        var inSampleSize = 1
        if (height > reqHeight || width > reqWidth) {
            val halfHeight = height / 2
            val halfWidth = width / 2
            while (halfHeight / inSampleSize >= reqHeight && halfWidth / inSampleSize >= reqWidth) {
                inSampleSize *= 2
            }
        }
        return inSampleSize.coerceAtLeast(1)
    }

    class Factory(private val shizukuBridge: ShizukuBridge) : Fetcher.Factory<ScannedFile> {
        override fun create(data: ScannedFile, options: Options, imageLoader: ImageLoader): Fetcher? {
            val handled = (!data.requiresShizuku && data.category == FileCategory.APK && data.extension == "apk") ||
                (data.requiresShizuku && (data.category == FileCategory.IMAGE || data.category == FileCategory.VIDEO))
            return if (handled) FileMediaFetcher(data, options, shizukuBridge) else null
        }
    }
}

data class AppIconKey(val packageName: String)

class AppIconFetcher(
    private val key: AppIconKey,
    private val options: Options
) : Fetcher {
    override suspend fun fetch(): FetchResult? {
        return try {
            val icon = options.context.packageManager.getApplicationIcon(key.packageName)
            DrawableResult(drawable = icon, isSampled = false, dataSource = DataSource.DISK)
        } catch (_: Throwable) {
            null
        }
    }

    class Factory : Fetcher.Factory<AppIconKey> {
        override fun create(data: AppIconKey, options: Options, imageLoader: ImageLoader): Fetcher {
            return AppIconFetcher(data, options)
        }
    }
}
