package dev.scoutsolutions.fakegps;

import java.io.IOException;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import org.json.JSONObject;
import org.junit.Test;
import static org.junit.Assert.*;

public class RouteRouterTest {
    private final List<GeoPoint> stops = Arrays.asList(new GeoPoint(45.4642, 9.1900), new GeoPoint(45.4780, 9.2270));
    private static final String CAR = "{\"code\":\"Ok\",\"routes\":[{\"geometry\":{\"type\":\"LineString\",\"coordinates\":[[9.19,45.4642],[9.23,45.4642],[9.227,45.478]]}}]}";
    private static final String FOOT = "{\"code\":\"Ok\",\"routes\":[{\"geometry\":{\"type\":\"LineString\",\"coordinates\":[[9.19,45.4642],[9.20,45.47],[9.227,45.478]]}}]}";

    @Test public void footUsesItsOwnGraphAndReturnedPedestrianGeometry() throws Exception {
        String[] requested = {""};
        Track track = new RouteRouter(url -> { requested[0] = url; return FOOT; }).route(stops, "Walk", RoutingProfile.FOOT);
        assertTrue(requested[0].startsWith("https://routing.openstreetmap.de/routed-foot/route/v1/"));
        assertFalse(requested[0].contains("routed-car"));
        assertTrue(requested[0].contains("9.19,45.4642;9.227,45.478"));
        assertEquals(45.47, track.points.get(1).lat, 1e-10);
        assertEquals(9.20, track.points.get(1).lon, 1e-10);
        assertEquals(RoutingProfile.FOOT, track.routingProfile);
        assertTrue(track.source.contains("walking"));
    }
    @Test public void selectingCarAndFootCanProduceDifferentRoutes() throws Exception {
        RouteRouter router = new RouteRouter(url -> url.contains("routed-foot") ? FOOT : CAR);
        Track car = router.route(stops, "Driving", RoutingProfile.CAR), foot = router.route(stops, "Walking", RoutingProfile.FOOT);
        assertNotEquals(car.points.get(1).lon, foot.points.get(1).lon, 1e-6);
        assertTrue(car.distance() > foot.distance());
        assertTrue(car.source.contains("driving"));
        assertEquals(RoutingProfile.CAR, car.routingProfile);
    }
    @Test public void routingModeSurvivesSavingWithoutChangingPlaybackSettings() throws Exception {
        Track track = new RouteRouter(url -> FOOT).route(stops, "Walk", RoutingProfile.FOOT);
        track.playback = new PlaybackSettings(PlaybackSettings.CUSTOM, 6, 5, 7, "stop");
        Track loaded = Track.fromJson(new JSONObject(track.json().toString()));
        assertEquals(RoutingProfile.FOOT, loaded.routingProfile);
        assertEquals(track.source, loaded.source);
        assertEquals(6, loaded.playback.baseKmh, 0);
        assertEquals("stop", loaded.playback.end);
        assertEquals(track.distance(), loaded.distance(), 1e-8);
    }
    @Test public void legacyAndUnknownRoutingModesKeepTracksReadable() throws Exception {
        Track track = new Track("Legacy", "GPX track");track.points.addAll(stops);
        JSONObject json = track.json();
        assertNull(Track.fromJson(json).routingProfile);
        json.put("routingProfile", "future-mode");
        Track loaded = Track.fromJson(json);
        assertNull(loaded.routingProfile);
        assertEquals(2, loaded.points.size());
    }
    @Test public void missingPedestrianRouteDoesNotFallBackToCar() throws Exception {
        int[] calls = {0};
        RouteRouter router = new RouteRouter(url -> { calls[0]++; return "{\"code\":\"NoRoute\"}"; });
        try { router.route(stops, "Walking", RoutingProfile.FOOT); fail("Expected a route error"); }
        catch (IllegalArgumentException expected) { assertTrue(expected.getMessage().contains("walking")); }
        assertEquals(1, calls[0]);
    }
    @Test public void networkFailureDoesNotCreateADifferentRoute() throws Exception {
        int[] calls = {0};
        RouteRouter router = new RouteRouter(url -> { calls[0]++; throw new IOException("offline"); });
        try { router.route(stops, "Walking", RoutingProfile.FOOT); fail("Expected a network error"); }
        catch (IOException expected) { assertEquals("offline", expected.getMessage()); }
        assertEquals(1, calls[0]);
    }
    @Test(expected=IllegalArgumentException.class) public void rejectsEmptyRouteResult() throws Exception {
        new RouteRouter(url -> "{\"code\":\"Ok\",\"routes\":[]}").route(stops, "Empty", RoutingProfile.FOOT);
    }
    @Test(expected=IllegalArgumentException.class) public void rejectsDegenerateGeometry() throws Exception {
        new RouteRouter(url -> "{\"code\":\"Ok\",\"routes\":[{\"geometry\":{\"coordinates\":[[9,45],[9,45]]}}]}").route(stops, "Empty", RoutingProfile.FOOT);
    }
    @Test public void rejectsInvalidStopsBeforeAnyNetworkCall() throws Exception {
        RouteRouter router = new RouteRouter(url -> { fail("Must not make requests"); return CAR; });
        for (List<GeoPoint> invalid : Arrays.asList(Collections.<GeoPoint>emptyList(), Collections.singletonList(stops.get(0)), Collections.nCopies(21, stops.get(0)))) {
            try { router.route(invalid, "Invalid", RoutingProfile.CAR); fail("Expected a stops error"); }
            catch (IllegalArgumentException expected) { assertTrue(expected.getMessage().contains("20")); }
        }
    }
    @Test(expected=IllegalArgumentException.class) public void rejectsMissingProfileBeforeNetworkCall() throws Exception {
        new RouteRouter(url -> { fail("Must not make requests"); return CAR; }).route(stops, "Invalid", null);
    }
    @Test public void returnsAlternativesWithRoadsAndMatchingSpeedProfile() throws Exception {
        String[] requested = {""};
        String two = "{\"code\":\"Ok\",\"waypoints\":[{\"distance\":3},{\"distance\":140}],\"routes\":["
            + "{\"distance\":4000,\"duration\":600,\"legs\":[{\"summary\":\"Via Larga\"}],\"geometry\":{\"coordinates\":[[9.19,45.4642],[9.227,45.478]]}},"
            + "{\"distance\":5000,\"duration\":700,\"legs\":[{\"summary\":\"Corso Venezia\"}],\"geometry\":{\"coordinates\":[[9.19,45.4642],[9.2,45.48],[9.227,45.478]]}}]}";
        List<RouteRouter.Option> options = new RouteRouter(url -> { requested[0] = url; return two; }).routes(stops, Collections.emptySet(), "Trip", RoutingProfile.CAR);
        assertTrue(requested[0].contains("alternatives=3")); assertFalse(requested[0].contains("waypoints="));
        assertEquals(2, options.size()); assertEquals("Corso Venezia", options.get(1).roads); assertEquals(700, options.get(1).seconds, 0);
        assertEquals(140, options.get(0).snapMeters, 0); assertEquals(PlaybackSettings.CAR, options.get(0).track.playback.profile);
    }
    @Test public void draggedPointsArePassedThroughWithoutStopping() throws Exception {
        String[] requested = {""};
        new RouteRouter(url -> { requested[0] = url; return CAR; }).routes(Arrays.asList(stops.get(0), new GeoPoint(45.47, 0.00001), stops.get(1)), Collections.singleton(1), "Trip", RoutingProfile.CAR);
        assertTrue(requested[0].contains("waypoints=0;2")); assertTrue(requested[0].contains(";0.000010,45.47;")); assertFalse(requested[0].contains("alternatives"));
    }
    @Test public void cyclingUsesItsOwnGraph() throws Exception {
        String[] requested = {""};
        Track track = new RouteRouter(url -> { requested[0] = url; return FOOT; }).route(stops, "Ride", RoutingProfile.BIKE);
        assertTrue(requested[0].contains("/routed-bike/")); assertEquals(RoutingProfile.BIKE, Track.fromJson(track.json()).routingProfile);
        assertEquals(PlaybackSettings.BIKE, track.playback.profile);
    }
}
