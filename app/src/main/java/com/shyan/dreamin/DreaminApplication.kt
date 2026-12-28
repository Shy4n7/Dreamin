package com.shyan.dreamin

import android.app.Application
import android.graphics.Bitmap
import android.os.Build
import coil.ImageLoader
import coil.ImageLoaderFactory
import coil.disk.DiskCache
import coil.memory.MemoryCache
import coil.util.DebugLogger
import okhttp3.OkHttpClient
import java.util.concurrent.TimeUnit

class DreaminApplication : Application(), ImageLoaderFactory {

    override fun onCreate() {
        super.onCreate()
        TestReadout.catchCrashes(this)
        // Opening the database and warming sockets touches disk and the network, so keep it off
        // the main thread. The cover cache fills in a moment later; lookups wait briefly for it.
        Thread {
            com.shyan.dreamin.data.network.NetworkService.prewarmSockets()
            com.shyan.dreamin.data.service.OfficialArtworkService.attachStore(
                com.shyan.dreamin.data.local.AppDatabase.getInstance(this).posterCacheDao()
            )
        }.apply { name = "dreamin-init"; priority = Thread.NORM_PRIORITY - 1 }.start()
    }

    override fun newImageLoader(): ImageLoader {
        return ImageLoader.Builder(this)
            .okHttpClient(com.shyan.dreamin.data.network.NetworkService.httpClient)
            .memoryCache {
                MemoryCache.Builder(this)
                    .maxSizePercent(0.20)
                    .strongReferencesEnabled(true)
                    .build()
            }
            .diskCache {
                DiskCache.Builder()
                    .directory(cacheDir.resolve("image_cache"))
                    .maxSizeBytes(350L * 1024 * 1024) // 350 MB
                    .build()
            }
            .bitmapConfig(Bitmap.Config.HARDWARE)
            .allowHardware(true)
            .allowRgb565(true)
            .crossfade(100)
            .respectCacheHeaders(false)
            .build()
    }
}
