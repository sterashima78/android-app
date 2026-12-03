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

  fun write(folder: Uri, type: HealthCsvExport, csv: String, rememberedUri: Uri?, remember: (Uri) -> Unit) {
    checkPermission(folder)
    val name = "${type.fileStem}.csv"
    val parent = parentUri(folder)
    val children = DocumentsContract.buildChildDocumentsUriUsingTree(folder, DocumentsContract.getTreeDocumentId(folder))
    val matches = resolver.query(
      children,
      arrayOf(DocumentsContract.Document.COLUMN_DOCUMENT_ID, DocumentsContract.Document.COLUMN_DISPLAY_NAME, DocumentsContract.Document.COLUMN_MIME_TYPE),
      null, null, null,
    )?.use { cursor ->
      buildList<Uri> {
        while (cursor.moveToNext()) {
          if (cursor.getString(1) == name) {
            check(cursor.getString(2) != DocumentsContract.Document.MIME_TYPE_DIR)
            add(DocumentsContract.buildDocumentUriUsingTree(folder, cursor.getString(0)))
          }
        }
      }
    } ?: error("Cannot list export folder")
    // Once selected, the document identity survives process restarts and delayed listings.
    val remembered = rememberedUri?.let { DocumentsContract.buildDocumentUriUsingTree(folder, DocumentsContract.getDocumentId(it)) }
    val uri = resolveFixedExportDocument(matches, remembered) {
      DocumentsContract.createDocument(resolver, parent, "text/csv", name)
        ?.let { DocumentsContract.buildDocumentUriUsingTree(folder, DocumentsContract.getDocumentId(it)) }
        ?: error("Cannot create export file")
    }
    remember(uri)
    // Do not keep creating files if the provider silently changes the requested name.
    val actualName = resolver.query(uri, arrayOf(DocumentsContract.Document.COLUMN_DISPLAY_NAME), null, null, null)
      ?.use { if (it.moveToFirst()) it.getString(0) else null }
    if (actualName != name) {
      if (matches.isEmpty() && rememberedUri == null) runCatching { DocumentsContract.deleteDocument(resolver, uri) }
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

internal fun <T : Any> resolveFixedExportDocument(matches: List<T>, remembered: T? = null, create: () -> T): T {
  check(matches.size <= 1) { "Duplicate export filename" }
  if (remembered != null) {
    check(matches.isEmpty() || matches.single() == remembered) { "Export document identity changed" }
    return remembered
  }
  return matches.singleOrNull() ?: create()
}
