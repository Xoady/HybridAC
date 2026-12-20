package com.hybridac.listener;

import com.hybridac.model.Models.HitSample;
import com.hybridac.model.Models.HitboxPart;
import com.hybridac.model.Models.RotationFrame;
import com.hybridac.model.Models.VectorSnapshot;
import com.hybridac.player.PlayerData;
import com.hybridac.util.MathUtil;
import org.bukkit.Location;
import org.bukkit.entity.Entity;
import org.bukkit.entity.LivingEntity;
import org.bukkit.entity.Player;
import org.bukkit.util.BoundingBox;
import org.bukkit.util.RayTraceResult;
import org.bukkit.util.Vector;

public final class HitSampleFactory {

    private static final double MIN_VECTOR_LENGTH_SQ = 1.0E-12D;

    public HitSample create(Player attacker, Entity target, PlayerData playerData) {
        RotationFrame latest = playerData.combatSession().latestRotation();
        RotationFrame previous = playerData.combatSession().previousRotation();

        Location eye = attacker.getEyeLocation();
        Location targetCenter = target instanceof LivingEntity living
                ? living.getEyeLocation().clone().subtract(0.0D, living.getHeight() * 0.35D, 0.0D)
                : target.getLocation().clone();

        Vector look = safeNormalize(eye.getDirection());
        Vector rawToTarget = targetCenter.toVector().subtract(eye.toVector());
        double distance = sanitize(rawToTarget.length());
        Vector toTarget = safeNormalize(rawToTarget);

        double dot = MathUtil.clamp(sanitize(look.dot(toTarget)), -1.0D, 1.0D);
        double aimError = Math.acos(dot) / Math.PI;

        Vector velocity = attacker.getVelocity();
        Vector flatLook = safeNormalize(new Vector(look.getX(), 0.0D, look.getZ()));
        Vector flatVelocity = new Vector(sanitize(velocity.getX()), 0.0D, sanitize(velocity.getZ()));
        double forward = sanitize(flatVelocity.dot(flatLook));
        double strafe = sanitize(flatVelocity.dot(new Vector(-flatLook.getZ(), 0.0D, flatLook.getX())));

        return new HitSample(
                attacker.getUniqueId(),
                target.getUniqueId(),
                target.getType().name(),
                attacker.getWorld().getName(),
                System.currentTimeMillis(),
                readPing(attacker),
                sanitize(playerData.combatSession().cpsContext()),
                latest != null ? latest.yaw() : sanitize(attacker.getLocation().getYaw()),
                latest != null ? latest.pitch() : sanitize(attacker.getLocation().getPitch()),
                latest != null ? latest.yawDelta() : 0.0D,
                latest != null ? latest.pitchDelta() : 0.0D,
                previous != null ? previous.yawDelta() : 0.0D,
                previous != null ? previous.pitchDelta() : 0.0D,
                latest != null ? latest.angularAcceleration() : 0.0D,
                latest != null ? latest.angularJerk() : 0.0D,
                distance,
                snapshot(look),
                snapshot(toTarget),
                aimError,
                traceHitbox(eye, look, distance, target),
                attacker.isSprinting(),
                attacker.isOnGround(),
                snapshot(velocity),
                strafe,
                forward,
                !attacker.isOnGround() && velocity.getY() > 0.08D,
                !attacker.isOnGround() && velocity.getY() < -0.08D,
                target instanceof LivingEntity livingTarget ? livingTarget.getNoDamageTicks() : 0,
                sanitize(attacker.getAttackCooldown()),
                attacker.hasLineOfSight(target),
                dot
        );
    }

    private int readPing(Player player) {
        try {
            return Math.max(0, player.getPing());
        } catch (NoSuchMethodError ignored) {
            try {
                return Math.max(0, player.spigot().getPing());
            } catch (Throwable fallbackIgnored) {
                return 0;
            }
        }
    }

    private Vector safeNormalize(Vector vector) {
        double x = sanitize(vector.getX());
        double y = sanitize(vector.getY());
        double z = sanitize(vector.getZ());
        double lenSq = x * x + y * y + z * z;
        if (lenSq < MIN_VECTOR_LENGTH_SQ || !Double.isFinite(lenSq)) {
            return new Vector(0.0D, 0.0D, 0.0D);
        }
        double invLen = 1.0D / Math.sqrt(lenSq);
        return new Vector(x * invLen, y * invLen, z * invLen);
    }

    private double sanitize(double value) {
        return Double.isFinite(value) ? value : 0.0D;
    }

    private VectorSnapshot snapshot(Vector vector) {
        return new VectorSnapshot(sanitize(vector.getX()), sanitize(vector.getY()), sanitize(vector.getZ()));
    }

    private HitboxPart traceHitbox(Location eye, Vector look, double distance, Entity target) {
        if (!(target instanceof LivingEntity) || look.lengthSquared() < MIN_VECTOR_LENGTH_SQ) {
            return HitboxPart.UNKNOWN;
        }
        BoundingBox box = target.getBoundingBox();
        double height = box.getHeight();
        if (height <= 1.0E-6D || !Double.isFinite(height)) {
            return HitboxPart.UNKNOWN;
        }
        RayTraceResult trace = box.rayTrace(eye.toVector(), look, Math.max(4.5D, distance + 1.5D));
        if (trace == null) {
            return HitboxPart.UNKNOWN;
        }
        double relative = (trace.getHitPosition().getY() - box.getMinY()) / height;
        if (relative > 0.85D) {
            return HitboxPart.HEAD;
        }
        if (relative > 0.55D) {
            return HitboxPart.CHEST;
        }
        if (relative > 0.30D) {
            return HitboxPart.STOMACH;
        }
        return HitboxPart.LEGS;
    }
}
