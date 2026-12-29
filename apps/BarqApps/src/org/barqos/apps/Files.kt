package org.barqos.apps

import android.content.Context
import android.net.Uri
import android.os.Process
import android.provider.DocumentsContract
import android.provider.OpenableColumns
import android.util.Log
import java.util.UUID
import org.barqos.apps.core.Names
import org.barqos.apps.core.Neighbors

/**
 * A file as the container sees it. The person's storage is the container's home, so a file in it has a path there already, and so has
 * one on a USB drive, where an installer finds the files beside it. One out of another app, or on a drive that the container does not
 * get, is copied into the storage first, through Android's storage provider: the system's own apps have no storage of their own.
 */
class Files(private val context: Context) {
    private val userId = Process.myUid() / 100_000
    private val resolver = context.contentResolver

    fun nameOf(uri: Uri): String = column(uri, OpenableColumns.DISPLAY_NAME) ?: uri.lastPathSegment.orEmpty().substringAfterLast('/')

    /** The first bytes of a file, none when it cannot be read. Blocks. */
    fun headOf(uri: Uri): ByteArray = runCatching { resolver.openInputStream(uri)?.use { it.readNBytes(64) } }.getOrNull() ?: ByteArray(0)

    /** Null when the file cannot be read. Blocks. */
    fun inContainer(uri: Uri, container: Container): String? =
        pathOf(uri)?.let { Names.inContainer(it, userId, container.home) }?.takeIf { it.startsWith("${container.home}/") || isThere(it, container) }
            ?: copy(uri, container.home)

    /** A drive may be one that the container does not get. */
    private fun isThere(path: String, container: Container): Boolean = runCatching {
        Containers.start(context, container.name)
        var isThere = false
        Containers.run(container.name, listOf("sh", "-c", "[ -r \"\$0\" ] && echo yes", path)) { if (it.trim() == "yes") isThere = true }
        isThere
    }.getOrDefault(false)

    /** A folder that the person chose; null when it is neither in their storage nor on a drive, which is all that the container sees. Blocks. */
    fun folderInContainer(tree: Uri, container: Container): String? {
        val id = runCatching { DocumentsContract.getTreeDocumentId(tree) }.getOrNull()?.takeIf { tree.authority == STORAGE } ?: return null
        val inside = id.substringAfter(':')
        return (if (id.startsWith("primary:")) "${container.home}/$inside" else Names.onDrive(id.substringBefore(':'), inside))?.trimEnd('/')
    }

    private fun pathOf(uri: Uri): String? {
        if (uri.scheme != "content") return null
        if (uri.authority != STORAGE) return column(uri, "_data")
        val id = runCatching { DocumentsContract.getDocumentId(uri) }.getOrNull() ?: return null
        val inside = id.substringAfter(':')
        return if (id.startsWith("primary:")) "/storage/emulated/$userId/$inside" else "/storage/${id.substringBefore(':')}/$inside"
    }

    private fun column(uri: Uri, name: String): String? = runCatching {
        resolver.query(uri, arrayOf(name), null, null, null)?.use { cursor -> if (cursor.moveToFirst()) cursor.getString(0) else null }
    }.getOrNull()

    private fun copy(uri: Uri, home: String): String? = runCatching {
        removeOldCopies()
        val folder = folder(".cache", "barq-apps", UUID.randomUUID().toString())
        val copy = copy(uri, folder, Names.safe(nameOf(uri)))
        copyNeighbors(uri, folder)
        "$home/${DocumentsContract.getDocumentId(copy).substringAfter(':')}"
    }.onFailure { Log.w("BarqApps", "copy: $it") }.getOrNull()

    private fun copy(uri: Uri, folder: Uri, name: String): Uri {
        val copy = requireNotNull(DocumentsContract.createDocument(resolver, folder, "application/octet-stream", name))
        resolver.openInputStream(uri)!!.use { input -> resolver.openOutputStream(copy)!!.use { input.copyTo(it) } }
        return copy
    }

    /** What an installer on a drive has beside it comes along: it is of no use without. */
    private fun copyNeighbors(uri: Uri, folder: Uri) {
        if (uri.authority != STORAGE || !nameOf(uri).lowercase().run { endsWith(".exe") || endsWith(".msi") }) return
        val id = DocumentsContract.getDocumentId(uri)
        // DRIVE:folder/setup.exe or DRIVE:setup.exe
        val parent = if ('/' in id) id.substringBeforeLast('/') else "${id.substringBefore(':')}:"
        val all = Neighbors.of(parent, INSTALLER_BYTES, INSTALLER_FILES, ::childrenOf) ?: return Unit.also { Log.i("BarqApps", "too much beside $id") }
        val folders = mutableMapOf("" to folder)
        for (entry in all) {
            if (entry.id == id) continue
            val into = folders.getValue(entry.path.substringBeforeLast('/', ""))
            val name = entry.path.substringAfterLast('/')
            if (entry.isFolder) folders[entry.path] = requireNotNull(DocumentsContract.createDocument(resolver, into, DocumentsContract.Document.MIME_TYPE_DIR, name))
            else copy(DocumentsContract.buildDocumentUri(STORAGE, entry.id), into, name)
        }
    }

    private fun childrenOf(id: String): List<Neighbors.Entry> {
        val columns = arrayOf(DocumentsContract.Document.COLUMN_DOCUMENT_ID, DocumentsContract.Document.COLUMN_DISPLAY_NAME, DocumentsContract.Document.COLUMN_MIME_TYPE,
            DocumentsContract.Document.COLUMN_SIZE)
        return resolver.query(DocumentsContract.buildChildDocumentsUri(STORAGE, id), columns, null, null, null)?.use { cursor ->
            buildList {
                while (cursor.moveToNext()) add(Neighbors.Entry(cursor.getString(0), cursor.getString(1), cursor.getString(2) == DocumentsContract.Document.MIME_TYPE_DIR, cursor.getLong(3)))
            }
        }.orEmpty()
    }

    /** A copy is for opening once: after a week it goes. */
    private fun removeOldCopies() {
        val columns = arrayOf(DocumentsContract.Document.COLUMN_DOCUMENT_ID, DocumentsContract.Document.COLUMN_LAST_MODIFIED)
        val oldest = System.currentTimeMillis() - KEPT_MS
        val old = runCatching {
            resolver.query(DocumentsContract.buildChildDocumentsUri(STORAGE, "primary:.cache/barq-apps"), columns, null, null, null)?.use { cursor ->
                buildList { while (cursor.moveToNext()) if (cursor.getLong(1) in 1 until oldest) add(cursor.getString(0)) }
            }
        }.getOrNull().orEmpty()
        old.forEach { id -> runCatching { DocumentsContract.deleteDocument(resolver, DocumentsContract.buildDocumentUri(STORAGE, id)) } }
    }

    /** Folders in the person's storage, made where they are missing. */
    private fun folder(vararg parts: String): Uri {
        var path = ""
        var folder = document(path)
        for (part in parts) {
            path = if (path.isEmpty()) part else "$path/$part"
            val next = document(path)
            folder = if (runCatching { resolver.getType(next) }.getOrNull() != null) next
            else requireNotNull(DocumentsContract.createDocument(resolver, folder, DocumentsContract.Document.MIME_TYPE_DIR, part))
        }
        return folder
    }

    private fun document(path: String) = DocumentsContract.buildDocumentUri(STORAGE, "primary:$path")

    private companion object {
        const val STORAGE = "com.android.externalstorage.documents"
        const val KEPT_MS = 7 * 24 * 3600 * 1000L
        /** More than this beside an installer is not its own: a drive with everything on it. */
        const val INSTALLER_BYTES = 6L shl 30
        const val INSTALLER_FILES = 5000
    }
}
