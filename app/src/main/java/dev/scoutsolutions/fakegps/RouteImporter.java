package dev.scoutsolutions.fakegps;

import android.content.Context;
import android.location.Address;
import android.location.Geocoder;
import java.net.*;
import java.util.*;
import java.util.regex.*;
import javax.net.ssl.HttpsURLConnection;

public final class RouteImporter {
    /** Either a single shared place or the stops of a route. */
    public static final class Plan {
        public final MapsLink.Stop place;
        public final List<MapsLink.Stop> stops;
        public final RoutingProfile mode;
        private Plan(MapsLink.Stop place, List<MapsLink.Stop> stops, RoutingProfile mode) { this.place = place; this.stops = stops; this.mode = mode; }
        public static Plan route(List<MapsLink.Stop> stops, RoutingProfile mode) { return new Plan(null, stops, mode); }
        public boolean needsLocation() { for (MapsLink.Stop stop : stops) if (stop.current) return true; return false; }
        public String title() {
            String first = shortName(stops.get(0).text), last = shortName(stops.get(stops.size() - 1).text);
            return first + " → " + last;
        }
        private static String shortName(String text) {
            if (coordinates(text) != null) return "Point";
            String name = text.split(",")[0].trim(); return name.length() > 40 ? name.substring(0, 40) : name;
        }
    }
    private static final Pattern COORD = Pattern.compile("^\\s*(-?\\d+(?:\\.\\d+)?)\\s*,\\s*(-?\\d+(?:\\.\\d+)?)\\s*$");
    private final Context context;
    public RouteImporter(Context ctx) { context = ctx.getApplicationContext(); }
    /** Null when the text is not a latitude,longitude pair. */
    public static GeoPoint coordinates(String text) {
        Matcher match = COORD.matcher(text);
        return match.matches() ? new GeoPoint(Double.parseDouble(match.group(1)), Double.parseDouble(match.group(2))) : null;
    }
    @SuppressWarnings("deprecation")
    public GeoPoint locate(String text) throws Exception {
        GeoPoint exact = coordinates(text);
        if (exact != null) return exact;
        if (!Geocoder.isPresent()) throw new IllegalArgumentException("Geocoding unavailable. Enter latitude,longitude.");
        List<Address> results = new Geocoder(context, Locale.ENGLISH).getFromLocationName(text, 1);
        if (results == null || results.isEmpty()) throw new IllegalArgumentException("Place not found: " + text + ". Use precise coordinates.");
        Address a = results.get(0); return new GeoPoint(a.getLatitude(), a.getLongitude());
    }
    /** Reads the link or typed stops. Named route stops are geocoded only in {@link #routes}. */
    public Plan read(String text) throws Exception {
        Matcher link = Pattern.compile("https://[^\\s<>]+", Pattern.CASE_INSENSITIVE).matcher(text);
        if (link.find()) {
            String full = expand(link.group().replaceAll("[.,)]+$", ""));
            if (MapsLink.isPlace(new URL(full))) {
                MapsLink.Stop place = MapsLink.place(full);
                return new Plan(place.point != null ? place : MapsLink.Stop.at(place.text, locate(place.text)), Collections.emptyList(), null);
            }
            MapsLink.Directions directions = MapsLink.directions(full);
            return Plan.route(directions.stops, directions.mode);
        }
        List<MapsLink.Stop> stops = new ArrayList<>();
        for (String s : text.split("[\\n;]+")) if (!s.trim().isEmpty()) stops.add(MapsLink.Stop.of(s.trim()));
        if (stops.size() < 2) throw new IllegalArgumentException("Enter 2 to 20 stops, one per line: address or latitude,longitude.");
        return Plan.route(stops, null);
    }
    /** @param current starting point for "Your location" stops; may be null when the plan has none. */
    public List<RouteRouter.Option> routes(Plan plan, RoutingProfile profile, GeoPoint current) throws Exception {
        if (plan.stops.size() < 2 || plan.stops.size() > 20) throw new IllegalArgumentException("Enter 2 to 20 stops, one per line: address or latitude,longitude.");
        List<GeoPoint> points = new ArrayList<>(); Set<Integer> via = new HashSet<>();
        for (MapsLink.Stop stop : plan.stops) {
            GeoPoint p = stop.current ? current : stop.point != null ? stop.point : locate(stop.text);
            if (p == null) throw new IllegalArgumentException("Your current location is unavailable. Enter the starting point.");
            if (!points.isEmpty() && points.get(points.size() - 1).distanceTo(p) <= 0.5) { if (!stop.via) via.remove(points.size() - 1); continue; }
            if (stop.via) via.add(points.size());
            points.add(p);
        }
        return new RouteRouter(Net::readRoute).routes(points, via, plan.title(), profile);
    }
    private String expand(String initial) throws Exception {
        URL url = new URL(initial);
        for (int i = 0; i < 6; i++) {
            MapsLink.validate(url);
            if (MapsLink.isFullDirections(url) || MapsLink.isPlace(url)) return url.toString();
            HttpsURLConnection c = Net.open(url);
            try {
                int status = c.getResponseCode();
                if (status >= 300 && status < 400) { String next = c.getHeaderField("Location"); if (next == null) throw new IllegalArgumentException("Unable to resolve the shortened link."); url = new URL(url, next); }
                else if (status == 200) return url.toString();
                else throw new IllegalArgumentException("Google Maps could not resolve the link (HTTP " + status + "). Use the full link or enter the stops.");
            } finally { c.disconnect(); }
        }
        throw new IllegalArgumentException("Too many redirects in the link.");
    }
}
