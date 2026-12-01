package br.com.norte.android;

import android.os.SystemClock;
import android.util.Log;
import org.json.JSONArray;
import org.json.JSONObject;
import java.net.URLEncoder;

final class AddressGeocoder {
    static final String INCOMPLETE="A oferta precisa identificar São Paulo e uma rua com número ou um local reconhecível.";
    static final String NO_MATCH="O mapa não confirmou esse endereço na capital.";
    static final String AMBIGUOUS="O mapa encontrou mais de um ponto possível.";
    static final String UNAVAILABLE="A busca de endereços está indisponível.";

    static final class Match {
        final DestinationContext.Point point;
        final String reason;
        Match(DestinationContext.Point point,String reason) { this.point=point; this.reason=reason; }
    }

    static Match lookup(CapitalAddress address,DestinationContext local,RoutePavementClient.Call call,String leg) {
        if (address==null) return new Match(null,INCOMPLETE);
        long started=SystemClock.elapsedRealtime();
        Match match;
        try {
            String path="/api/v1/places?fresh=true&q="+URLEncoder.encode(address.term,"UTF-8");
            match=select(address,local,new JSONArray(call.request(path,null)));
        } catch (Exception error) {
            if (error instanceof InterruptedException) Thread.currentThread().interrupt();
            match=new Match(null,UNAVAILABLE);
        }
        if (BuildConfig.DEBUG && !call.cancelled) {
            String outcome=match.point!=null ? "confirmado" : UNAVAILABLE.equals(match.reason) ? "indisponível" : "sem ponto confirmado";
            Log.i("NortePilot","Photon "+leg+": "+(SystemClock.elapsedRealtime()-started)+" ms ("+outcome+")");
        }
        return match;
    }

    static Match select(CapitalAddress address,DestinationContext local,JSONArray rows) throws Exception {
        OfficialShoppingCenters.Footprint lot=local.shoppingLot(address);
        DestinationContext.Point first=null;
        for (int i=0;i<rows.length();i++) {
            JSONObject candidate=rows.getJSONObject(i);
            String name=candidate.optString("name"), district=candidate.optString("district");
            if (lot!=null && CapitalAddress.key(name).equals(CapitalAddress.key(district))) continue;
            if (!address.matches(name,candidate.optString("address"),candidate.optString("city"),
                    candidate.optString("street"),lot==null ? district : address.district,candidate.optString("accuracy"))) continue;
            DestinationContext.Point point=new DestinationContext.Point(candidate.getDouble("latitude"),candidate.getDouble("longitude"));
            if (!local.contains(point) || (lot!=null && !lot.contains(point))) continue;
            if (first==null) first=point;
            else if (DestinationContext.meters(first,point)>80) return new Match(null,AMBIGUOUS);
        }
        if (first==null) return new Match(null,NO_MATCH);
        return new Match(first,lot==null ? "" : "Ponto do shopping conferido no cadastro da Prefeitura de SP (GeoSampa).");
    }
}
