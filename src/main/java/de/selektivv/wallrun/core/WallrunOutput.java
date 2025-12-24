package de.selektivv.wallrun.core;

public final class WallrunOutput {
    public final Vec3 newVelocity;
    public final boolean enableFlight;
    public final boolean disableFlight;
    public final boolean activeWallrun;

    public WallrunOutput(Vec3 newVelocity, boolean enableFlight, boolean disableFlight, boolean activeWallrun) {
        this.newVelocity = newVelocity;
        this.enableFlight = enableFlight;
        this.disableFlight = disableFlight;
        this.activeWallrun = activeWallrun;
    }
}
