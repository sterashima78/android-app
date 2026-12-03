// Natural-language specifications:
// - docs/spec/08-task-calendar-workout-health.md
//
// Covers:
// - WORKOUT-HEALTH-BOUNDARY-001@sha256:dcef8ee89badc30a1792ab4b6cdf2c8a2b9026dd06b6603dcbbb67eeb4f7d630 -> HealthReadNeverFeedsWorkoutOrAi
// - WORKOUT-HEALTH-BOUNDARY-001@sha256:dcef8ee89badc30a1792ab4b6cdf2c8a2b9026dd06b6603dcbbb67eeb4f7d630 -> OnlyCompletedWorkoutMayWriteHealthData
// - WORKOUT-HEALTH-BOUNDARY-001@sha256:dcef8ee89badc30a1792ab4b6cdf2c8a2b9026dd06b6603dcbbb67eeb4f7d630 -> NoDerivedWorkoutMetricWrite
// - HEALTH-READ-OWNERSHIP-001@sha256:ed1bb79b09c1ea52da84ad4cf8ab33f1308df4317a78fa5fca269320ddd62f29 -> HealthReadOnlyReachesAllowedDestinations
// - HEALTH-READ-OWNERSHIP-001@sha256:ed1bb79b09c1ea52da84ad4cf8ab33f1308df4317a78fa5fca269320ddd62f29 -> HealthReadNeverPersistsInAppDatabase
// - HEALTH-READ-OWNERSHIP-001@sha256:ed1bb79b09c1ea52da84ad4cf8ab33f1308df4317a78fa5fca269320ddd62f29 -> OnlyCompletedWorkoutMayWriteHealthData
//
// Scope:
// This model represents ownership and allowed data-flow relations, not platform
// permission checks or record mapping. Health read values are abstract atoms;
// external document export is distinct from writing to the health platform;
// only completed app-owned Workout may write to the health platform.
// Runtime availability, permission gating, and concrete record conversion remain
// covered by implementation tests.

module workout_health_data_boundary

abstract sig Destination {}
one sig HealthReadModel, AppDatabase, WorkoutState, AiInput, UserSelectedDocument extends Destination {}

sig HealthReadDatum {
  flowsTo: set Destination
}

// Abstract per-datum authorization from explicitly enabled and permitted periodic export.
sig ExplicitExportAuthorization in HealthReadDatum {}

abstract sig HealthWriteSource {}
one sig CompletedWorkout, DerivedWorkoutMetric, ImportedHealthRead extends HealthWriteSource {}

sig HealthWrite {
  source: one HealthWriteSource
}

fact HealthReadBoundary {
  all datum: HealthReadDatum |
    {
      HealthReadModel in datum.flowsTo
      datum.flowsTo in HealthReadModel + UserSelectedDocument
      (UserSelectedDocument in datum.flowsTo) iff (datum in ExplicitExportAuthorization)
    }
}

fact WorkoutWriteBoundary {
  all write: HealthWrite |
    write.source = CompletedWorkout
}

assert HealthReadOnlyReachesAllowedDestinations {
  all datum: HealthReadDatum |
    {
      HealthReadModel in datum.flowsTo
      datum.flowsTo in HealthReadModel + UserSelectedDocument
      (UserSelectedDocument in datum.flowsTo) iff (datum in ExplicitExportAuthorization)
    }
}

assert HealthReadNeverPersistsInAppDatabase {
  no datum: HealthReadDatum |
    AppDatabase in datum.flowsTo
}

assert HealthReadNeverFeedsWorkoutOrAi {
  no datum: HealthReadDatum |
    some datum.flowsTo & (WorkoutState + AiInput)
}

assert OnlyCompletedWorkoutMayWriteHealthData {
  all write: HealthWrite |
    write.source = CompletedWorkout
}

assert NoDerivedWorkoutMetricWrite {
  no write: HealthWrite |
    write.source = DerivedWorkoutMetric
}

check HealthReadOnlyReachesAllowedDestinations for 8 expect 0
check HealthReadNeverPersistsInAppDatabase for 8 expect 0
check HealthReadNeverFeedsWorkoutOrAi for 8 expect 0
check OnlyCompletedWorkoutMayWriteHealthData for 8 expect 0
check NoDerivedWorkoutMetricWrite for 8 expect 0

run RepresentativeBoundary {
  some HealthReadDatum
  some HealthWrite
  some ExplicitExportAuthorization
  some HealthReadDatum - ExplicitExportAuthorization
} for 8 expect 1
