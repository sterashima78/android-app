# ADR-0296: Allow explicit health read model CSV export

- Status: Accepted
- Date: 2026-12-03
- Refines: [ADR-0127](0127-health-connect-read-only.md)

## Context

Users need portable analysis data from the existing health read model. ADR-0127 prohibits implicit external data transfer, database copies and background access.

## Decision

- Health owns CSV projections of daily summaries, body fat, nutrition, exercise sessions and exercise segments.
- A foreground user action selects a projection and a document via the Android document picker. The destination may be local or remote. The UI explains that health data is written to the selected destination and that exercise session exports include notes.
- Re-read the selected period and recheck read permissions before writing. The domain owns CSV encoding; a Health data adapter implements document writes behind a domain port. Composition injects the adapter into the Health view model.
- Use UTF-8 and explicit units and timestamps; represent unavailable values as empty cells; prevent spreadsheet formula interpretation of untrusted text.
- No persistent destination, raw health database, backup integration, AI integration, new network client, new health permission or scheduled work in this phase.
- The output is not a new source of truth. The existing read-only access to the external health platform and Workout ownership remain unchanged.
- Cancellation before writing does not send health data. A provider may create an empty or partial document if the write fails; manual export reports failure and can be retried. No guarantee of atomic writes across arbitrary document providers.
- A subsequent automatic export or dedicated spreadsheet integration needs an independently verified permission, scheduling, retry and destination lifecycle.

## Consequences

The feature reuses existing read model semantics, including aggregated heart rate, weight and sleep values. Raw individual records not present in the read model are out of scope. No database migration is required. Removing the feature does not require migrating local health data; documents already exported remain under user control.

## Verification

- Unit tests for stable columns, empty data, null values, timestamps, text escaping, formula prevention and session/segment association.
- View model tests for explicit selection, cancellation, revoked permissions and read/write failure.
- Validate the formal health data boundary and architecture checks.
- Verify document picker and write behavior against local and remote providers on a device before claiming provider compatibility.
- Review for accidental inclusion of real health data or destinations.
