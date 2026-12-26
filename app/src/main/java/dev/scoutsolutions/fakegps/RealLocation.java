package dev.scoutsolutions.fakegps;

import android.Manifest;
import android.annotation.SuppressLint;
import android.content.Context;
import android.content.pm.PackageManager;
import android.location.*;
import android.os.*;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;

/** One-shot real position. Blocking: call it from a background thread, never while a simulation is active. */
final class RealLocation {
    private static final float GOOD_METERS = 25, USABLE_METERS = 100;
    private static final long MAX_AGE_NANOS = 30_000_000_000L;

    @SuppressLint("MissingPermission")
    static GeoPoint read(Context context) throws Exception {
        if (context.checkSelfPermission(Manifest.permission.ACCESS_FINE_LOCATION) != PackageManager.PERMISSION_GRANTED) throw new SecurityException("Precise location permission is required.");
        LocationManager manager = (LocationManager)context.getSystemService(Context.LOCATION_SERVICE);
        Location[] best = {null}; CountDownLatch good = new CountDownLatch(1);
        LocationListener listener = new LocationListener() {
            @Override public void onLocationChanged(Location location) {
                synchronized (best) { if (better(location, best[0])) best[0] = location; if (best[0] != null && best[0].getAccuracy() <= GOOD_METERS) good.countDown(); }
            }
            @Override public void onProviderEnabled(String provider) { }
            @Override public void onProviderDisabled(String provider) { }
            @Override public void onStatusChanged(String provider, int status, Bundle extras) { }
        };
        boolean any = false;
        try {
            for (String provider : new String[]{LocationManager.GPS_PROVIDER, LocationManager.NETWORK_PROVIDER, "fused"}) {
                if (!manager.getAllProviders().contains(provider) || !manager.isProviderEnabled(provider)) continue;
                any = true;
                Location last = manager.getLastKnownLocation(provider);
                if (last != null) listener.onLocationChanged(last);
                manager.requestLocationUpdates(provider, 500, 0, listener, Looper.getMainLooper());
            }
            if (!any) throw new IllegalStateException("Turn on location in Android settings, then try again.");
            // Prefer a precise fix, but do not keep the user waiting indoors for one that may never come.
            if (!good.await(8, TimeUnit.SECONDS)) {
                boolean usable; synchronized (best) { usable = best[0] != null && best[0].getAccuracy() <= USABLE_METERS; }
                if (!usable) good.await(12, TimeUnit.SECONDS);
            }
        } finally { manager.removeUpdates(listener); }
        synchronized (best) {
            Location l = best[0];
            if (l == null) throw new IllegalStateException("Your real location is not available yet. Move near a window or outdoors and try again.");
            return new GeoPoint(l.getLatitude(), l.getLongitude(), l.hasAltitude() ? l.getAltitude() : 0, 0);
        }
    }
    private static boolean better(Location next, Location best) {
        if (next.isFromMockProvider() || !next.hasAccuracy() || SystemClock.elapsedRealtimeNanos() - next.getElapsedRealtimeNanos() > MAX_AGE_NANOS) return false;
        return best == null || next.getAccuracy() <= best.getAccuracy();
    }
}
