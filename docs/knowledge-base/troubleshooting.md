# Troubleshooting

## Wallrun does not activate
- Ensure the player has `wallrun.use`.
- Make sure wallrun is enabled for the player (`/wallrun enable`).
- Check if the player is sprint-jumping into the wall (timing can be strict).

## Wallrun ends too quickly
- Increase `wallrun.max_duration_ms` or disable stamina.
- Increase `wallrun.move_grace_ms` to allow brief input gaps.

## Wallrun never starts near walls
- Increase `wallrun.wall_check_distance`.
- Reduce `wallrun.forward_dot_threshold` to allow more forgiving angles.

## Sounds or particles do not play
- Verify `sounds.enabled` is true for sounds.
- Check that enum names are correct for Sound/Particle settings.

## GUI changes are not saved
- GUI changes write to global config or `players.yml` immediately.
- Make sure the server can write to the plugin data folder.

## Update notifications not showing
- Ensure `update_check.enabled` is true.
- Check `update_check.project_id` and channel settings.
- Only ops (or players with `wallrun.admin`) are notified.
