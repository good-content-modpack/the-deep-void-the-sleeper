package com.bettercontent.betterabyssalhorror;

/** Durations in server ticks. The clock on each state begins at zero. */
public final class HuntRules {
    private HuntRules() {}
    public static final int WAKE = 390, WINDUP = 50, REACH = 40, LIFT = 120, FEED = 240, RETRACT = 42;
    public static final int BITE_INTERVAL = 11, DIG_BUDGET = 4, SLOW_TICKS = 20 * 90;
    public static final double CATCH_RADIUS = 2.25, STRIKE_DISTANCE = 84;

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
