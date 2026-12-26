package dev.scoutsolutions.fakegps;

import java.util.Locale;

/** Decides when the real position has reached the simulated one. Independent of Android for testing. */
final class ArrivalHandoff {
    static final int[] RADII = {0, 50, 100, 200, 500};
    static final long MIN_WAIT = 20_000, MAX_WAIT = 300_000, RETRY = 60_000;
    private final int radius;
    /** A fixed location must first see the user elsewhere; otherwise locking the current position would end at once. */
    private boolean armed;
    private long nextCheck;
    private String status = "";

    ArrivalHandoff(int radius, boolean armed) { this.radius = Math.max(0, radius); this.armed = armed; }
    int radius() { return radius; }
    boolean enabled() { return radius > 0; }
    boolean due(long now) { return enabled() && now >= nextCheck; }
    String status() { return status; }

    /** Returns true when the simulation can end because the user is really there. */
    boolean check(GeoPoint real, float accuracy, GeoPoint simulated, long now) {
        if (!enabled()) return false;
        double distance = real.distanceTo(simulated);
        if (distance > radius + accuracy) armed = true;
        if (armed && distance <= radius) return true;
        // Check again no later than a fast vehicle could cover the remaining distance.
        nextCheck = now + Math.max(MIN_WAIT, Math.min(MAX_WAIT, Math.round((distance - radius) / 36 * 1000)));
        status = armed ? "Auto-stop on: you are " + (distance < 1000 ? Math.round(distance) + " m" : String.format(Locale.ENGLISH, "%.1f km", distance / 1000)) + " away"
            : "Auto-stop on: it starts working once you leave this area";
        return false;
    }
    void missed(long now) { nextCheck = now + RETRY; status = "Auto-stop on: real GPS not available, trying again"; }
}
