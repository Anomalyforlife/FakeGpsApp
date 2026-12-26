package dev.scoutsolutions.fakegps;

import org.junit.Test;
import java.net.URL;
import java.util.Arrays;
import static org.junit.Assert.*;

public class MapsLinkTest {
    @Test public void parsesCoordinateDirections() throws Exception { assertEquals(Arrays.asList("45.4642,9.19","45.478,9.227"),MapsLink.stops("https://www.google.com/maps/dir/?api=1&origin=45.4642%2C9.19&destination=45.478%2C9.227")); }
    @Test public void preservesOrderedWaypoints() throws Exception { assertEquals(Arrays.asList("Milano Duomo","Monza","Como","Lugano"),MapsLink.stops("https://www.google.it/maps/dir/?api=1&origin=Milano+Duomo&waypoints=Monza%7CComo&destination=Lugano")); }
    @Test public void parsesPathAndStopsBeforeViewport() throws Exception { assertEquals(Arrays.asList("Milano Centrale","45.46,9.19"),MapsLink.stops("https://www.google.com/maps/dir/Milano+Centrale/45.46,9.19/@45,9,13z/data=test")); }
    @Test public void supportsLegacyDirections() throws Exception { assertEquals(Arrays.asList("A","B"),MapsLink.stops("https://maps.google.com/?saddr=A&daddr=B")); }
    @Test public void recognisesFullLinkWithoutNetwork() throws Exception { assertTrue(MapsLink.isFullDirections(new URL("https://www.google.com/maps/dir/A/B")));assertFalse(MapsLink.isFullDirections(new URL("https://maps.app.goo.gl/test"))); }
    @Test(expected=IllegalArgumentException.class) public void rejectsPlaceWithoutOrigin() throws Exception { MapsLink.stops("https://www.google.com/maps/?api=1&destination=Milano"); }
    @Test(expected=IllegalArgumentException.class) public void rejectsCurrentLocation() throws Exception { MapsLink.stops("https://www.google.com/maps/dir/?origin=Your+location&destination=Milano"); }
    @Test(expected=IllegalArgumentException.class) public void rejectsLookalikeHost() throws Exception { MapsLink.validate(new URL("https://maps.app.goo.gl.attacker.example/path")); }
    @Test(expected=IllegalArgumentException.class) public void rejectsPlainHttp() throws Exception { MapsLink.validate(new URL("http://www.google.com/maps/dir/A/B")); }
    @Test(expected=IllegalArgumentException.class) public void rejectsUserInfo() throws Exception { MapsLink.validate(new URL("https://user@www.google.com/maps/dir/A/B")); }
    @Test(expected=IllegalArgumentException.class) public void rejectsUnexpectedPort() throws Exception { MapsLink.validate(new URL("https://www.google.com:444/maps/dir/A/B")); }
    private static final String DATA="/@45.47,9.2,14z/data=!3m1!4b1!4m19!4m18!1m10!1m1!1s0x1:0x2!2m2!1d9.19!2d45.4642!3m4!1m2!1d9.2!2d45.47!3s0x3:0x4!1m5!1m1!1s0x5:0x6!2m2!1d9.227!2d45.478!3e0";
    @Test public void readsExactStopsDraggedPointAndModeFromData() throws Exception {
        MapsLink.Directions d=MapsLink.directions("https://www.google.com/maps/dir/Milano+Duomo/Piazza+Leonardo"+DATA);
        assertEquals(3,d.stops.size());assertEquals(RoutingProfile.CAR,d.mode);
        assertEquals(45.4642,d.stops.get(0).point.lat,0);assertEquals(9.19,d.stops.get(0).point.lon,0);
        assertTrue(d.stops.get(1).via);assertEquals(45.47,d.stops.get(1).point.lat,0);
        assertFalse(d.stops.get(2).via);assertEquals(9.227,d.stops.get(2).point.lon,0);
        assertEquals(Arrays.asList("Milano Duomo","Piazza Leonardo"),MapsLink.stops("https://www.google.com/maps/dir/Milano+Duomo/Piazza+Leonardo"+DATA));
    }
    @Test public void dataCoordinatesReplaceYourLocation() throws Exception {
        MapsLink.Stop start=MapsLink.directions("https://www.google.com/maps/dir/Your+location/Piazza+Leonardo"+DATA).stops.get(0);
        assertFalse(start.current);assertEquals(45.4642,start.point.lat,0);
    }
    @Test public void currentLocationWithoutCoordinatesIsMarked() throws Exception {
        MapsLink.Directions d=MapsLink.directions("https://www.google.com/maps/dir//Monza/@45,9,13z/data=!4m9!4m8!1m0!1m5!1m1!1s0x1:0x2!2m2!1d9.27!2d45.58!3e2");
        assertTrue(d.stops.get(0).current);assertEquals(45.58,d.stops.get(1).point.lat,0);assertEquals(RoutingProfile.FOOT,d.mode);
    }
    @Test public void malformedDataFallsBackToNames() throws Exception {
        MapsLink.Directions d=MapsLink.directions("https://www.google.com/maps/dir/A/B/data=!4m99!1m2!x");
        assertEquals(2,d.stops.size());assertNull(d.stops.get(0).point);assertNull(d.mode);
    }
    @Test public void readsModesFromQueries() throws Exception {
        assertEquals(RoutingProfile.BIKE,MapsLink.directions("https://www.google.com/maps/dir/?api=1&origin=A&destination=B&travelmode=bicycling").mode);
        assertEquals(RoutingProfile.FOOT,MapsLink.directions("https://maps.google.com/?saddr=A&daddr=B&dirflg=w").mode);
        assertNull(MapsLink.directions("https://maps.google.com/?saddr=A&daddr=B&dirflg=r").mode);
    }
    private static String record(double lat,double lon) {
        java.nio.ByteBuffer b=java.nio.ByteBuffer.allocate(10).order(java.nio.ByteOrder.LITTLE_ENDIAN);
        b.put((byte)0x15).putInt((int)Math.round(lat*1e6)).put((byte)0x1D).putInt((int)Math.round(lon*1e6));
        return java.util.Base64.getUrlEncoder().withoutPadding().encodeToString(b.array());
    }
    @Test public void readsMobileGeocodeAndMultipleDestinations() throws Exception {
        MapsLink.Directions d=MapsLink.directions("https://maps.google.com/?saddr=A&daddr=B+to:C&geocode="+record(45.4642,9.19)+";;"+record(-33.8,-70.6));
        assertEquals(3,d.stops.size());assertEquals(9.19,d.stops.get(0).point.lon,1e-9);assertNull(d.stops.get(1).point);assertEquals(-70.6,d.stops.get(2).point.lon,1e-9);
    }
    @Test public void readsSharedPlaces() throws Exception {
        String link="https://www.google.com/maps/place/Duomo+di+Milano/@45.1,9.1,17z/data=!3m1!4b1!4m6!3m5!1s0x1:0x2!8m2!3d45.4641!4d9.1919!16s";
        assertTrue(MapsLink.isPlace(new URL(link)));MapsLink.Stop place=MapsLink.place(link);assertEquals("Duomo di Milano",place.text);assertEquals(45.4641,place.point.lat,0);assertEquals(9.1919,place.point.lon,0);
        assertNull(MapsLink.place("https://maps.google.com/?q=Duomo+di+Milano&ftid=0x1:0x2").point);
        assertEquals(45.1,MapsLink.place("https://www.google.com/maps/@45.1,9.1,17z").point.lat,0);
        assertFalse(MapsLink.isPlace(new URL("https://www.google.com/maps/dir/A/B")));
    }
    @Test public void readsGeoLinks() {
        assertEquals(9.19,MapsLink.geo("geo:45.46,9.19?z=12").point.lon,0);
        MapsLink.Stop labelled=MapsLink.geo("geo:0,0?q=45.46,9.19(My+office)");assertEquals("My office",labelled.text);assertEquals(45.46,labelled.point.lat,0);
        assertNull(MapsLink.geo("geo:0,0?q=Milano").point);
    }
    @Test(expected=IllegalArgumentException.class) public void rejectsInvalidGeoLink() { MapsLink.geo("geo:abc"); }
}
