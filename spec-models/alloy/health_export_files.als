// Natural-language specifications:
// - docs/spec/08-task-calendar-workout-health.md
//
// Covers:
// - HEALTH-EXPORT-001@sha256:451a69b8758895c760dfeebc113316b6639269071f7e01d6d0b0be6773c806bc -> UniqueManagedFilePerType
// - HEALTH-EXPORT-001@sha256:451a69b8758895c760dfeebc113316b6639269071f7e01d6d0b0be6773c806bc -> OnlyConfiguredFolderIsWritten
//
// Model managed outputs, not unrelated or conflicting files already in a folder.

module health_export_files

abstract sig ExportType {}
one sig Daily, BodyFat, Nutrition, Sessions, Segments extends ExportType {}
sig Folder {}
one sig Configuration { destination: lone Folder }
sig ManagedFile { parent: one Folder, kind: one ExportType }
sig Write { target: one ManagedFile }

fact FixedDestination {
  all disj a, b: ManagedFile | a.parent != b.parent or a.kind != b.kind
  all w: Write | w.target.parent in Configuration.destination
}

assert UniqueManagedFilePerType {
  all f: Folder, t: ExportType | lone { m: ManagedFile | m.parent = f and m.kind = t }
}

assert OnlyConfiguredFolderIsWritten {
  all w: Write | w.target.parent in Configuration.destination
}

check UniqueManagedFilePerType for 6 expect 0
check OnlyConfiguredFolderIsWritten for 6 expect 0
run RepresentativeExport {
  some Configuration.destination
  all t: ExportType | some m: ManagedFile | m.kind = t and m.parent in Configuration.destination
  some Write
} for 6 expect 1
