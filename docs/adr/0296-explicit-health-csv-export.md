# ADR-0296: Allow periodic health CSV export to a user-selected folder

- Status: Accepted
- Date: 2026-12-03
- Amended: 2026-12-04
- Refines: [ADR-0127](0127-health-connect-read-only.md)

## Context

Users need portable, continuously refreshed analysis data from the existing health read model without accumulating files. ADR-0127 prohibits implicit external transfer, database copies and background access. A separate spreadsheet API or manual-only document creation would introduce unnecessary integrations or repeated user actions.

## Decision

- Health owns the five CSV projections of its current read model. The sole export capability is explicitly enabled periodic CSV export; no separate spreadsheet API or one-off export.
- The user chooses a dedicated destination through the system document tree picker and a start date through the health period selection. Explain that existing same-name documents are replaced, the contents may include notes, and the selected provider may transfer health data off-device.
- Check platform feature support and request the additional history and background-read permissions only from the export setup action. Require all read permissions and a persisted read/write tree grant for the configured folder.
- Keep device-local configuration and status in a Health-owned preference file excluded from backup and device transfer. No new database or health data cache.
- Use a single unique periodic WorkManager request with a connected-network constraint, approximately every 24 hours. Composition injects a Health-owned service into its WorkerFactory; app startup reconciles the configuration and schedule. Disable cancels the work and clears configuration. Serialized configuration and export prevent concurrent writes through this runtime.
- Each run re-reads the configured start date through the current time and prepares all projections before starting writes. This preserves the configured history window and reflects upstream corrections/deletions without maintaining another source of truth. Large histories may increase work duration.
- For each type, look up its fixed filename in the selected folder, refuse ambiguous names, create only when absent, and replace the contents of the same document when present. Persist its resolved identity before writing; subsequent runs must not create a new document when the remembered identity becomes unavailable or conflicts with the listing. Explicit reconfiguration resets the identity mapping. Verify the resulting contents by reading them back. Never create per-run dated files or append rows. No automatic deletion of previously exported files on disable.
- Recheck permissions before writes; report failures without sensitive details. A read failure never modifies existing outputs. Arbitrary document providers do not guarantee atomic replacement across multiple files or preservation of an individual file on write failure. A subsequent run repairs partial results from the source.
- Retain UTF-8, explicit units and UTC timestamps, blank missing values, and prevention of spreadsheet formula interpretation. Session indices identify a session within one export run, not a durable identifier.
- Do not pass health data to Backup, Workout, or AI. The existing read-only access to the health platform and Workout ownership remain unchanged.

## Consequences

The feature reuses existing aggregate and deduplication semantics. Raw individual measurements absent from the read model remain out of scope. Changing the start date can intentionally remove earlier rows from the fixed files. Full history re-read requires the history capability even for initially recent dates; if permission or capability is lost, stop writing until restored. Schedule time is approximate rather than an exact local clock time. Provider support for document tree access and in-place replacement requires real-device verification. No database migration is required; removing the feature requires canceling its periodic work and clearing device-local settings, not migrating health data.

## Verification

- Unit tests for CSV schema, null values, timestamps, escaping, and session association.
- Test configuration, cancellation, fixed-name reuse, and refusal of ambiguous matches.
- Validate authorization and file uniqueness with the formal models and architecture checks.
- Verify the actual document provider, background permission revocation, retry, disable, and repeated overwrite on a device before claiming end-to-end compatibility.
- Review for accidental inclusion of real health data or destinations.
