package com.perch.photos

import android.content.Context
import coil3.ImageLoader
import coil3.Uri
import coil3.decode.DataSource
import coil3.decode.ImageSource
import coil3.disk.DiskCache
import coil3.fetch.FetchResult
import coil3.fetch.Fetcher
import coil3.fetch.SourceFetchResult
import coil3.request.ImageRequest
import coil3.request.Options
import coil3.size.Size
import okio.FileSystem
import okio.Path.Companion.toOkioPath
import okio.Path.Companion.toPath
import okio.buffer
import okio.source
import java.io.File

private var loader: ImageLoader? = null

/** Module-private Coil loader: disk cache capped at 200 MB (network images only, so decrypted photos never land there). */
@Synchronized
internal fun photoImageLoader(context: Context): ImageLoader = loader ?: ImageLoader.Builder(context.applicationContext)
    .diskCache { DiskCache.Builder().directory(context.applicationContext.cacheDir.resolve("photo_cache").absolutePath.toPath()).maxSizeBytes(200L * 1024 * 1024).build() }
    .components { add(GooglePhotoFetcher.Factory(File(context.applicationContext.filesDir, "gphotos"))) }
    .build().also { loader = it }

/** Downscaled to the screen; same size everywhere so a preloaded image hits the memory cache. */
internal fun photoRequest(context: Context, photo: Photo): ImageRequest {
    val m = context.resources.displayMetrics
    return ImageRequest.Builder(context).data(photo.uri).size(Size(m.widthPixels, m.heightPixels)).build()
}

/** Reads a downloaded Google Photos copy, decrypting it as a stream; a not-yet-migrated plaintext copy is read as is. */
private class GooglePhotoFetcher(private val file: File) : Fetcher {
    override suspend fun fetch(): FetchResult {
        val source = if (isEncryptedPhoto(file)) {
            ImageSource(DecryptingInputStream(file.inputStream().buffered(), PhotoKeystore.key()).source().buffer(), FileSystem.SYSTEM)
        } else {
            ImageSource(file.toOkioPath(), FileSystem.SYSTEM)
        }
        return SourceFetchResult(source, "image/jpeg", DataSource.DISK)
    }

    class Factory(dir: File) : Fetcher.Factory<Uri> {
        private val prefix = dir.absolutePath + "/"
        override fun create(data: Uri, options: Options, imageLoader: ImageLoader): Fetcher? {
            val path = data.path ?: return null
            return if (data.scheme == "file" && path.startsWith(prefix)) GooglePhotoFetcher(File(path)) else null
        }
    }
}
