package de.selektivv.wallrun.core;

public final class WallrunEngine {
    private final WallrunConfig config;

    public WallrunEngine(WallrunConfig config) {
        this.config = config;
    }

    public WallrunOutput update(long nowMs, WallrunInput input, WallrunState state, WallrunWorld world) {
        if (!input.canWallrun) {
            state.activeWallrun = false;
            return new WallrunOutput(null, false, state.flightEnabledByPlugin, false);
        }

        if (config.staminaEnabled && state.activeWallrun && state.lastWallrunStartMs > 0L && config.wallrunMaxDurationMs > 0L) {
            double elapsed = Math.max(0L, nowMs - state.lastWallrunStartMs);
            double remaining = 1.0D - (elapsed / (double) config.wallrunMaxDurationMs);
            state.staminaRemaining = Math.max(0.0D, Math.min(1.0D, remaining));
            if (state.staminaRemaining <= 0.0D) {
                state.staminaExhausted = true;
            }
        }

        if (input.onGround) {
            state.activeWallrun = false;
            state.lastSprintJumpMs = 0L;
            state.lastForwardMoveMs = 0L;
            state.currentWallNormal = null;
            state.lastJumpPosition = null;
            state.lastJumpWallNormal = null;
            state.lastWallrunStartMs = 0L;
            state.staminaExhausted = false;
            state.staminaRemaining = 1.0D;
            return new WallrunOutput(null, false, state.flightEnabledByPlugin, false);
        }

        if (input.flying || input.gliding || input.swimming || input.insideVehicle) {
            state.activeWallrun = false;
            return new WallrunOutput(null, false, state.flightEnabledByPlugin, false);
        }

        if (input.justJumpedFromGround && input.sprinting) {
            state.lastSprintJumpMs = nowMs;
        }

        if (!state.activeWallrun && nowMs - state.lastSprintJumpMs > config.sprintJumpWindowMs) {
            state.activeWallrun = false;
            return new WallrunOutput(null, false, state.flightEnabledByPlugin, false);
        }

        if (nowMs - state.lastWallrunJumpMs <= config.wallrunJumpCooldownMs) {
            state.activeWallrun = false;
            return new WallrunOutput(null, false, state.flightEnabledByPlugin, false);
        }

        Vec3 flatDirection = new Vec3(input.moveDelta.x, 0.0D, input.moveDelta.z);
        if (flatDirection.lengthSquared() < config.moveThresholdSq) {
            flatDirection = new Vec3(input.direction.x, 0.0D, input.direction.z);
        }
        if (flatDirection.lengthSquared() < config.dirThresholdSq) {
            state.activeWallrun = false;
            return new WallrunOutput(null, false, state.flightEnabledByPlugin, false);
        }
        flatDirection = flatDirection.normalize();

        Vec3 left = new Vec3(-flatDirection.z, 0.0D, flatDirection.x);
        Vec3 right = new Vec3(flatDirection.z, 0.0D, -flatDirection.x);
        boolean leftWall = isWallAt(input.position, left, world);
        boolean rightWall = isWallAt(input.position, right, world);
        if (!leftWall && !rightWall) {
            state.activeWallrun = false;
            return new WallrunOutput(null, false, state.flightEnabledByPlugin, false);
        }

        boolean movingForward = input.forwardInput;
        if (movingForward) {
            state.lastForwardMoveMs = nowMs;
        }
        if (!movingForward && input.forwardInputKnown) {
            state.activeWallrun = false;
            return new WallrunOutput(null, false, state.flightEnabledByPlugin, false);
        }
        if (!movingForward && nowMs - state.lastForwardMoveMs > config.moveGraceMs) {
            state.activeWallrun = false;
            return new WallrunOutput(null, false, state.flightEnabledByPlugin, false);
        }

        if (config.staminaEnabled) {
            if (state.staminaExhausted || state.staminaRemaining <= 0.0D) {
                state.activeWallrun = false;
                state.staminaExhausted = true;
                return new WallrunOutput(null, false, state.flightEnabledByPlugin, false);
            }
        }

        Vec3 wallNormal = leftWall ? left : right;
        if (state.lastJumpWallNormal != null) {
            double wallDot = wallNormal.dot(state.lastJumpWallNormal);
            if (wallDot >= config.sameWallDot) {
                state.activeWallrun = false;
                return new WallrunOutput(null, false, state.flightEnabledByPlugin, false);
            }
        }
        Vec3 velocity;
        if (movingForward) {
            Vec3 parallel = flatDirection.subtract(wallNormal.multiply(flatDirection.dot(wallNormal)));
            if (parallel.lengthSquared() < config.dirThresholdSq) {
                state.activeWallrun = false;
                return new WallrunOutput(null, false, state.flightEnabledByPlugin, false);
            }
            parallel = parallel.normalize();
            velocity = parallel.multiply(config.wallrunSpeed);
        } else {
            velocity = new Vec3(0.0D, 0.0D, 0.0D);
        }

        velocity = velocity.add(wallNormal.multiply(config.wallrunPush));
        velocity = new Vec3(velocity.x, 0.0D, velocity.z);

        state.lastWallrunMs = nowMs;
        if (!state.activeWallrun) {
            if (config.staminaEnabled && config.wallrunMaxDurationMs > 0L) {
                double spent = 1.0D - state.staminaRemaining;
                long offset = (long) Math.round(spent * config.wallrunMaxDurationMs);
                state.lastWallrunStartMs = nowMs - Math.max(0L, offset);
            } else {
                state.lastWallrunStartMs = nowMs;
            }
        }
        state.activeWallrun = true;
        state.currentWallNormal = wallNormal;

        boolean enableFlight = input.flightManaged && !state.flightEnabledByPlugin;
        return new WallrunOutput(velocity, enableFlight, false, true);
    }

    public Vec3 onWallrunJump(long nowMs, WallrunInput input, WallrunState state) {
        state.lastWallrunJumpMs = nowMs;
        state.lastSprintJumpMs = nowMs;
        state.activeWallrun = false;
        state.lastJumpPosition = input.position;
        state.lastJumpWallNormal = state.currentWallNormal;
        Vec3 current = input.velocity;
        double boostedY = Math.max(0.0D, current.y) + config.jumpBoostY;
        Vec3 lookFlat = new Vec3(input.direction.x, 0.0D, input.direction.z);
        Vec3 pushDir;
        if (lookFlat.lengthSquared() >= config.dirThresholdSq) {
            pushDir = lookFlat.normalize();
        } else if (state.currentWallNormal != null) {
            pushDir = state.currentWallNormal;
        } else {
            pushDir = new Vec3(0.0D, 0.0D, 0.0D);
        }
        Vec3 push = pushDir.multiply(config.wallrunJumpPush);
        return new Vec3(current.x + push.x, boostedY, current.z + push.z);
    }

    public boolean shouldCancelFallDamage(long nowMs, WallrunState state) {
        return state.lastWallrunMs > 0L && nowMs - state.lastWallrunMs <= config.fallDamageGraceMs;
    }

    private boolean isWallAt(Vec3 position, Vec3 offset, WallrunWorld world) {
        Vec3 scaled = offset.multiply(config.wallCheckDistance);
        double x = position.x + scaled.x;
        double y = position.y + scaled.y;
        double z = position.z + scaled.z;
        return world.isSolidAt(x, y, z) || world.isSolidAt(x, y + 1.0D, z);
    }

}
