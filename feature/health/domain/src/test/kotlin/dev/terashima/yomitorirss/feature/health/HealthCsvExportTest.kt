package dev.terashima.yomitorirss.feature.health

import java.time.Instant
import java.time.LocalDate
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class HealthCsvExportTest {
  @Test
  fun emptyDataRetainsHeader() {
    HealthCsvExport.entries.forEach { type ->
      val csv = type.encode(HealthOverview())
      assertEquals(1, csv.removeSuffix("\r\n").lines().size)
      assertTrue(csv.endsWith("\r\n"))
    }
  }

  @Test
  fun dailySummariesAreSortedAndPreserveMissingValues() {
    val csv = HealthCsvExport.DAILY_SUMMARY.encode(
      HealthOverview(
        dailySummaries = listOf(
          DailyHealthSummary(LocalDate.parse("2026-01-02"), steps = 0),
          DailyHealthSummary(LocalDate.parse("2026-01-01"), averageWeightKg = 70.5),
        ),
      ),
    )
    assertEquals(
      "date,steps,active_calories_kcal,exercise_minutes,average_heart_rate_bpm,sleep_minutes,average_weight_kg\r\n" +
        "2026-01-01,,,,,,70.5\r\n2026-01-02,0,,,,,\r\n",
      csv,
    )
  }

  @Test
  fun textIsEscapedAndNotInterpretedAsFormula() {
    val start = Instant.parse("2026-01-01T01:00:00Z")
    val end = start.plusSeconds(60)
    val overview = HealthOverview(
      exerciseSessions = listOf(
        HealthExerciseSessionSummary(
          startTime = start,
          endTime = end,
          exerciseName = "種目",
          title = "=1+1",
          notes = "a,b\"c\nd",
          segments = listOf(HealthExerciseSegmentSummary(start, end, "種目", 3)),
        ),
      ),
    )
    val sessions = HealthCsvExport.EXERCISE_SESSIONS.encode(overview)
    assertTrue(sessions.contains("1,$start,$end,種目,'=1+1,\"a,b\"\"c\nd\",,,\r\n"))
    val segments = HealthCsvExport.EXERCISE_SEGMENTS.encode(overview)
    assertTrue(segments.contains("1,$start,$end,$start,$end,種目,3\r\n"))
  }

  @Test
  fun measurementsAndNutritionKeepUnitsAndValues() {
    val time = Instant.parse("2026-01-01T01:00:00Z")
    val date = LocalDate.parse("2026-01-01")
    val overview = HealthOverview(
      bodyFatMeasurements = listOf(BodyFatMeasurement(time, 20.5)),
      nutritionDailyIntakes = listOf(DailyNutritionIntake(date, 123.0, 4.0, 5.0, 6.0)),
    )
    assertEquals("time_utc,body_fat_percent\r\n$time,20.5\r\n", HealthCsvExport.BODY_FAT.encode(overview))
    assertEquals(
      "date,energy_kcal,protein_g,fat_g,carbohydrate_g\r\n$date,123.0,4.0,5.0,6.0\r\n",
      HealthCsvExport.NUTRITION.encode(overview),
    )
  }
}
