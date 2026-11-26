package com.perch.photos

import android.content.Context
import android.net.Uri
import android.provider.DocumentsContract
import android.provider.MediaStore
import android.content.ContentUris

data class Photo(val uri: String, val dateTaken: Long? = null, val place: String? = null, val album: String = "")

/** Photo sources implement this. Google Photos Ambient API will be a second implementation later. */
interface PhotoProvider { suspend fun list(): List<Photo> }

/** Default Pictures/Perch via MediaStore, or a picked SAF tree when [folderUri] is set. Blocking IO: call off the main thread. */
class LocalFolderProvider(private val context: Context, private val folderUri: String?) : PhotoProvider {
    override suspend fun list(): List<Photo> = if (folderUri == null) mediaStore() else tree(Uri.parse(folderUri))

    private fun mediaStore(): List<Photo> {
        val base = MediaStore.Images.Media.EXTERNAL_CONTENT_URI
        val out = ArrayList<Photo>()
        context.contentResolver.query(
            base,
            arrayOf(MediaStore.Images.Media._ID, MediaStore.Images.Media.DATE_TAKEN, MediaStore.Images.Media.DATE_ADDED),
            "${MediaStore.Images.Media.RELATIVE_PATH} LIKE ?",
            arrayOf("Pictures/Perch/%"),
            null,
        )?.use { c ->
            while (c.moveToNext()) {
                val taken = c.getLong(1).takeIf { it > 0 } ?: (c.getLong(2) * 1000).takeIf { it > 0 }
                out += Photo(ContentUris.withAppendedId(base, c.getLong(0)).toString(), taken, album = "Perch")
            }
        }
        return out
    }

    private fun tree(tree: Uri): List<Photo> {
        val album = DocumentsContract.getTreeDocumentId(tree).substringAfterLast(':').substringAfterLast('/').ifEmpty { "Photos" }
        val out = ArrayList<Photo>()
        fun walk(docId: String, depth: Int) {
            val dirs = ArrayList<String>()
            val children = DocumentsContract.buildChildDocumentsUriUsingTree(tree, docId)
            context.contentResolver.query(
                children,
                arrayOf(DocumentsContract.Document.COLUMN_DOCUMENT_ID, DocumentsContract.Document.COLUMN_MIME_TYPE, DocumentsContract.Document.COLUMN_LAST_MODIFIED),
                null, null, null,
            )?.use { c ->
                while (c.moveToNext()) {
                    val id = c.getString(0)
                    val mime = c.getString(1).orEmpty()
                    when {
                        mime == DocumentsContract.Document.MIME_TYPE_DIR -> dirs += id
                        mime.startsWith("image/") ->
                            out += Photo(DocumentsContract.buildDocumentUriUsingTree(tree, id).toString(), c.getLong(2).takeIf { it > 0 }, album = album)
                    }
                }
            }
            if (depth < MAX_DEPTH) dirs.forEach { walk(it, depth + 1) }
        }
        walk(DocumentsContract.getTreeDocumentId(tree), 0)
        return out
    }

    private companion object { const val MAX_DEPTH = 3 }
}
