package dev.terashima.yomitorirss.feature.health.data

import android.content.ContentResolver
import android.net.Uri
import android.provider.DocumentsContract
import dev.terashima.yomitorirss.feature.health.HealthCsvExport

/** Fixed names in a dedicated user-selected folder; never append or create dated files. */
internal class HealthExportFolder(private val resolver: ContentResolver) {
  fun checkPermission(folder: Uri) {
    require(folder.scheme == "content" && DocumentsContract.isTreeUri(folder))
    check(resolver.persistedUriPermissions.any { it.uri == folder && it.isReadPermission && it.isWritePermission })
  }

  fun displayName(folder: Uri): String {
    val parent = parentUri(folder)
    return resolver.query(parent, arrayOf(DocumentsContract.Document.COLUMN_DISPLAY_NAME), null, null, null)
      ?.use { if (it.moveToFirst()) it.getString(0) else null }
      ?: error("Folder unavailable")
  }

  fun write(folder: Uri, type: HealthCsvExport, csv: String) {
    checkPermission(folder)
    val name = "${type.fileStem}.csv"
    val parent = parentUri(folder)
    val children = DocumentsContract.buildChildDocumentsUriUsingTree(folder, DocumentsContract.getTreeDocumentId(folder))
    val matches = resolver.query(
      children,
      arrayOf(DocumentsContract.Document.COLUMN_DOCUMENT_ID, DocumentsContract.Document.COLUMN_DISPLAY_NAME, DocumentsContract.Document.COLUMN_MIME_TYPE),
      null, null, null,
    )?.use { cursor ->
      buildList {
        while (cursor.moveToNext()) {
          if (cursor.getString(1) == name) {
            check(cursor.getString(2) != DocumentsContract.Document.MIME_TYPE_DIR)
            add(DocumentsContract.buildDocumentUriUsingTree(folder, cursor.getString(0)))
          }
        }
      }
    } ?: error("Cannot list export folder")
    val uri = resolveFixedExportDocument(matches) {
      DocumentsContract.createDocument(resolver, parent, "text/csv", name)
        ?: error("Cannot create export file")
    }
    // Do not keep creating files if the provider silently changes the requested name.
    val actualName = resolver.query(uri, arrayOf(DocumentsContract.Document.COLUMN_DISPLAY_NAME), null, null, null)
      ?.use { if (it.moveToFirst()) it.getString(0) else null }
    if (actualName != name) {
      if (matches.isEmpty()) runCatching { DocumentsContract.deleteDocument(resolver, uri) }
      error("Unexpected export filename")
    }
    resolver.openOutputStream(uri, "wt")?.bufferedWriter(Charsets.UTF_8)?.use { it.write(csv) }
      ?: error("Cannot write export file")
    val verified = resolver.openInputStream(uri)?.bufferedReader(Charsets.UTF_8)?.use { it.readText() }
    check(verified == csv) { "Export verification failed" }
  }

  private fun parentUri(folder: Uri): Uri =
    DocumentsContract.buildDocumentUriUsingTree(folder, DocumentsContract.getTreeDocumentId(folder))
}

internal fun <T> resolveFixedExportDocument(matches: List<T>, create: () -> T): T {
  check(matches.size <= 1) { "Duplicate export filename" }
  return matches.singleOrNull() ?: create()
}
