package com.cleanlite.app

import android.app.Application
import coil.ImageLoader
import coil.ImageLoaderFactory
import coil.decode.VideoFrameDecoder
import com.cleanlite.app.scanner.AppInventoryScanner
import com.cleanlite.app.scanner.DuplicateScanner
import com.cleanlite.app.scanner.StorageScanner
import com.cleanlite.app.shizuku.ShizukuBridge
import com.cleanlite.app.util.AppIconFetcher
import com.cleanlite.app.util.FileMediaFetcher

class CleanLiteApp : Application(), ImageLoaderFactory {

    lateinit var shizukuBridge: ShizukuBridge
        private set

    lateinit var storageScanner: StorageScanner
        private set

    lateinit var duplicateScanner: DuplicateScanner
        private set

    lateinit var appInventoryScanner: AppInventoryScanner
        private set

    override fun onCreate() {
        super.onCreate()
        shizukuBridge = ShizukuBridge(this).also { it.init() }
        storageScanner = StorageScanner(this, shizukuBridge)
        duplicateScanner = DuplicateScanner(shizukuBridge)
        appInventoryScanner = AppInventoryScanner(this, shizukuBridge)
    }

    override fun newImageLoader(): ImageLoader {
        return ImageLoader.Builder(this)
            .components {
                add(VideoFrameDecoder.Factory())
                add(FileMediaFetcher.Factory(shizukuBridge))
                add(AppIconFetcher.Factory())
            }
            .crossfade(true)
            .build()
    }
}
