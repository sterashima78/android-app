package dev.terashima.yomitorirss.feature.health.data

import android.content.Context
import android.net.Uri
import dev.terashima.yomitorirss.feature.health.HealthCsvWriter
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

class HealthCsvDocumentWriter(context: Context) : HealthCsvWriter {
  private val resolver = context.applicationContext.contentResolver

  override suspend fun write(documentUri: String, csv: String) = withContext(Dispatchers.IO) {
    val uri = Uri.parse(documentUri)
    require(uri.scheme == "content")
    val stream = resolver.openOutputStream(uri, "wt")
      ?: error("Cannot open selected document")
    stream.bufferedWriter(Charsets.UTF_8).use { it.write(csv) }
  }
}
