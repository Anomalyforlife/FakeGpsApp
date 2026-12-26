package dev.scoutsolutions.fakegps;

/** Routing geometry is independent of the playback speed profile. */
public enum RoutingProfile {
    CAR("Driving", "car", "driving"),
    FOOT("Walking", "foot", "walking"),
    BIKE("Cycling", "bike", "cycling");

    public final String label, id;
    private final String description;
    RoutingProfile(String label, String id, String description) {
        this.label = label; this.id = id; this.description = description;
    }
    public String description() { return description; }
    public String source() { return "OSRM · " + description + " route recalculated"; }
    /** Initial speed preset for new routes; the user can change it at any time. */
    public String playback() { return this == CAR ? PlaybackSettings.CAR : this == BIKE ? PlaybackSettings.BIKE : PlaybackSettings.WALK; }
    /** Value of the travelmode parameter in Google Maps URLs. */
    public String mapsMode() { return this == BIKE ? "bicycling" : description; }
    public String endpoint() {
        // OSRM chooses the graph on the server, not from the /driving/ URL token.
        return "https://routing.openstreetmap.de/routed-" + id + "/route/v1/driving/";
    }
    public static RoutingProfile fromPreference(String value) {
        RoutingProfile profile = fromId(value);
        return profile == null ? CAR : profile;
    }
    public static RoutingProfile fromId(String value) {
        for (RoutingProfile profile : values()) if (profile.id.equals(value)) return profile;
        return null;
    }
}
