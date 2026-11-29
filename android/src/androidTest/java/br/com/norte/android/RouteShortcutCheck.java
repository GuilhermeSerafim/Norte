package br.com.norte.android;

import android.content.Context;
import android.os.Handler;
import android.os.Looper;
import java.io.BufferedReader;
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

final class RouteShortcutCheck {
    private static final String PICKUP="/api/v1/places?fresh=true&q=Rua+Augusta+1500";
    private static final String DESTINATION="/api/v1/places?fresh=true&q=Avenida+Paulista+1578";
    private static final String PAULISTA="[{\"name\":\"MASP\",\"address\":\"Avenida Paulista, 1578\","
            +"\"street\":\"Avenida Paulista\",\"city\":\"São Paulo\","
            +"\"accuracy\":\"Número encontrado na base\",\"latitude\":-23.5615,\"longitude\":-46.6560}]";

    static void run(Context context) throws Exception {
        if (!"http://localhost:8080".equals(BuildConfig.ROUTE_API_BASE))
            throw new AssertionError("Run with the default pilot API origin");
        DestinationContext local=new DestinationContext(context.getAssets()::open);
        CapitalAddress from=CapitalAddress.read("Rua Augusta, 1500, São Paulo - SP");
        CapitalAddress to=CapitalAddress.read("Avenida Paulista, 1578, São Paulo - SP");
        List<String> requests=Collections.synchronizedList(new ArrayList<>());
        try (ServerSocket server=new ServerSocket(8080,8,InetAddress.getByName("127.0.0.1"))) {
            Thread responder=new Thread(()->serve(server,requests));
            responder.setDaemon(true);
            responder.start();
            checkRoute(from,to,local,false);
            if (!requests.equals(Collections.singletonList(DESTINATION)))
                throw new AssertionError("Only the unconfirmed destination should be queried: "+requests);
            checkRoute(from,to,local,true);
            if (!requests.equals(Arrays.asList(DESTINATION,DESTINATION,DESTINATION,PICKUP)))
                throw new AssertionError("Expected fresh destination retry and pickup lookup: "+requests);
        }
    }

    private static void checkRoute(CapitalAddress from,CapitalAddress to,DestinationContext local,
                                   boolean confirmed) throws Exception {
        Handler main=new Handler(Looper.getMainLooper());
        RoutePavementClient client=new RoutePavementClient(main);
        CountDownLatch done=new CountDownLatch(1);
        AddressGeocoder.Match[] match=new AddressGeocoder.Match[1];
        RoutePavementClient.Result[] result=new RoutePavementClient.Result[1];
        main.post(()->client.fetch(from,to,local,6000,new RoutePavementClient.Listener() {
            public void destination(AddressGeocoder.Match found) { match[0]=found; }
            public void received(RoutePavementClient.Result found) { result[0]=found; done.countDown(); }
        }));
        try {
            if (!done.await(8,TimeUnit.SECONDS)) throw new AssertionError("No route result");
            if (match[0]==null || (match[0].point!=null)!=confirmed)
                throw new AssertionError("Unexpected destination confirmation");
            if (confirmed && !DestinationPresentation.from(local.safetyAt(match[0].point),match[0],
                    to.term,false,true).hasHistory)
                throw new AssertionError("Pickup failure hid the destination history");
            String detail=confirmed ? "Embarque sem localização confirmada." : "Destino sem localização confirmada.";
            if (!RoutePavementClient.UNAVAILABLE.equals(result[0].summary) || !result[0].detail.startsWith(detail))
                throw new AssertionError("Unexpected route result: "+result[0].detail);
        } finally { main.post(client::close); }
    }

    private static void serve(ServerSocket server,List<String> requests) {
        while (!server.isClosed()) {
            try (Socket socket=server.accept()) {
                BufferedReader reader=new BufferedReader(new InputStreamReader(socket.getInputStream(),StandardCharsets.US_ASCII));
                String path=reader.readLine().split(" ")[1];
                while (!reader.readLine().isEmpty()) { /* Consume the request headers. */ }
                requests.add(path);
                int attempt=requests.size();
                String status=attempt==2 ? "429 Too Many Requests" : "200 OK";
                byte[] body=(attempt==3 ? PAULISTA : "[]").getBytes(StandardCharsets.UTF_8);
                OutputStream output=socket.getOutputStream();
                output.write(("HTTP/1.1 "+status+"\r\nContent-Length: "+body.length
                        +"\r\nConnection: close\r\n\r\n").getBytes(StandardCharsets.US_ASCII));
                output.write(body);
            } catch (java.io.IOException error) {
                if (!server.isClosed()) throw new AssertionError(error);
            }
        }
    }
}
