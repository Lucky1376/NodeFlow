package com.nodeflow.vpn

import android.content.Context
import android.database.MatrixCursor
import android.net.Uri
import android.os.CancellationSignal
import android.os.Handler
import android.os.Looper
import android.os.ParcelFileDescriptor
import android.os.SystemClock
import android.provider.DocumentsContract
import android.provider.DocumentsContract.Document
import android.provider.DocumentsContract.Root
import android.provider.DocumentsProvider
import com.nodeflow.vpn.data.Node
import com.nodeflow.vpn.data.Profile
import com.nodeflow.vpn.data.export
import com.nodeflow.vpn.data.newToken
import java.io.FileNotFoundException
import java.io.IOException
import kotlin.concurrent.thread

private const val ROOT = "selected"
private const val LIFETIME = 5 * 60_000L
internal const val CONFIG_MIME = "application/octet-stream"

// Only the explicitly selected profile is reachable, and no plaintext file is written.
class ProfileDocuments : DocumentsProvider() {
    private class Selection(val name: String, val bytes: ByteArray, val browsable: Boolean) {
        val id = newToken()
        val expires = SystemClock.elapsedRealtime() + LIFETIME
    }

    companion object {
        @Volatile private var selection: Selection? = null
        private val active get() = selection?.takeIf { it.expires > SystemClock.elapsedRealtime() }

        fun offer(context: Context, profile: Profile, node: Node, browsable: Boolean): Uri {
            val app = context.applicationContext
            val doc = Selection(profile.filename, profile.export(node).toByteArray(), browsable)
            val authority = "${app.packageName}.profiles"
            selection = doc
            app.contentResolver.notifyChange(DocumentsContract.buildRootsUri(authority), null)
            Handler(Looper.getMainLooper()).postDelayed({
                if (selection === doc) clear(app)
            }, LIFETIME)
            return DocumentsContract.buildDocumentUri(authority, doc.id)
        }

        fun clear(context: Context) {
            if (selection == null) return
            selection = null
            context.contentResolver.notifyChange(DocumentsContract.buildRootsUri("${context.packageName}.profiles"), null)
        }
    }

    override fun onCreate() = true

    override fun queryRoots(projection: Array<out String>?) = MatrixCursor(projection ?: arrayOf(
        Root.COLUMN_ROOT_ID, Root.COLUMN_DOCUMENT_ID, Root.COLUMN_TITLE, Root.COLUMN_FLAGS,
        Root.COLUMN_ICON, Root.COLUMN_MIME_TYPES,
    )).apply {
        if (active?.browsable == true) newRow()
            .add(Root.COLUMN_ROOT_ID, ROOT).add(Root.COLUMN_DOCUMENT_ID, ROOT)
            .add(Root.COLUMN_TITLE, "NodeFlow").add(Root.COLUMN_ICON, R.mipmap.ic_launcher)
            .add(Root.COLUMN_FLAGS, Root.FLAG_LOCAL_ONLY).add(Root.COLUMN_MIME_TYPES, CONFIG_MIME)
    }

    private fun documents(projection: Array<out String>?) = MatrixCursor(projection ?: arrayOf(
        Document.COLUMN_DOCUMENT_ID, Document.COLUMN_DISPLAY_NAME, Document.COLUMN_MIME_TYPE,
        Document.COLUMN_SIZE, Document.COLUMN_FLAGS, Document.COLUMN_LAST_MODIFIED,
    ))

    private fun MatrixCursor.file(doc: Selection) {
        newRow().add(Document.COLUMN_DOCUMENT_ID, doc.id).add(Document.COLUMN_DISPLAY_NAME, doc.name)
            .add(Document.COLUMN_MIME_TYPE, CONFIG_MIME).add(Document.COLUMN_SIZE, doc.bytes.size)
            .add(Document.COLUMN_FLAGS, 0)
    }

    override fun queryDocument(documentId: String, projection: Array<out String>?) = documents(projection).apply {
        val doc = active ?: throw FileNotFoundException()
        when {
            documentId == doc.id -> file(doc)
            documentId == ROOT && doc.browsable -> newRow().add(Document.COLUMN_DOCUMENT_ID, ROOT)
                .add(Document.COLUMN_DISPLAY_NAME, "NodeFlow").add(Document.COLUMN_MIME_TYPE, Document.MIME_TYPE_DIR)
                .add(Document.COLUMN_FLAGS, 0)
            else -> throw FileNotFoundException()
        }
    }

    override fun queryChildDocuments(parentDocumentId: String, projection: Array<out String>?, sortOrder: String?) =
        documents(projection).apply {
            if (parentDocumentId == ROOT) active?.takeIf { it.browsable }?.let { file(it) }
        }

    override fun isChildDocument(parentDocumentId: String, documentId: String) =
        parentDocumentId == ROOT && active?.let { it.browsable && it.id == documentId } == true

    override fun openDocument(documentId: String, mode: String, signal: CancellationSignal?): ParcelFileDescriptor {
        val doc = active?.takeIf { it.id == documentId && mode == "r" } ?: throw FileNotFoundException()
        signal?.throwIfCanceled()
        val pipe = ParcelFileDescriptor.createPipe()
        thread {
            try {
                ParcelFileDescriptor.AutoCloseOutputStream(pipe[1]).use { it.write(doc.bytes) }
            } catch (_: IOException) {
                // The recipient may cancel the import.
            }
        }
        return pipe[0]
    }
}
