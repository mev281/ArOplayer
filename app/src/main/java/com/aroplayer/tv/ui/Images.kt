package com.aroplayer.tv.ui

import android.app.Application
import android.widget.ImageView
import coil.Coil
import coil.ImageLoader
import coil.dispose
import coil.load
import coil.memory.MemoryCache
import coil.request.CachePolicy
import coil.size.Scale
import coil.size.Size
import coil.disk.DiskCache

/** TV kutularında logo/poster bellek tavanı ve sabit çözünürlük. */
object Images {

    fun install(app: Application) {
        Coil.setImageLoader(
            ImageLoader.Builder(app)
                .memoryCache {
                    MemoryCache.Builder(app)
                        .maxSizeBytes(24L * 1024L * 1024L)
                        .build()
                }
                .diskCache {
                    DiskCache.Builder()
                        .directory(app.cacheDir.resolve("coil"))
                        .maxSizeBytes(48L * 1024L * 1024L)
                        .build()
                }
                .crossfade(false)
                .respectCacheHeaders(false)
                .build()
        )
    }

    fun loadLogo(view: ImageView, url: String?) {
        if (url.isNullOrBlank()) {
            view.dispose()
            view.setImageDrawable(null)
            return
        }
        view.load(url) {
            size(Size(84, 60))
            scale(Scale.FIT)
            memoryCachePolicy(CachePolicy.ENABLED)
            diskCachePolicy(CachePolicy.ENABLED)
            crossfade(false)
        }
    }

    fun loadPoster(view: ImageView, url: String?) {
        if (url.isNullOrBlank()) {
            view.dispose()
            view.setImageDrawable(null)
            return
        }
        view.load(url) {
            size(Size(320, 480))
            scale(Scale.FILL)
            memoryCachePolicy(CachePolicy.ENABLED)
            diskCachePolicy(CachePolicy.ENABLED)
            crossfade(false)
        }
    }

    fun loadOsdLogo(view: ImageView, url: String?) {
        if (url.isNullOrBlank()) {
            view.dispose()
            view.setImageDrawable(null)
            view.visibility = android.view.View.GONE
            return
        }
        view.visibility = android.view.View.VISIBLE
        view.load(url) {
            size(Size(96, 72))
            scale(Scale.FIT)
            crossfade(false)
        }
    }

    fun clear(view: ImageView) {
        view.dispose()
        view.setImageDrawable(null)
    }
}
