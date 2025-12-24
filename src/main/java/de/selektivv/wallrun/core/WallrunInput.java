package de.selektivv.wallrun.core;

public final class WallrunInput {
    public final Vec3 position;
    public final Vec3 direction;
    public final Vec3 velocity;
    public final Vec3 moveDelta;
    public final boolean forwardInput;
    public final boolean forwardInputKnown;
    public final boolean canWallrun;
    public final boolean onGround;
    public final boolean justJumpedFromGround;
    public final boolean sprinting;
    public final boolean flying;
    public final boolean gliding;
    public final boolean swimming;
    public final boolean insideVehicle;
    public final boolean flightManaged;

    public WallrunInput(Vec3 position,
                        Vec3 direction,
                        Vec3 velocity,
                        Vec3 moveDelta,
                        boolean forwardInput,
                        boolean forwardInputKnown,
                        boolean canWallrun,
                        boolean onGround,
                        boolean justJumpedFromGround,
                        boolean sprinting,
                        boolean flying,
                        boolean gliding,
                        boolean swimming,
                        boolean insideVehicle,
                        boolean flightManaged) {
        this.position = position;
        this.direction = direction;
        this.velocity = velocity;
        this.moveDelta = moveDelta;
        this.forwardInput = forwardInput;
        this.forwardInputKnown = forwardInputKnown;
        this.canWallrun = canWallrun;
        this.onGround = onGround;
        this.justJumpedFromGround = justJumpedFromGround;
        this.sprinting = sprinting;
        this.flying = flying;
        this.gliding = gliding;
        this.swimming = swimming;
        this.insideVehicle = insideVehicle;
        this.flightManaged = flightManaged;
    }
}
