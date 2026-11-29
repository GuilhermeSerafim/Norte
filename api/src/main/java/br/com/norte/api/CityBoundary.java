package br.com.norte.api;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.springframework.core.io.ClassPathResource;
import java.awt.geom.Line2D;
import java.awt.geom.Path2D;
import java.io.IOException;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

final class CityBoundary {
    static final int INSIDE = 1, OUTSIDE = 2;
    private final Path2D.Double shape = new Path2D.Double(Path2D.WIND_EVEN_ODD);
    private final List<Line2D.Double> edges = new ArrayList<>();

    static CityBoundary load(ObjectMapper json) throws IOException {
        try (var stream = new ClassPathResource("data/sao-paulo-limite.geojson").getInputStream()) {
            return new CityBoundary(json.readTree(stream).path("features").path(0).path("geometry"));
        }
    }

    CityBoundary(JsonNode geometry) {
        if ("Polygon".equals(geometry.path("type").asText())) polygon(geometry.path("coordinates"));
        else if ("MultiPolygon".equals(geometry.path("type").asText()))
            geometry.path("coordinates").forEach(this::polygon);
        if (edges.isEmpty()) throw new IllegalArgumentException("Contorno municipal vazio");
    }
    private void polygon(JsonNode rings) {
        for (JsonNode ring : rings) {
            double lastX=0, lastY=0;
            for (int i=0; i<ring.size(); i++) {
                double x=ring.get(i).get(0).doubleValue(), y=ring.get(i).get(1).doubleValue();
                if (i==0) shape.moveTo(x,y);
                else {
                    shape.lineTo(x,y);
                    edges.add(new Line2D.Double(lastX,lastY,x,y));
                }
                lastX=x; lastY=y;
            }
            shape.closePath();
        }
    }

    boolean contains(double lon,double lat) { return shape.contains(lon,lat); }

    // Classify every interval delimited by a boundary crossing, including municipal holes.
    int coverage(double x,double y,double xx,double yy) {
        double dx=xx-x, dy=yy-y;
        List<Double> cuts = new ArrayList<>();
        cuts.add(0.0); cuts.add(1.0);
        for (var edge : edges) {
            if (!edge.intersectsLine(x,y,xx,yy)) continue;
            double ex=edge.x2-edge.x1, ey=edge.y2-edge.y1, divisor=dx*ey-dy*ex;
            if (divisor==0) continue;
            double t=((edge.x1-x)*ey-(edge.y1-y)*ex)/divisor;
            if (t>0 && t<1) cuts.add(t);
        }
        Collections.sort(cuts);
        int mask=0;
        for (int i=1;i<cuts.size();i++) {
            if (cuts.get(i).equals(cuts.get(i-1))) continue;
            double t=(cuts.get(i-1)+cuts.get(i))/2;
            mask |= contains(x+t*dx,y+t*dy) ? INSIDE : OUTSIDE;
        }
        return mask;
    }
}
