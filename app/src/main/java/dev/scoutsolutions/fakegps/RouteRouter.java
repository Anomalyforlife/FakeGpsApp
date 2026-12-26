package dev.scoutsolutions.fakegps;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Set;
import org.json.JSONArray;
import org.json.JSONObject;

/** Fetches a route from the selected OSRM graph; failures never fall back to another mode. */
public final class RouteRouter {
    public interface Transport { String read(String url) throws Exception; }
    /** A proposed route, with what is needed to compare it with the one shown by Google Maps. */
    public static final class Option {
        public final Track track;
        public final double meters, seconds, snapMeters;
        public final String roads;
        Option(Track track, double meters, double seconds, double snapMeters, String roads) {
            this.track = track; this.meters = meters; this.seconds = seconds; this.snapMeters = snapMeters; this.roads = roads;
        }
    }
    private final Transport transport;
    public RouteRouter(Transport transport) { this.transport = transport; }

    public Track route(List<GeoPoint> stops, String name, RoutingProfile profile) throws Exception {
        return routes(stops, Collections.emptySet(), name, profile).get(0).track;
    }
    /** @param via indexes of points to pass through without stopping or turning back. */
    public List<Option> routes(List<GeoPoint> stops, Set<Integer> via, String name, RoutingProfile profile) throws Exception {
        if (profile == null) throw new IllegalArgumentException("Choose Driving, Walking or Cycling.");
        if (stops == null || stops.size() < 2 || stops.size() > 20) throw new IllegalArgumentException("Enter 2 to 20 distinct stops.");
        StringBuilder coords = new StringBuilder(), waypoints = new StringBuilder();
        boolean hasVia = false;
        for (int i = 0; i < stops.size(); i++) {
            GeoPoint p = stops.get(i);
            if (i > 0) coords.append(';');
            // Plain notation: Double.toString uses exponents near zero.
            coords.append(BigDecimal.valueOf(p.lon).toPlainString()).append(',').append(BigDecimal.valueOf(p.lat).toPlainString());
            if (via.contains(i) && i > 0 && i < stops.size() - 1) hasVia = true;
            else { if (waypoints.length() > 0) waypoints.append(';'); waypoints.append(i); }
        }
        String url = profile.endpoint() + coords + "?overview=full&geometries=geojson&steps=true";
        if (hasVia) url += "&waypoints=" + waypoints;
        if (stops.size() == 2) url += "&alternatives=3"; // OSRM offers alternatives only between two points.
        JSONObject obj = new JSONObject(transport.read(url));
        if (!"Ok".equals(obj.optString("code"))) throw new IllegalArgumentException("No " + profile.description() + " route was found between these stops.");
        JSONArray routes = obj.optJSONArray("routes");
        if (routes == null || routes.length() == 0) throw new IllegalArgumentException("The service did not return a route.");
        double snap = 0;
        JSONArray snapped = obj.optJSONArray("waypoints");
        if (snapped != null) for (int i = 0; i < snapped.length(); i++) {
            JSONObject waypoint = snapped.optJSONObject(i);
            if (waypoint != null) snap = Math.max(snap, waypoint.optDouble("distance", 0));
        }
        List<Option> result = new ArrayList<>();
        for (int r = 0; r < routes.length(); r++) {
            JSONObject route = routes.getJSONObject(r);
            JSONArray coordinates = route.getJSONObject("geometry").getJSONArray("coordinates");
            if (coordinates.length() > 100000) throw new IllegalArgumentException("Route too large. Split it into shorter sections.");
            Track track = new Track(name, profile.source());
            track.routingProfile = profile;
            track.playback = PlaybackSettings.preset(profile.playback());
            for (int i = 0; i < coordinates.length(); i++) {
                JSONArray p = coordinates.getJSONArray(i);
                track.points.add(new GeoPoint(p.getDouble(1), p.getDouble(0)));
            }
            new RouteEngine(track.points);
            StringBuilder roads = new StringBuilder();
            JSONArray legs = route.optJSONArray("legs");
            if (legs != null) for (int i = 0; i < legs.length(); i++) {
                String summary = legs.getJSONObject(i).optString("summary", "");
                if (!summary.isEmpty()) { if (roads.length() > 0) roads.append(" → "); roads.append(summary); }
            }
            result.add(new Option(track, route.optDouble("distance", track.distance()), route.optDouble("duration", 0), snap, roads.toString()));
        }
        return result;
    }
}
