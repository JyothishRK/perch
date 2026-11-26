package com.perch.photos

import android.content.Context
import coil3.ImageLoader
import coil3.disk.DiskCache
import coil3.request.ImageRequest
import coil3.size.Size
import okio.Path.Companion.toPath

private var loader: ImageLoader? = null

/** Module-private Coil loader: disk cache capped at 200 MB. */
@Synchronized
internal fun photoImageLoader(context: Context): ImageLoader = loader ?: ImageLoader.Builder(context.applicationContext)
    .diskCache { DiskCache.Builder().directory(context.applicationContext.cacheDir.resolve("photo_cache").absolutePath.toPath()).maxSizeBytes(200L * 1024 * 1024).build() }
    .build().also { loader = it }

/** Downscaled to the screen; same size everywhere so a preloaded image hits the memory cache. */
internal fun photoRequest(context: Context, photo: Photo): ImageRequest {
    val m = context.resources.displayMetrics
    return ImageRequest.Builder(context).data(photo.uri).size(Size(m.widthPixels, m.heightPixels)).build()
}
