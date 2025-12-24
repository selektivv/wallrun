# Sounds and Particles

Wallrun supports optional sound and particle effects to improve feedback.

## Sounds
Master toggle:
- `sounds.enabled`

Per-sound settings:
- `sounds.wallrun_start.name` / `.volume` / `.pitch`
- `sounds.wallrun_jump_main.name` / `.volume` / `.pitch`
- `sounds.wallrun_jump_accent.name` / `.volume` / `.pitch`

Sound names must match Bukkit `Sound` enum values.

## Particles
- `particles.wallrun_jump.type` — Particle enum value.
- `particles.wallrun_jump.count` — Number of particles.
- `particles.wallrun_jump.offset_x/y/z` — Spread offsets.
- `particles.wallrun_jump.speed` — Particle speed.

Particle names must match Bukkit `Particle` enum values.
