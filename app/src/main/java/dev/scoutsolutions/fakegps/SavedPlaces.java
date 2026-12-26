package dev.scoutsolutions.fakegps;

import java.util.ArrayList;
import java.util.List;
import org.json.JSONArray;
import org.json.JSONObject;

/** Serialization for the favourite locations kept in the app's private preferences. */
public final class SavedPlaces {
    public static final int LIMIT = 50;
    public static final class Place {
        public final String name;
        public final GeoPoint point;
        public Place(String name, GeoPoint point) { this.name = name; this.point = point; }
    }
    public static List<Place> read(String json) {
        List<Place> result = new ArrayList<>();
        try {
            JSONArray list = new JSONArray(json);
            for (int i = 0; i < list.length() && result.size() < LIMIT; i++) try {
                JSONObject o = list.getJSONObject(i);
                result.add(new Place(o.getString("name"), new GeoPoint(o.getDouble("lat"), o.getDouble("lon"), o.optDouble("alt", 0), 0)));
            } catch (Exception invalidPlace) { /* Keep the other places readable. */ }
        } catch (Exception invalidList) { /* Start again with an empty list. */ }
        return result;
    }
    public static String write(List<Place> places) throws Exception {
        JSONArray list = new JSONArray();
        for (Place p : places) list.put(new JSONObject().put("name", p.name).put("lat", p.point.lat).put("lon", p.point.lon).put("alt", p.point.altitude));
        return list.toString();
    }
}
