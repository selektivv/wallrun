package de.selektivv.wallrun.core;

public final class WallrunConfig {
    public double moveThresholdSq = 0.0004D;
    public double dirThresholdSq = 0.001D;
    public double forwardDotThreshold = 0.3D;
    public double wallCheckDistance = 0.4D;
    public double wallrunSpeed = 0.38D;
    public double wallrunPush = 0.08D;
    public long sprintJumpWindowMs = 1500L;
    public long moveGraceMs = 1000L;
    public long wallrunJumpCooldownMs = 300L;
    public long wallrunMaxDurationMs = 2500L;
    public long fallDamageGraceMs = 1000L;
    public boolean staminaEnabled = true;
    public double jumpBoostY = 0.3D;
    public double wallrunJumpPush = 1.2D;
    public double regrabRadius = 3.0D;
    public double sameWallDot = 0.8D;

    public static WallrunConfig defaults() {
        return new WallrunConfig();
    }
}
