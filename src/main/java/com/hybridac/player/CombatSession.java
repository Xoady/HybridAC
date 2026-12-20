package com.hybridac.player;

import com.hybridac.model.Models.HitSample;
import com.hybridac.model.Models.RotationFrame;
import com.hybridac.util.MathUtil;

import java.util.ArrayDeque;
import java.util.Deque;

public final class CombatSession {

    private static final int MAX_HITS = 80;
    private static final long CPS_WINDOW_MILLIS = 1_000L;
    private static final double MIN_DT_TICKS = 0.25D;
    private static final double MAX_DT_TICKS = 20.0D;
    private static final long ROTATION_BREAK_MILLIS = 1_000L;
    private static final double MAX_VALID_DELTA = 140.0D;

    private final Deque<Long> attackTimestamps = new ArrayDeque<>();
    private RotationFrame latestRotation;
    private RotationFrame previousRotation;
    private int totalHits;

    public synchronized RotationFrame recordRotation(float yaw, float pitch) {
        if (!Float.isFinite(yaw) || !Float.isFinite(pitch)) {
            return null;
        }
        long now = System.currentTimeMillis();
        RotationFrame prev = this.latestRotation;

        if (prev == null || now - prev.timestamp() > ROTATION_BREAK_MILLIS) {
            return pushRotation(new RotationFrame(now, yaw, pitch, 0.0D, 0.0D, 0.0D, 0.0D));
        }

        double yawDelta = MathUtil.wrapAngleTo180(yaw - prev.yaw());
        double pitchDelta = pitch - prev.pitch();
        if (Math.abs(yawDelta) > MAX_VALID_DELTA || Math.abs(pitchDelta) > MAX_VALID_DELTA) {
            return pushRotation(new RotationFrame(now, yaw, pitch, 0.0D, 0.0D, 0.0D, 0.0D));
        }

        double dtTicks = MathUtil.clamp((now - prev.timestamp()) / 50.0D, MIN_DT_TICKS, MAX_DT_TICKS);
        double yawAccel = (yawDelta - prev.yawDelta()) / dtTicks;
        double pitchAccel = (pitchDelta - prev.pitchDelta()) / dtTicks;
        double acceleration = Math.hypot(yawAccel, pitchAccel);
        double jerk = (acceleration - prev.angularAcceleration()) / dtTicks;

        return pushRotation(new RotationFrame(now, yaw, pitch, yawDelta, pitchDelta, acceleration, jerk));
    }

    private RotationFrame pushRotation(RotationFrame frame) {
        this.previousRotation = this.latestRotation;
        this.latestRotation = frame;
        return frame;
    }

    public synchronized void resetRotations() {
        this.latestRotation = null;
        this.previousRotation = null;
    }

    public synchronized void recordHit(HitSample sample) {
        totalHits++;
        attackTimestamps.addLast(sample.timestamp());
        pruneOldAttacks(sample.timestamp());
    }

    public synchronized void reset() {
        attackTimestamps.clear();
        latestRotation = null;
        previousRotation = null;
        totalHits = 0;
    }

    public synchronized RotationFrame latestRotation() {
        return latestRotation;
    }

    public synchronized RotationFrame previousRotation() {
        return previousRotation;
    }

    public synchronized int hitCount() {
        return totalHits;
    }

    public synchronized double cpsContext() {
        pruneOldAttacks(System.currentTimeMillis());
        return attackTimestamps.size();
    }

    private void pruneOldAttacks(long now) {
        long cutoff = now - CPS_WINDOW_MILLIS;
        while (!attackTimestamps.isEmpty() && attackTimestamps.peekFirst() < cutoff) {
            attackTimestamps.removeFirst();
        }
        while (attackTimestamps.size() > MAX_HITS) {
            attackTimestamps.removeFirst();
        }
    }
}
