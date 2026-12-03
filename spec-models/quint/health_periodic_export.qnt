// Natural-language specifications:
// - docs/spec/08-task-calendar-workout-health.md
//
// Covers:
// - HEALTH-EXPORT-001@sha256:451a69b8758895c760dfeebc113316b6639269071f7e01d6d0b0be6773c806bc -> scheduleRequiresConfiguration
// - HEALTH-EXPORT-001@sha256:451a69b8758895c760dfeebc113316b6639269071f7e01d6d0b0be6773c806bc -> outputRequiresAuthorization
//
// Abstract configuration and permission state; one tick models one output attempt.
// Disabling and writing are serialized. Scheduling reconciliation is abstracted.

module health_periodic_export {
  var exportEnabled: bool
  var configured: bool
  var permissions: bool
  var scheduled: bool
  var wrote: bool

  action init = all {
    exportEnabled' = false,
    configured' = false,
    permissions' = false,
    scheduled' = false,
    wrote' = false,
  }

  action grant = all {
    exportEnabled' = exportEnabled,
    configured' = configured,
    permissions' = true,
    scheduled' = scheduled,
    wrote' = false,
  }

  action revoke = all {
    exportEnabled' = exportEnabled,
    configured' = configured,
    permissions' = false,
    scheduled' = scheduled,
    wrote' = false,
  }

  action configure = all {
    permissions,
    exportEnabled' = true,
    configured' = true,
    permissions' = permissions,
    scheduled' = true,
    wrote' = false,
  }

  action disable = all {
    exportEnabled' = false,
    configured' = false,
    permissions' = permissions,
    scheduled' = false,
    wrote' = false,
  }

  action tick = all {
    exportEnabled' = exportEnabled,
    configured' = configured,
    permissions' = permissions,
    scheduled' = scheduled,
    wrote' = (exportEnabled and configured and permissions and scheduled),
  }

  action step = any { grant, revoke, configure, disable, tick }
  val scheduleRequiresConfiguration = scheduled implies (exportEnabled and configured)
  val outputRequiresAuthorization = wrote implies (exportEnabled and configured and permissions and scheduled)
  val safety = scheduleRequiresConfiguration and outputRequiresAuthorization
}
