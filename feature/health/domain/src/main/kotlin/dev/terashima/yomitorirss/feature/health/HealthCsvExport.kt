package dev.terashima.yomitorirss.feature.health

/** CSV representations of the existing health read model, without storing a second copy. */
enum class HealthCsvExport(val fileStem: String, val label: String) {
  DAILY_SUMMARY("daily_summary", "日別集計"),
  BODY_FAT("body_fat", "体脂肪率"),
  NUTRITION("nutrition", "栄養"),
  EXERCISE_SESSIONS("exercise_sessions", "運動セッション"),
  EXERCISE_SEGMENTS("exercise_segments", "運動内訳");

  fun encode(overview: HealthOverview): String = buildString {
    when (this@HealthCsvExport) {
      DAILY_SUMMARY -> {
        row("date", "steps", "active_calories_kcal", "exercise_minutes", "average_heart_rate_bpm", "sleep_minutes", "average_weight_kg")
        overview.dailySummaries.sortedBy { it.date }.forEach {
          row(it.date, it.steps, it.activeCaloriesKcal, it.exerciseMinutes, it.averageHeartRateBpm, it.sleepMinutes, it.averageWeightKg)
        }
      }
      BODY_FAT -> {
        row("time_utc", "body_fat_percent")
        overview.bodyFatMeasurements.sortedBy { it.time }.forEach { row(it.time, it.percentage) }
      }
      NUTRITION -> {
        row("date", "energy_kcal", "protein_g", "fat_g", "carbohydrate_g")
        overview.nutritionDailyIntakes.sortedBy { it.date }.forEach {
          row(it.date, it.energyKcal, it.proteinGrams, it.fatGrams, it.carbohydrateGrams)
        }
      }
      EXERCISE_SESSIONS -> {
        row("session_index", "start_time_utc", "end_time_utc", "exercise_name", "title", "notes", "active_calories_kcal", "average_heart_rate_bpm", "steps")
        overview.exerciseSessions.sortedBy { it.startTime }.forEachIndexed { index, session ->
          row(index + 1, session.startTime, session.endTime, session.exerciseName, session.title, session.notes, session.activeCaloriesKcal, session.averageHeartRateBpm, session.steps)
        }
      }
      EXERCISE_SEGMENTS -> {
        row("session_index", "session_start_time_utc", "session_end_time_utc", "segment_start_time_utc", "segment_end_time_utc", "exercise_name", "repetitions")
        overview.exerciseSessions.sortedBy { it.startTime }.forEachIndexed { index, session ->
          session.segments.sortedBy { it.startTime }.forEach {
            row(index + 1, session.startTime, session.endTime, it.startTime, it.endTime, it.exerciseName, it.repetitions)
          }
        }
      }
    }
  }
}

private fun StringBuilder.row(vararg values: Any?) {
  append(values.joinToString(",") { value ->
    // User/provider-controlled text must not become a spreadsheet formula.
    val raw = value?.toString().orEmpty()
    val safe = if (value is String && (
        raw.trimStart().firstOrNull() in listOf('=', '+', '-', '@', '＝', '＋', '－', '＠') ||
          raw.firstOrNull() in listOf('\t', '\r', '\n')
      )) "'$raw" else raw
    if (safe.any { it == ',' || it == '"' || it == '\r' || it == '\n' }) {
      "\"${safe.replace("\"", "\"\"")}\""
    } else {
      safe
    }
  })
  append("\r\n")
}
