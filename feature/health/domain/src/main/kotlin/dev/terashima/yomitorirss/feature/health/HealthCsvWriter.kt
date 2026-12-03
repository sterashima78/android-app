package dev.terashima.yomitorirss.feature.health

/** Explicit export to a document selected by the user. */
fun interface HealthCsvWriter {
  suspend fun write(documentUri: String, csv: String)
}
