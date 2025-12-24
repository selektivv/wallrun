# Configuration

Global configuration lives in `src/main/resources/config.yml` (runtime copy in the plugin data folder). Player overrides are stored in `players.yml`.

## Core Movement
- `wallrun.speed` — Horizontal speed while wallrunning.
- `wallrun.push` — Push amount away from the wall while wallrunning.
- `wallrun.wall_check_distance` — How far to check for a wall beside the player.
- `wallrun.move_threshold_sq` — Minimum movement length to consider as moving.
- `wallrun.dir_threshold_sq` — Minimum direction length required for normalization.
- `wallrun.forward_dot_threshold` — Dot threshold to treat movement as forward.

## Timing
- `wallrun.sprint_jump_window_ms` — Time window after sprint jump to start wallrun.
- `wallrun.move_grace_ms` — Grace period after stopping forward input.
- `wallrun.wallrun_jump_cooldown_ms` — Cooldown after walljump before wallrun resumes.
- `wallrun.max_duration_ms` — Maximum continuous wallrun duration (stamina).
- `wallrun.fall_damage_grace_ms` — Time after wallrun where fall damage is cancelled.

## Stamina
- `wallrun.stamina_enabled` — Enables stamina limiting.
- `wallrun.stamina_display` — Display mode: `title`, `bossbar`, or `none`.
- `wallrun.stamina_title_format` — Title format with `{percent}` and `{bar}`.
- `wallrun.stamina_bossbar_format` — Bossbar format with `{percent}`.
- `wallrun.stamina_title.fade_in` / `stay` / `fade_out` — Title timing (ticks).
- `wallrun.stamina_bar.*` — Character bar styling (length, filled, empty, open, close, bold).
- `wallrun.stamina_colors.*` — ChatColor settings for title display.
- `wallrun.stamina_bossbar.*` — Bossbar style and colors.

## Walljump
- `wallrun.jump_boost_y` — Upward boost on walljump.
- `wallrun.wallrun_jump_push` — Horizontal push on walljump.

## Re-grab Prevention
- `wallrun.regrab_radius` — Radius where re-grabbing the same wall is blocked.
- `wallrun.same_wall_dot` — Dot threshold to decide if two walls are the same.

## Sounds
- `sounds.enabled` — Master switch for wallrun sounds.
- `sounds.wallrun_start.*` — Sound name, volume, pitch for wallrun start.
- `sounds.wallrun_jump_main.*` — Sound name, volume, pitch for the main walljump sound.
- `sounds.wallrun_jump_accent.*` — Sound name, volume, pitch for the accent walljump sound.

## Particles
- `particles.wallrun_jump.type` — Particle enum name.
- `particles.wallrun_jump.count` — Particle count.
- `particles.wallrun_jump.offset_x/y/z` — Spawn spread offsets.
- `particles.wallrun_jump.speed` — Particle speed.

## Update Check
- `update_check.enabled` — Enables Modrinth update checks.
- `update_check.notify_ops_on_join` — Notify ops when they join.
- `update_check.notify_on_startup` — Log update info at server start.
- `update_check.channel` — Channel: `release`, `beta`, or `alpha`.
- `update_check.project_id` — Modrinth project id.
- `update_check.interval_minutes` — Minimum time between checks.
- `update_check.timeout_ms` — HTTP timeout for update checks.

## Player Overrides
Per-player overrides are stored in `players.yml`:
- Overrides apply only to that player.
- Reset per player via `/wallrun config self reset` or `/wallrun config player reset`.
- If a per-player override matches the global value, the override is removed.
