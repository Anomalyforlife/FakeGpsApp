package dev.scoutsolutions.fakegps;

import java.net.*;
import java.nio.charset.StandardCharsets;
import java.util.*;
import java.util.regex.*;

/** URL parsing is independent of Android and does not fetch Google's HTML. */
public final class MapsLink {
    /** One place in a link. A point, when present, is the exact position chosen by Google. */
    public static final class Stop {
        public final String text;
        public final GeoPoint point;
        /** A pass-through point created by dragging the route in Maps. */
        public final boolean via;
        /** "Your location" without coordinates: the app must supply the starting point. */
        public final boolean current;
        Stop(String text, GeoPoint point, boolean via, boolean current) { this.text=text;this.point=point;this.via=via;this.current=current; }
        public static Stop of(String text) { return new Stop(text,null,false,false); }
        public static Stop at(String text, GeoPoint point) { return new Stop(text,point,false,false); }
    }
    public static final class Directions {
        public final List<Stop> stops;
        /** Null when the link does not state a supported travel mode. */
        public final RoutingProfile mode;
        Directions(List<Stop> stops, RoutingProfile mode) { this.stops=Collections.unmodifiableList(stops);this.mode=mode; }
    }
    private static final Pattern PLACE_POINT=Pattern.compile("!3d(-?\\d+(?:\\.\\d+)?)!4d(-?\\d+(?:\\.\\d+)?)");
    private static final Pattern VIEWPORT=Pattern.compile("/@(-?\\d+(?:\\.\\d+)?),(-?\\d+(?:\\.\\d+)?)");
    private static final Pattern TOKEN=Pattern.compile("(\\d{1,4})([a-z])(.*)",Pattern.DOTALL);

    public static boolean googleHost(String host) {
        if(host==null)return false;
        return Arrays.asList("maps.app.goo.gl","goo.gl","google.com","www.google.com","maps.google.com","google.it","www.google.it","maps.google.it").contains(host.toLowerCase(Locale.ROOT));
    }
    public static void validate(URL url) {
        if(!"https".equals(url.getProtocol())||!googleHost(url.getHost())||url.getUserInfo()!=null||(url.getPort()!=-1&&url.getPort()!=443))
            throw new IllegalArgumentException("Paste a Google Maps HTTPS link (google.com, google.it or maps.app.goo.gl).");
    }
    private static boolean shortened(URL url) { return url.getHost().equalsIgnoreCase("maps.app.goo.gl")||url.getHost().equalsIgnoreCase("goo.gl"); }
    public static boolean isFullDirections(URL url) {
        return !shortened(url)
            && (url.getPath().startsWith("/maps/dir/") || url.getPath().equals("/maps/dir") || query(url).containsKey("daddr") || query(url).containsKey("destination"));
    }
    public static boolean isPlace(URL url) {
        if(shortened(url)||isFullDirections(url))return false;
        String path=url.getPath();Map<String,String> q=query(url);
        return path.startsWith("/maps/place/")||path.startsWith("/maps/search/")||path.startsWith("/maps/@")||q.containsKey("q")||q.containsKey("query")||q.containsKey("ll");
    }
    private static String decode(String s) {
        try { return URLDecoder.decode(s,StandardCharsets.UTF_8.name()); }
        catch (java.io.UnsupportedEncodingException impossible) { throw new AssertionError(impossible); }
    }
    private static Map<String,String> query(URL url) {
        Map<String,String> result=new HashMap<>();if(url.getQuery()!=null)for(String p:url.getQuery().split("&")){String[] v=p.split("=",2);result.put(decode(v[0]),v.length==2?decode(v[1]):"");}return result;
    }
    private static boolean isCurrent(String stop) {
        String s=stop.trim().toLowerCase(Locale.ROOT);
        return s.isEmpty()||Arrays.asList("my location","your location","current location","posizione attuale","la tua posizione").contains(s);
    }

    /** Text-only stops; rejects links that depend on the current location. */
    public static List<String> stops(String raw) throws MalformedURLException {
        List<String> result=new ArrayList<>();
        for(Stop stop:directions(raw).stops){
            if(stop.via)continue;
            if(stop.current)throw new IllegalArgumentException("The link uses your current location as a stop. Set an explicit starting point in Maps or enter coordinates here.");
            result.add(stop.text);
        }
        return result;
    }

    /** Reads stops, exact coordinates, dragged via points and travel mode without contacting Google. */
    public static Directions directions(String raw) throws MalformedURLException {
        URL url=new URL(raw);validate(url);
        List<String> names=new ArrayList<>();Map<String,String> q=query(url);
        String origin=q.containsKey("origin")?q.get("origin"):q.get("saddr"),dest=q.containsKey("destination")?q.get("destination"):q.get("daddr");
        String data="";
        if(origin!=null&&dest!=null){
            names.add(origin);
            if(q.containsKey("waypoints"))names.addAll(Arrays.asList(q.get("waypoints").split("\\|")));
            names.addAll(Arrays.asList(dest.split("(?i)\\s+to:")));
        } else {
            boolean dir=false,ended=false;
            for(String encoded:url.getPath().split("/",-1)){
                String s=decode(encoded);
                if(!dir){if(s.equals("dir"))dir=true;continue;}
                if(s.startsWith("data="))data=s.substring(5);
                if(s.startsWith("@")||s.startsWith("data=")||s.startsWith("am="))ended=true;
                if(!ended)names.add(s);
            }
            while(!names.isEmpty()&&names.get(names.size()-1).trim().isEmpty())names.remove(names.size()-1);
        }
        if(names.size()<2)throw new IllegalArgumentException("This link does not expose the start and destination. Share route directions or enter the stops below. Import a GPX for an exact track.");

        RoutingProfile mode=mode(q);
        List<Stop> stops=new ArrayList<>();
        Node node=data.isEmpty()?null:findDirections(tree(data),names.size());
        List<Node> details=node==null?Collections.emptyList():node.all(1);
        GeoPoint[] geocoded=geocode(q.get("geocode"),names.size());
        for(int i=0;i<names.size();i++){
            Node detail=i<details.size()?details.get(i):null;
            GeoPoint point=detail==null?geocoded[i]:lonLat(detail.first(2));
            String name=names.get(i).trim();boolean here=isCurrent(name);
            stops.add(new Stop(here?"Current location":name,point,false,here&&point==null));
            if(detail!=null)for(Node dragged:detail.all(3)){
                GeoPoint via=lonLat(dragged.first(1));
                if(via!=null)stops.add(new Stop("Via point",via,true,false));
            }
        }
        if(stops.get(stops.size()-1).via)stops.remove(stops.size()-1);
        if(mode==null&&node!=null)for(Node child:node.children)if(child.field==3&&child.type=='e')mode=mode(child.value);
        return new Directions(stops,mode);
    }

    /** Reads a shared place. The point is null when only its name is available. */
    public static Stop place(String raw) throws MalformedURLException {
        URL url=new URL(raw);validate(url);Map<String,String> q=query(url);String path=decode(url.getPath());
        String name="";
        for(String key:new String[]{"q","query","ll"})if(name.isEmpty()&&q.containsKey(key))name=q.get(key).trim();
        String[] segments=url.getPath().split("/",-1);
        if(name.isEmpty()&&segments.length>3&&(segments[2].equals("place")||segments[2].equals("search"))&&!segments[3].startsWith("@")&&!segments[3].startsWith("data="))name=decode(segments[3]).trim();
        GeoPoint point=null;Matcher exact=PLACE_POINT.matcher(path);
        while(exact.find())point=point(exact.group(1),exact.group(2));
        // The viewport is only the visible map centre, so prefer a name whenever one exists.
        if(point==null&&name.isEmpty()){Matcher view=VIEWPORT.matcher(path);if(view.find())point=point(view.group(1),view.group(2));}
        if(point==null&&name.isEmpty())throw new IllegalArgumentException("This link does not contain a place.");
        return new Stop(name.isEmpty()?"Shared place":name,point,false,false);
    }

    /** RFC 5870 geo URI, including Android's geo:0,0?q=place form. */
    public static Stop geo(String raw) {
        if(raw==null||!raw.regionMatches(true,0,"geo:",0,4))throw new IllegalArgumentException("Invalid location link.");
        String body=raw.substring(4);int mark=body.indexOf('?');
        if(mark>=0)for(String part:body.substring(mark+1).split("&"))if(part.startsWith("q=")){
            String value=decode(part.substring(2)).trim();
            Matcher labelled=Pattern.compile("(-?\\d+(?:\\.\\d+)?)\\s*,\\s*(-?\\d+(?:\\.\\d+)?)\\s*(?:\\((.*)\\))?").matcher(value);
            if(labelled.matches()&&point(labelled.group(1),labelled.group(2))!=null)return Stop.at(labelled.group(3)==null?"Shared place":labelled.group(3),point(labelled.group(1),labelled.group(2)));
            if(!value.isEmpty())return Stop.of(value);
        }
        String[] values=(mark<0?body:body.substring(0,mark)).split(";")[0].split(",");
        GeoPoint point=values.length<2?null:point(values[0],values[1]);
        if(point==null)throw new IllegalArgumentException("Invalid location link.");
        return Stop.at("Shared place",point);
    }

    private static RoutingProfile mode(Map<String,String> q) {
        String value=q.containsKey("travelmode")?q.get("travelmode"):q.get("dirflg");
        if(value==null)return null;
        switch(value.toLowerCase(Locale.ROOT)){
            case "driving":case "two-wheeler":case "d":return RoutingProfile.CAR;
            case "walking":case "w":return RoutingProfile.FOOT;
            case "bicycling":case "b":return RoutingProfile.BIKE;
            default:return null;
        }
    }
    private static RoutingProfile mode(String code) {
        switch(code){case "0":case "9":return RoutingProfile.CAR;case "1":return RoutingProfile.BIKE;case "2":return RoutingProfile.FOOT;default:return null;}
    }
    private static GeoPoint point(String lat,String lon) {
        try{return new GeoPoint(Double.parseDouble(lat.trim()),Double.parseDouble(lon.trim()));}catch(IllegalArgumentException invalid){return null;}
    }
    private static GeoPoint lonLat(Node node) {
        if(node==null)return null;String lon=null,lat=null;
        for(Node child:node.children)if(child.type=='d'){if(child.field==1)lon=child.value;else if(child.field==2)lat=child.value;}
        return lat==null||lon==null?null:point(lat,lon);
    }

    /** Google's compact "!4m2!1d…" notation: an "m" value counts all the tokens nested below it. */
    private static final class Node {
        final int field;final char type;final String value;final List<Node> children=new ArrayList<>();
        Node(int field,char type,String value){this.field=field;this.type=type;this.value=value;}
        List<Node> all(int wanted){List<Node> result=new ArrayList<>();for(Node child:children)if(child.type=='m'&&child.field==wanted)result.add(child);return result;}
        Node first(int wanted){List<Node> result=all(wanted);return result.isEmpty()?null:result.get(0);}
    }
    private static Node tree(String data) {
        Node root=new Node(0,'m',"");String[] parts=data.split("!");
        try{fill(root,parts,1,parts.length,0);return root;}
        catch(IllegalArgumentException malformed){return new Node(0,'m',"");}
    }
    private static void fill(Node parent,String[] parts,int from,int to,int depth) {
        if(depth>32)throw new IllegalArgumentException("Nested too deeply");
        for(int i=from;i<to;i++){
            Matcher token=TOKEN.matcher(parts[i]);if(!token.matches())throw new IllegalArgumentException("Malformed token");
            Node node=new Node(Integer.parseInt(token.group(1)),token.group(2).charAt(0),token.group(3));parent.children.add(node);
            if(node.type=='m'){
                int size=Integer.parseInt(node.value);if(size<0||size>to-i-1)throw new IllegalArgumentException("Malformed message");
                fill(node,parts,i+1,i+1+size,depth+1);i+=size;
            }
        }
    }
    private static Node findDirections(Node node,int count) {
        if(node.field==4&&node.all(1).size()==count)return node;
        for(Node child:node.children)if(child.type=='m'){Node found=findDirections(child,count);if(found!=null)return found;}
        return null;
    }

    /** Mobile links: one Base64 record per stop, with little-endian microdegrees tagged 0x15 and 0x1D. */
    private static GeoPoint[] geocode(String value,int count) {
        GeoPoint[] result=new GeoPoint[count];if(value==null)return result;
        String[] parts=value.split(";",-1);if(parts.length!=count)return result;
        for(int i=0;i<count;i++)try{
            byte[] b=Base64.getUrlDecoder().decode(parts[i].trim().replace('+','-').replace('/','_').replace(' ','-'));
            if(b.length>=10&&b[0]==0x15&&b[5]==0x1D)result[i]=new GeoPoint(int32(b,1)/1e6,int32(b,6)/1e6);
        }catch(IllegalArgumentException invalid){ /* The name of this stop is still usable. */ }
        return result;
    }
    private static int int32(byte[] b,int at) { return (b[at]&255)|(b[at+1]&255)<<8|(b[at+2]&255)<<16|(b[at+3]&255)<<24; }
}
