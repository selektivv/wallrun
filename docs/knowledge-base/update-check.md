# Update Check

Wallrun can check Modrinth for new versions.

## Settings
- `update_check.enabled` — Master switch.
- `update_check.notify_ops_on_join` — Notify ops when they join.
- `update_check.notify_on_startup` — Log update info at server start.
- `update_check.channel` — `release`, `beta`, or `alpha`.
- `update_check.project_id` — Modrinth project id.
- `update_check.interval_minutes` — Minimum time between checks.
- `update_check.timeout_ms` — HTTP timeout.

## Notifications
If enabled, ops receive a chat message with the latest version and a download URL.
