package br.com.norte.android;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.Collections;
import java.util.HashMap;
import java.util.Map;
import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

/** Municipal shopping-center lots paired with their covering administrative district. */
final class OfficialShoppingCenters {
    private final Map<String,Footprint> places;
    private OfficialShoppingCenters(Map<String,Footprint> places) { this.places=places; }

    static OfficialShoppingCenters load(DestinationContext.Assets assets) {
        Map<String,Footprint> places=new HashMap<>();
        try (BufferedReader input=new BufferedReader(new InputStreamReader(assets.open("official-malls.json"),StandardCharsets.UTF_8))) {
            StringBuilder json=new StringBuilder();
            char[] block=new char[8192];
            for (int n; (n=input.read(block))!=-1;) json.append(block,0,n);
            JSONObject source=new JSONObject(json.toString());
            if (source.getInt("schemaVersion")!=1) throw new IOException("Unsupported shopping-center asset");
            JSONArray features=source.getJSONArray("features");
            for (int i=0;i<features.length();i++) {
                JSONObject feature=features.getJSONObject(i);
                if (feature.isNull("district")) continue;
                String key=key(feature.getString("name"),feature.getString("district"));
                // Two separate municipal features with the same name and district cannot identify one lot.
                if (places.containsKey(key)) places.put(key,null);
                else places.put(key,new Footprint(feature.getJSONArray("polygons")));
            }
        } catch (IOException | JSONException invalid) {
            // Other address lookups and local history still work without this optional source.
            return new OfficialShoppingCenters(Collections.emptyMap());
        }
        return new OfficialShoppingCenters(places);
    }

    Footprint find(CapitalAddress address) {
        return places.get(key(address.term,address.district));
    }

    private static String key(String name,String district) {
        return CapitalAddress.key(name)+"\n"+CapitalAddress.key(district);
    }

    static final class Footprint {
        private final double[][][] polygons;

        Footprint(JSONArray parts) throws JSONException {
            polygons=new double[parts.length()][][];
            for (int p=0;p<polygons.length;p++) {
                JSONArray rings=parts.getJSONArray(p);
                if (rings.length()==0) throw new JSONException("Missing outer ring");
                polygons[p]=new double[rings.length()][];
                for (int r=0;r<rings.length();r++) {
                    JSONArray coords=rings.getJSONArray(r);
                    if (coords.length()<4) throw new JSONException("Incomplete ring");
                    double[] ring=new double[2*coords.length()];
                    for (int j=0;j<coords.length();j++) {
                        JSONArray xy=coords.getJSONArray(j);
                        ring[2*j]=xy.getDouble(0);
                        ring[2*j+1]=xy.getDouble(1);
                    }
                    if (ring[0]!=ring[ring.length-2] || ring[1]!=ring[ring.length-1])
                        throw new JSONException("Open ring");
                    polygons[p][r]=ring;
                }
            }
        }

        boolean contains(DestinationContext.Point point) {
            for (double[][] polygon : polygons) {
                if (position(polygon[0],point)!=1) continue;
                boolean interior=true;
                for (int r=1;r<polygon.length;r++) {
                    if (position(polygon[r],point)!=0) { interior=false; break; }
                }
                if (interior) return true;
            }
            return false;
        }

        // Even/odd ray crossing. Points on the edge do not establish lot membership.
        private static int position(double[] ring,DestinationContext.Point point) {
            boolean inside=false;
            double x=point.lon, y=point.lat;
            for (int b=2;b<ring.length;b+=2) {
                double ax=ring[b-2], ay=ring[b-1], bx=ring[b], by=ring[b+1];
                double cross=(bx-ax)*(y-ay)-(by-ay)*(x-ax);
                if (Math.abs(cross)<=1e-14 && x>=Math.min(ax,bx) && x<=Math.max(ax,bx)
                        && y>=Math.min(ay,by) && y<=Math.max(ay,by)) return -1;
                if ((ay>y)!=(by>y) && x<(bx-ax)*(y-ay)/(by-ay)+ax) inside=!inside;
            }
            return inside ? 1 : 0;
        }
    }
}
