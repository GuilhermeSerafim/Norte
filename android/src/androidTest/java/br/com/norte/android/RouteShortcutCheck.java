package br.com.norte.android;

import android.content.Context;
import android.os.Handler;
import android.os.Looper;
import java.io.BufferedReader;
import java.io.EOFException;
import java.io.InputStreamReader;
import java.io.OutputStream;
import java.net.InetAddress;
import java.net.ServerSocket;
import java.net.Socket;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import org.json.JSONArray;
import org.json.JSONObject;

final class RouteShortcutCheck {
    private static final String PICKUP="/api/v1/places?fresh=true&q=Rua+Augusta+1500";
    private static final String DESTINATION="/api/v1/places?fresh=true&q=Avenida+Paulista+1578";
    private static final String PAVEMENT="/api/v1/route/pavement";
    private static final String PAULISTA="[{\"name\":\"MASP\",\"address\":\"Avenida Paulista, 1578\","
            +"\"street\":\"Avenida Paulista\",\"city\":\"São Paulo\","
            +"\"accuracy\":\"Número encontrado na base\",\"latitude\":-23.5615,\"longitude\":-46.6560}]";
    private static final String AUGUSTA="[{\"address\":\"Rua Augusta, 1500\","
            +"\"street\":\"Rua Augusta\",\"city\":\"São Paulo\",\"latitude\":-23.5536,\"longitude\":-46.6547}]";
    private static final String REPAIR="{\"coverage\":\"full\",\"sourceDate\":\"2026-11-30\",\"streets\":[\"Rua do Teste\"]}";
    private static final String LANDMARK_NAME="Shopping Horizonte de Papel";
    private static final String DISTRICT="Bairro das Nuvens";
    private static final String LANDMARK_PATH="/api/v1/places?fresh=true&q=Shopping+Horizonte+de+Papel";

    static void run(Context context) throws Exception {
        if (!"http://localhost:8080".equals(BuildConfig.ROUTE_API_BASE))
            throw new AssertionError("Run with the default pilot API origin");
        DestinationContext local=new DestinationContext(context.getAssets()::open);
        CapitalAddress from=CapitalAddress.read("Rua Augusta, 1500, São Paulo - SP");
        CapitalAddress to=CapitalAddress.read("Avenida Paulista, 1578, São Paulo - SP");
        List<String> requests=Collections.synchronizedList(new ArrayList<>());
        List<String> routeBodies=Collections.synchronizedList(new ArrayList<>());
        try (ServerSocket server=new ServerSocket(8080,8,InetAddress.getByName("127.0.0.1"))) {
            Thread responder=new Thread(()->serve(server,requests,routeBodies));
            responder.setDaemon(true);
            responder.start();
            checkRoute(from,to,local,false,null,false);
            if (!requests.equals(Collections.singletonList(DESTINATION)))
                throw new AssertionError("Only the unconfirmed destination should be queried: "+requests);
            AddressGeocoder.Match knownDestination=checkRoute(from,to,local,true,null,false);
            if (!requests.equals(Arrays.asList(DESTINATION,DESTINATION,DESTINATION,PICKUP)))
                throw new AssertionError("Expected fresh destination retry and pickup lookup: "+requests);
            checkRoute(from,to,local,true,knownDestination,true);
            if (!requests.equals(Arrays.asList(DESTINATION,DESTINATION,DESTINATION,PICKUP,PICKUP,PAVEMENT)))
                throw new AssertionError("Expected only a fresh pickup lookup and a route with the known destination: "+requests);
            if (routeBodies.size()!=1) throw new AssertionError("Expected one pavement POST");
            JSONObject body=new JSONObject(routeBodies.get(0));
            if (body.getDouble("fromLat")!=-23.5536 || body.getDouble("fromLon")!=-46.6547
                    || body.getDouble("toLat")!=-23.5615 || body.getDouble("toLon")!=-46.6560)
                throw new AssertionError("Pavement request used unexpected coordinates");
            checkQualifiedPlace(local,requests,routeBodies);
        }
    }

    private static void checkQualifiedPlace(DestinationContext local,List<String> requests,List<String> routeBodies) throws Exception {
        String card="UberX\nR$ 21,13\nA 2 min (1 km)\nR. do Lápis Azul, "+DISTRICT+",\nSão Paulo\n"
                +"Viagem de 8 min (3 km)\n"+LANDMARK_NAME+", "+DISTRICT+", São\nPaulo\nAceitar";
        DriverOffer.Addresses addresses=DriverOffer.addresses(card);
        OfferSession session=new OfferSession();
        long token=session.observe(addresses.pickup,addresses.destination,2113,0);
        if (!session.start(token,1) || session.pickupPlace!=null || session.destinationPlace==null)
            throw new AssertionError("Expected a qualified destination and a numberless pickup");
        int start=requests.size(), posts=routeBodies.size();
        checkRoute(session.pickupPlace,session.destinationPlace,local,true,null,false);
        if (session.assess(addresses.pickup,addresses.destination,2113)!=OfferSession.Decision.SAME
                || session.start(token,2) || !requests.subList(start,requests.size()).equals(Collections.singletonList(LANDMARK_PATH))
                || routeBodies.size()!=posts) throw new AssertionError("Repeated or imprecise offer triggered extra work");

        // Use a fresh, numbered control through the same offer parser and route client.
        addresses=DriverOffer.addresses(card.replace("R. do Lápis Azul, "+DISTRICT,"Rua do Lápis Azul, 514, "+DISTRICT));
        CapitalAddress from=CapitalAddress.read(addresses.pickup),to=CapitalAddress.read(addresses.destination);
        checkRoute(from,to,local,true,null,true);
        if (!requests.subList(start+1,requests.size()).equals(Arrays.asList(LANDMARK_PATH,
                "/api/v1/places?fresh=true&q=Rua+do+L%C3%A1pis+Azul+514",PAVEMENT)) || routeBodies.size()!=posts+1)
            throw new AssertionError("Expected exactly two lookups and a route for the precise pair");
        JSONObject actual=new JSONObject(routeBodies.get(posts)), control=new JSONObject(routeBodies.get(0));
        for (String field : Arrays.asList("fromLat","fromLon","toLat","toLon")) {
            if (actual.getDouble(field)!=control.getDouble(field))
                throw new AssertionError("Route endpoints differ from the verified control points");
        }

        JSONObject candidate=landmarkRow();
        JSONObject second=new JSONObject(candidate.toString()).put("latitude",candidate.getDouble("latitude")+0.002);
        JSONArray distinct=new JSONArray().put(candidate).put(second);
        if (!AddressGeocoder.AMBIGUOUS.equals(AddressGeocoder.select(to,local,distinct).reason))
            throw new AssertionError("Two distinct qualified landmarks should be ambiguous");
        candidate.put("district","Outro Bairro");
        second.put("district","Outro Bairro");
        distinct.put(new JSONObject(landmarkRow().toString()).put("accuracy","Trecho de via"));
        if (!AddressGeocoder.NO_MATCH.equals(AddressGeocoder.select(to,local,distinct).reason))
            throw new AssertionError("Neither conflicting districts nor a road segment confirm the landmark");
    }

    private static JSONObject landmarkRow() throws org.json.JSONException {
        return new JSONArray(PAULISTA).getJSONObject(0).put("name",LANDMARK_NAME).put("district",DISTRICT);
    }

    private static AddressGeocoder.Match checkRoute(CapitalAddress from,CapitalAddress to,DestinationContext local,
                                                     boolean confirmed,AddressGeocoder.Match knownDestination,boolean repair) throws Exception {
        Handler main=new Handler(Looper.getMainLooper());
        RoutePavementClient client=new RoutePavementClient(main);
        CountDownLatch done=new CountDownLatch(1);
        AddressGeocoder.Match[] match=new AddressGeocoder.Match[1];
        RoutePavementClient.Result[] result=new RoutePavementClient.Result[1];
        boolean[] destinationFirst=new boolean[1];
        RoutePavementClient.Listener listener=new RoutePavementClient.Listener() {
            public void destination(AddressGeocoder.Match found) { match[0]=found; }
            public void received(RoutePavementClient.Result found) {
                destinationFirst[0]=match[0]!=null;
                result[0]=found;
                done.countDown();
            }
        };
        main.post(()->{
            if (knownDestination==null) client.fetch(from,to,local,6000,listener);
            else client.fetch(from,to,local,6000,knownDestination,listener);
        });
        try {
            if (!done.await(8,TimeUnit.SECONDS)) throw new AssertionError("No route result");
            if (!destinationFirst[0] || (match[0].point!=null)!=confirmed)
                throw new AssertionError("Unexpected destination confirmation");
            if (knownDestination!=null && match[0]!=knownDestination)
                throw new AssertionError("Expected the original destination in the callback");
            if (confirmed && !DestinationPresentation.from(local.safetyAt(match[0].point),match[0],
                    to.term,false,true).hasHistory)
                throw new AssertionError("Pickup failure hid the destination history");
            if (repair) {
                if (!result[0].hasRepair || !result[0].detail.contains("Rua do Teste"))
                    throw new AssertionError("Expected the route to report the repair");
                return match[0];
            }
            String detail=confirmed ? "Embarque sem localização confirmada." : "Destino sem localização confirmada.";
            if (!RoutePavementClient.UNAVAILABLE.equals(result[0].summary) || !result[0].detail.startsWith(detail))
                throw new AssertionError("Unexpected route result: "+result[0].detail);
            return match[0];
        } finally { main.post(client::close); }
    }

    private static void serve(ServerSocket server,List<String> requests,List<String> routeBodies) {
        while (!server.isClosed()) {
            try (Socket socket=server.accept()) {
                BufferedReader reader=new BufferedReader(new InputStreamReader(socket.getInputStream(),StandardCharsets.US_ASCII));
                String[] request=reader.readLine().split(" ");
                int contentLength=0;
                for (String line=reader.readLine(); !line.isEmpty(); line=reader.readLine()) {
                    if (line.regionMatches(true,0,"Content-Length:",0,15))
                        contentLength=Integer.parseInt(line.substring(15).trim());
                }
                if (PAVEMENT.equals(request[1]) && "POST".equals(request[0])) {
                    char[] payload=new char[contentLength];
                    for (int offset=0;offset<payload.length;) {
                        int count=reader.read(payload,offset,payload.length-offset);
                        if (count<0) throw new EOFException("Incomplete pavement request");
                        offset+=count;
                    }
                    routeBodies.add(new String(payload));
                }
                requests.add(request[1]);
                int attempt=requests.size();
                String status=attempt==2 ? "429 Too Many Requests" : "200 OK";
                String response="[]";
                if (attempt==3) response=PAULISTA;
                else if (attempt==5) response=AUGUSTA;
                else if (PAVEMENT.equals(request[1])) response=REPAIR;
                else if (LANDMARK_PATH.equals(request[1])) response=new JSONArray().put(landmarkRow()).toString();
                else if (request[1].equals("/api/v1/places?fresh=true&q=Rua+do+L%C3%A1pis+Azul+514")) {
                    JSONObject row=new JSONArray(AUGUSTA).getJSONObject(0).put("street","Rua do Lápis Azul")
                            .put("address","Rua do Lápis Azul, 514").put("district",DISTRICT);
                    response=new JSONArray().put(row).toString();
                }
                byte[] body=response.getBytes(StandardCharsets.UTF_8);
                OutputStream output=socket.getOutputStream();
                output.write(("HTTP/1.1 "+status+"\r\nContent-Length: "+body.length
                        +"\r\nConnection: close\r\n\r\n").getBytes(StandardCharsets.US_ASCII));
                output.write(body);
            } catch (java.io.IOException | org.json.JSONException error) {
                if (!server.isClosed()) throw new AssertionError(error);
            }
        }
    }
}
