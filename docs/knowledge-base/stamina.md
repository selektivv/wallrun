# Stamina System

Stamina limits how long a player can wallrun continuously. When stamina is enabled, a wallrun ends after `wallrun.max_duration_ms` and stamina is depleted until the player touches the ground.

## Key Settings
- `wallrun.stamina_enabled` — Enables stamina limiting.
- `wallrun.max_duration_ms` — Max continuous wallrun duration.
- `wallrun.stamina_display` — Where to show stamina: `title`, `bossbar`, or `none`.

## Display Customization
- Title:
  - `wallrun.stamina_title_format` — Supports `{percent}` and `{bar}`.
  - `wallrun.stamina_title.fade_in`, `.stay`, `.fade_out` — Timing in ticks.
- Bar styling:
  - `wallrun.stamina_bar.length`, `.filled`, `.empty`, `.open`, `.close`, `.bold`.
  - `wallrun.stamina_colors.*` — ChatColor values.
- Bossbar:
  - `wallrun.stamina_bossbar_format` — Supports `{percent}`.
  - `wallrun.stamina_bossbar.style` — BarStyle enum.
  - `wallrun.stamina_bossbar.colors.*` — BarColor enums.

## Player Control
Players can toggle their own stamina display without affecting others:
- `/wallrun stamina on`
- `/wallrun stamina off`
