package br.com.norte.api;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.springframework.core.io.ClassPathResource;
import org.springframework.stereotype.Service;
import java.io.IOException;
import java.text.Normalizer;
import java.util.*;

@Service
final class RoutePavement {
    private static final int RADIUS_METERS = 300;
    record Result(String coverage, String sourceDate, List<String> streets) {}
    private record Segment(String name, int order, double x, double y, double xx, double yy) {
        double fraction(double lon,double lat) {
            double k=Math.cos(Math.toRadians(y)), dx=(xx-x)*k, dy=yy-y;
            return Math.clamp((((lon-x)*k)*dx+(lat-y)*dy)/(dx*dx+dy*dy),0.0,1.0);
        }
        double distance(double lon,double lat,double t) {
            return 111320 * Math.hypot((lon-x-(xx-x)*t)*Math.cos(Math.toRadians(y)),lat-y-(yy-y)*t);
        }
    }
    private record Hit(String name,double position) {}
    private final JsonNode pavement;
    private final CityBoundary boundary;

    RoutePavement(ObjectMapper json) throws IOException {
        try (var stream = new ClassPathResource("data/sp156-pavement.json").getInputStream()) {
            pavement = json.readTree(stream);
        }
        boundary = CityBoundary.load(json);
    }

    boolean contains(double lon, double lat) {
        return boundary.contains(lon, lat);
    }

    Result inspect(JsonNode route) { return inspect(route,pavement,boundary); }
    static Result unavailable() { return new Result("unavailable",null,List.of()); }

    static Result inspect(JsonNode route, JsonNode data, CityBoundary city) {
        if (data==null || !data.path("records").isArray() || !data.path("sourceUpdatedAt").isTextual()
                || route.path("geometry").path("coordinates").size()<2) return unavailable();
        Map<String,List<Segment>> byStreet=new HashMap<>();
        int mask=0, order=0;
        boolean unnamed=false;
        for (var leg:route.path("legs")) for (var step:leg.path("steps")) {
            String name=step.path("name").asText("").strip(), key=streetKey(name);
            var coords=step.path("geometry").path("coordinates");
            if (coords.size()<2) return unavailable();
            for (int i=1;i<coords.size();i++) {
                var a=coords.get(i-1); var b=coords.get(i);
                if (!validPoint(a) || !validPoint(b)) return unavailable();
                double x=a.get(0).doubleValue(), y=a.get(1).doubleValue();
                double xx=b.get(0).doubleValue(), yy=b.get(1).doubleValue();
                if (x==xx && y==yy) continue;
                int segmentMask=city.coverage(x,y,xx,yy);
                mask |= segmentMask;
                if ((segmentMask & CityBoundary.INSIDE)==0) continue;
                if (key.isEmpty()) unnamed=true;
                else byStreet.computeIfAbsent(key,k->new ArrayList<>()).add(new Segment(name,order,x,y,xx,yy));
                order++;
            }
        }
        if ((mask & CityBoundary.INSIDE)==0) return unavailable();
        Map<String,Hit> hits=new HashMap<>();
        Map<String,String> streetKeys=new HashMap<>();
        for (var row:data.path("records")) {
            String status=row.path("status").asText("").strip().toLowerCase(Locale.ROOT);
            if (!status.equals("aberto") && !status.equals("aberta") && !status.equals("em andamento")) continue;
            String key=streetKeys.computeIfAbsent(row.path("street").asText(""),RoutePavement::streetKey);
            var candidates=byStreet.get(key);
            if (candidates==null || !row.path("latitude").isNumber() || !row.path("longitude").isNumber()) continue;
            double lat=row.get("latitude").doubleValue(), lon=row.get("longitude").doubleValue();
            if (!city.contains(lon,lat)) continue;
            double best=Double.POSITIVE_INFINITY;
            Hit closest=null;
            for (var seg:candidates) {
                double fraction=seg.fraction(lon,lat), distance=seg.distance(lon,lat,fraction);
                if (distance<=RADIUS_METERS && distance<best
                        && city.contains(seg.x+(seg.xx-seg.x)*fraction,seg.y+(seg.yy-seg.y)*fraction)) {
                    best=distance;
                    closest=new Hit(seg.name,seg.order+fraction);
                }
            }
            if (closest!=null) hits.merge(key,closest,(a,b)->a.position<=b.position ? a:b);
        }
        String coverage=mask==CityBoundary.INSIDE && !unnamed ? "full":"partial";
        return new Result(coverage,data.get("sourceUpdatedAt").asText(),hits.values().stream()
                .sorted(Comparator.comparingDouble(Hit::position).thenComparing(Hit::name)).map(Hit::name).toList());
    }
    private static boolean validPoint(JsonNode p) {
        return p.isArray() && p.size()>=2 && p.get(0).isNumber() && p.get(1).isNumber()
                && Math.abs(p.get(0).doubleValue())<=180 && Math.abs(p.get(1).doubleValue())<=90;
    }
    private static String streetKey(String s) {
        return Normalizer.normalize(s,Normalizer.Form.NFD).replaceAll("\\p{M}+","")
                .toLowerCase(Locale.ROOT).replaceAll("[^a-z0-9]+"," ").strip()
                .replaceFirst("^av\\b","avenida").replaceFirst("^r\\b","rua");
    }
}
