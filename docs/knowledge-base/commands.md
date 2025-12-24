# Commands

All commands are player-only and require the base permission `wallrun.command`.

## Core Commands
- `/wallrun` — Shows the command help.
- `/wallrun status` — Shows your current wallrun status and key settings.
- `/wallrun enable` (alias: `/wallrun on`) — Enables wallrun for you.
- `/wallrun disable` (alias: `/wallrun off`) — Disables wallrun for you.
- `/wallrun reload` — Reloads the configuration from disk.

## Configuration Commands
- `/wallrun config global get <path>` — Reads a global config value from `config.yml`.
- `/wallrun config global set <path> <value>` — Sets a global config value.
- `/wallrun config self get <path>` — Reads your effective value (override or global).
- `/wallrun config self set <path> <value>` — Sets your personal override (saved to `players.yml`).
- `/wallrun config self reset [<path>]` — Clears your overrides (all or one key).
- `/wallrun config player get <player> <path>` — Reads another player’s effective value.
- `/wallrun config player set <player> <path> <value>` — Sets another player’s override.
- `/wallrun config player reset <player> [<path>]` — Clears another player’s overrides.

## Stamina Display
- `/wallrun stamina <on|off|status>` — Enables/disables the stamina display for you.
  - Aliases: `on` = `enable`/`show`, `off` = `disable`/`hide`

## GUI and Setup
- `/wallrun gui [admin]` — Opens the GUI menu.
  - `admin` opens the admin menu (requires additional permissions).
- `/wallrun setup` — Opens the setup wizard for global config.

## Value Formats
When using `config ... set`:
- Numbers: plain numbers (e.g. `0.45`, `1200`).
- Booleans: `true` or `false`.
- Enums: use enum names (usually uppercase), e.g. `ENTITY_PLAYER_ATTACK_SWEEP`, `CLOUD`, `GREEN`.

## Examples
- `/wallrun config global set wallrun.speed 0.45`
- `/wallrun config self set wallrun.stamina_display bossbar`
- `/wallrun config player set Steve wallrun.max_duration_ms 3500`
