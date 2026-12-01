package br.com.norte.android;

import android.content.Context;
import java.io.ByteArrayInputStream;
import java.nio.charset.StandardCharsets;
import org.json.JSONArray;
import org.json.JSONObject;

final class OfficialDistrictCheck {
    private static final String NAME="Shopping de Teste";
    private static final String QUALIFIER="Distrito de Teste";
    private static final String RING="[[-46.656,-23.563],[-46.650,-23.563],[-46.650,-23.556],[-46.656,-23.556],[-46.656,-23.563]]";
    private static final String HOLE="[[-46.655,-23.562],[-46.654,-23.562],[-46.654,-23.561],[-46.655,-23.561],[-46.655,-23.562]]";
    private static final String OTHER="[[-46.648,-23.559],[-46.647,-23.559],[-46.647,-23.558],[-46.648,-23.558],[-46.648,-23.559]]";
    private static final String FEATURE="{\"name\":\"shopping de teste\",\"district\":\"distrito de teste\",\"polygons\":[["+RING+","+HOLE+"],["+OTHER+"]]}";

    static void run(Context context) throws Exception {
        CapitalAddress address=CapitalAddress.read(NAME+", "+QUALIFIER+", São Paulo");
        DestinationContext local=withFeatures(context,FEATURE);
        JSONObject inside=row(-46.653,-23.56), outside=row(-46.66,-23.56);
        JSONObject inHole=row(-46.6545,-23.5615), insideOther=row(-46.6475,-23.5585);
        JSONObject road=row(-46.653,-23.56).put("accuracy","Trecho de via");
        JSONArray rows=new JSONArray().put(outside).put(inHole).put(road).put(inside);
        AddressGeocoder.Match verified=AddressGeocoder.select(address,local,rows);
        if (verified.point==null || verified.point.lon!=inside.getDouble("longitude"))
            throw new AssertionError("Local interno ao shopping no distrito oficial deve ser confirmado");
        if (AddressGeocoder.select(address,local,new JSONArray().put(insideOther)).point==null)
            throw new AssertionError("Segundo polígono do shopping ignorado");
        if (!AddressGeocoder.AMBIGUOUS.equals(AddressGeocoder.select(address,local,rows.put(insideOther)).reason))
            throw new AssertionError("Pontos internos distantes não podem ser unificados");
        for (JSONObject invalid : new JSONObject[]{outside,inHole,road,row(-46.653,-23.56).put("name","Outro Shopping"),
                row(-46.653,-23.56).put("city","Outro Município"),row(-46.653,-23.56).put("street","")}) {
            if (AddressGeocoder.select(address,local,new JSONArray().put(invalid)).point!=null)
                throw new AssertionError("Candidato sem as evidências necessárias");
        }
        if (AddressGeocoder.select(CapitalAddress.read(NAME+", Outro Distrito, São Paulo"),local,new JSONArray().put(inside)).point!=null
                || AddressGeocoder.select(address,withFeatures(context,FEATURE+","+FEATURE),new JSONArray().put(inside)).point!=null)
            throw new AssertionError("Distrito diferente ou nome ambíguo no cadastro");
    }

    private static DestinationContext withFeatures(Context context,String features) throws Exception {
        byte[] bytes=("{\"schemaVersion\":1,\"features\":["+features+"]}").getBytes(StandardCharsets.UTF_8);
        return new DestinationContext(name->name.equals("official-malls.json")
                ? new ByteArrayInputStream(bytes) : context.getAssets().open(name));
    }

    private static JSONObject row(double lon,double lat) throws Exception {
        return new JSONObject().put("name",NAME).put("street","Rua de Teste").put("city","São Paulo")
                .put("district","Bairro do mapa").put("accuracy","Local sem número informado")
                .put("latitude",lat).put("longitude",lon);
    }
}
