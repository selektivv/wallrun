package de.selektivv.wallrun.core;

public final class WallrunState {
    public long lastSprintJumpMs;
    public long lastForwardMoveMs;
    public long lastWallrunMs;
    public long lastWallrunJumpMs;
    public long lastWallrunStartMs;
    public boolean activeWallrun;
    public boolean flightEnabledByPlugin;
    public Vec3 currentWallNormal;
    public Vec3 lastJumpPosition;
    public Vec3 lastJumpWallNormal;
    public boolean staminaExhausted;
    public double staminaRemaining = 1.0D;
}
