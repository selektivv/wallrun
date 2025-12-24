# Permissions

Permissions default to `op` as defined in `plugin.yml`.

## Base Permissions
- `wallrun.use` — Allows the player to wallrun (movement ability).
- `wallrun.command` — Allows the player to use `/wallrun` commands.
- `wallrun.toggle.on` — Allows `/wallrun enable`.
- `wallrun.toggle.off` — Allows `/wallrun disable`.
- `wallrun.reload` — Allows `/wallrun reload`.
- `wallrun.config.player` — Allows editing other players’ overrides.
- `wallrun.config.*` — Grants all config permissions.
- `wallrun.admin` — Grants all Wallrun permissions (includes `wallrun.config.*`).

## Config Permissions
Each config path is protected by `wallrun.config.<path>`.
Examples:
- `wallrun.config.wallrun.speed`
- `wallrun.config.wallrun.jump_boost_y`
- `wallrun.config.sounds.wallrun_start.name`
- `wallrun.config.update_check.enabled`

## GUI Access
- Player GUI: requires only `wallrun.command`.
- Admin GUI: any `wallrun.config.<path>`, or `wallrun.config.*`, or `wallrun.config.player`, or `wallrun.reload`.

## Setup Wizard
`/wallrun setup` is intended for operators. It requires:
- `wallrun.command`, and
- Operator status or `wallrun.admin` or `wallrun.reload`.
