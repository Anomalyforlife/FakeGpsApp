package dev.scoutsolutions.fakegps;

import org.junit.Test;
import static org.junit.Assert.*;

public class ArrivalHandoffTest {
    private final GeoPoint place = new GeoPoint(45, 9);
    private GeoPoint north(double meters) { return new GeoPoint(45 + meters / 111195.0, 9); }

    @Test public void endsWhenTheRealPositionReachesTheArea() {
        ArrivalHandoff h = new ArrivalHandoff(100, true);
        assertFalse(h.check(north(2000), 10, place, 0));
        assertTrue(h.status().contains("2.0 km"));
        assertTrue(h.check(north(80), 10, place, 60_000));
    }
    @Test public void lockingTheCurrentPlaceWaitsUntilTheUserLeaves() {
        ArrivalHandoff h = new ArrivalHandoff(100, false);
        assertFalse(h.check(north(5), 10, place, 0));
        assertFalse(h.check(north(120), 50, place, 30_000)); // Within GPS error: not a real departure.
        assertFalse(h.check(north(5), 10, place, 60_000));
        assertFalse(h.check(north(400), 10, place, 90_000));
        assertTrue(h.check(north(20), 10, place, 120_000));
    }
    @Test public void checksMoreOftenWhenCloser() {
        ArrivalHandoff h = new ArrivalHandoff(100, true);
        h.check(north(200), 10, place, 0);
        assertFalse(h.due(ArrivalHandoff.MIN_WAIT - 1)); assertTrue(h.due(ArrivalHandoff.MIN_WAIT));
        h.check(north(100_000), 10, place, 0);
        assertFalse(h.due(ArrivalHandoff.MAX_WAIT - 1)); assertTrue(h.due(ArrivalHandoff.MAX_WAIT));
    }
    @Test public void missingFixIsRetriedWithoutEnding() {
        ArrivalHandoff h = new ArrivalHandoff(100, true);
        assertTrue(h.due(0)); h.missed(0);
        assertFalse(h.due(ArrivalHandoff.RETRY - 1)); assertTrue(h.due(ArrivalHandoff.RETRY));
    }
    @Test public void disabledNeverChecksOrEnds() {
        ArrivalHandoff h = new ArrivalHandoff(0, true);
        assertFalse(h.due(Long.MAX_VALUE)); assertFalse(h.check(place, 5, place, 0)); assertEquals("", h.status());
    }
}
