package com.goodcontent.thesleeper;

import net.minecraft.world.phys.Vec3;

/** Durations in server ticks. The clock on each state begins at zero. */
public final class HuntRules {
    private HuntRules() {}
    public static final int WAKE = 390, WINDUP = 50, REACH = 40, LIFT = 120, FEED = 240, RETRACT = 42;
    public static final int BITE_INTERVAL = 11, DIG_BUDGET = 4, SLOW_TICKS = 20 * 90;
    public static final double CATCH_RADIUS = 2.25, STRIKE_DISTANCE = 84;

    private static final double MAX_DISPLACEMENT = 100, TRACK_PER_TICK = 1;

    static boolean escaped(Vec3 origin, Vec3 position) {
        return position.distanceToSqr(origin) >= MAX_DISPLACEMENT * MAX_DISPLACEMENT;
    }

    // Track through contact, but don't turn a teleport into a guaranteed catch.
    static Vec3 track(Vec3 aim, Vec3 position) {
        Vec3 delta = position.subtract(aim);
        double distance = delta.length();
        return distance <= TRACK_PER_TICK ? position : aim.add(delta.scale(TRACK_PER_TICK / distance));
    }

    public static double ramp(double t, double a, double b) {
        double s = Math.max(0, Math.min(1, (t-a)/(b-a)));
        return s*s*(3-2*s);
    }
    public static double lifted(double age, double height) {
        return height * ramp(age, 8, LIFT - 5);
    }
    public static float bite(int index) {
        // Finite even if damage is repeatedly resisted; never bypass Death's Door.
        return 16 << Math.min(8, Math.max(0, index));
    }
    public static double speed(boolean satiated) { return satiated ? .17 : .34; }
    public static boolean catches(double horizontalSquared, double y) {
        return horizontalSquared <= CATCH_RADIUS*CATCH_RADIUS && Math.abs(y) < 1.6;
    }
}
