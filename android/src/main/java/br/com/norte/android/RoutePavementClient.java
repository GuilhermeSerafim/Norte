package br.com.norte.android;

import android.os.Handler;
import android.os.SystemClock;
import org.json.JSONArray;
import org.json.JSONObject;
import java.io.*;
import java.net.*;
import java.nio.charset.StandardCharsets;
import java.time.LocalDate;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.*;
import java.util.concurrent.*;

final class RoutePavementClient {
    static final String UNAVAILABLE = "Dados do trajeto indisponíveis";
    static final class Result {
        final String summary, detail;
        final boolean hasRepair, partialCoverage, unavailable;
        Result(String summary,String detail,boolean hasRepair) {
            this(summary,detail,hasRepair,false);
        }
        Result(String summary,String detail,boolean hasRepair,boolean partialCoverage) {
            this(summary,detail,hasRepair,partialCoverage,false);
        }
        private Result(String summary,String detail,boolean hasRepair,boolean partialCoverage,boolean unavailable) {
            this.summary=summary;
            this.detail=detail;
            this.hasRepair=hasRepair;
            this.partialCoverage=partialCoverage;
            this.unavailable=unavailable;
        }
        private static final DateTimeFormatter DATE_BR=DateTimeFormatter.ofPattern("dd/MM/yyyy",Locale.ROOT);
        static Result unavailable() { return unavailable("Não foi possível consultar as ruas deste caminho."); }
        private static Result unavailable(String detail) { return new Result(UNAVAILABLE,detail,false,false,true); }

        String summaryForPickup(String pickup,boolean destinationConfirmed) {
            if (destinationConfirmed && unavailable && CapitalAddress.unnumberedStreetInCapital(pickup))
                return "Sem rota · embarque sem número";
            return summary;
        }
        String detailForPickup(String pickup) {
            if (!unavailable) return detail;
            if (CapitalAddress.indicatesOtherCityOrState(pickup)) {
                return "O embarque indica outra localidade. O piloto cobre apenas a cidade de São Paulo. "+detail;
            }
            if (CapitalAddress.unnumberedStreetInCapital(pickup)) {
                return "A oferta mostra a rua de embarque sem número. "+detail;
            }
            return detail;
        }

        Result withDetailForPickup(String pickup) {
            String pickupDetail=detailForPickup(pickup);
            return detail.equals(pickupDetail) ? this
                    : new Result(summary,pickupDetail,hasRepair,partialCoverage,unavailable);
        }

        static Result forRoute(boolean partial, LocalDate date, List<String> streets) {
            boolean hasRepair=!streets.isEmpty();
            String line;
            if (hasRepair) {
                String firstStreet=streets.get(0).replaceFirst("(?iu)^Avenida\\s+", "Av. ");
                if (firstStreet.matches("(?iu)^(?:Av[.]?|R[.]|Rua|Alameda|Estrada|Rodovia|Travessa|Praça|Ponte|Via|Ladeira|Marginal)\\s+.+")) {
                    line="Pedido de tapa-buraco na "+firstStreet;
                } else if (firstStreet.matches("(?iu)^(?:Viaduto|Túnel|Largo|Acesso|Beco|Retorno|Trevo|Corredor)\\s+.+")) {
                    line="Pedido de tapa-buraco no "+firstStreet;
                } else {
                    line=firstStreet+" · pedido de tapa-buraco";
                }
            } else {
                line="Nenhum pedido de tapa-buraco";
            }
            boolean stale=date.isBefore(LocalDate.now(ZoneId.of("America/Sao_Paulo")).minusDays(45));

            String detail;
            if (hasRepair) {
                detail="Pediram conserto em "+streets.size()+(streets.size()==1 ? " via." : " vias.");
                detail+="\n• "+String.join("\n• ",streets);
            } else {
                detail=partial ? "Nenhum pedido de conserto nos trechos consultados." : "Nenhum pedido de conserto registrado neste caminho.";
            }
            if (partial) detail+="\nFaltam dados em parte do caminho.";
            detail+="\nPrefeitura de SP (SP156) · base atualizada em "+date.format(DATE_BR)+(stale ? " · base antiga" : "");
            return new Result(line,detail,hasRepair,partial);
        }
    }
    interface Listener {
        void destination(AddressGeocoder.Match match);
        void received(Result result);
    }
    private final ExecutorService workers=Executors.newFixedThreadPool(2);
    private final Handler main;
    private Call active;

    RoutePavementClient(Handler main) { this.main=main; }
    void fetch(CapitalAddress pickup,CapitalAddress destination,DestinationContext local,int timeout,Listener listener) {
        fetch(pickup,destination,local,timeout,null,listener);
    }

    /** Reuses a destination already confirmed for this offer. */
    void fetch(CapitalAddress pickup,CapitalAddress destination,DestinationContext local,int timeout,
               AddressGeocoder.Match knownDestinationMatch,Listener listener) {
        cancel();
        Call call=new Call(timeout); active=call;
        call.work=workers.submit(()->{
            AddressGeocoder.Match to=knownDestinationMatch!=null && knownDestinationMatch.point!=null
                    ? knownDestinationMatch : AddressGeocoder.lookup(destination,local,call,"destino");
            post(call,()->listener.destination(to));
            if (to.point==null) {
                post(call,()->listener.received(Result.unavailable("Destino sem localização confirmada.")));
                return;
            }
            AddressGeocoder.Match from=AddressGeocoder.lookup(pickup,local,call,"embarque");
            if (from.point==null) {
                post(call,()->listener.received(Result.unavailable("Embarque sem localização confirmada. "+from.reason)));
                return;
            }
            Result result=Result.unavailable();
            try {
                String body=new JSONObject().put("fromLat",from.point.lat).put("fromLon",from.point.lon)
                        .put("toLat",to.point.lat).put("toLon",to.point.lon).toString();
                result=parse(new JSONObject(call.request("/api/v1/route/pavement",body)));
            } catch(Exception ignored) { /* No pavement result. */ }
            final Result ready=result;
            post(call,()->listener.received(ready));
        });
    }
    private void post(Call call,Runnable callback) {
        main.post(()->{ if (active==call && !call.cancelled) callback.run(); });
    }
    private static Result parse(JSONObject json) throws Exception {
        String coverage=json.getString("coverage");
        if (!coverage.equals("full") && !coverage.equals("partial")) return Result.unavailable();
        LocalDate date=LocalDate.parse(json.getString("sourceDate"));
        JSONArray rows=json.getJSONArray("streets");
        List<String> streets=new ArrayList<>();
        for(int i=0;i<rows.length();i++) {
            String street=rows.getString(i).trim();
            if(street.isEmpty()) return Result.unavailable();
            streets.add(street);
        }
        return Result.forRoute(coverage.equals("partial"),date,streets);
    }
    static final class Call {
        private final long deadline;
        volatile HttpURLConnection connection;
        volatile boolean cancelled;
        Future<?> work;
        Call(int budget) { deadline=SystemClock.elapsedRealtime()+budget; }
        private int remaining() throws IOException {
            long left=deadline-SystemClock.elapsedRealtime();
            if (cancelled || Thread.currentThread().isInterrupted() || left<=0) throw new InterruptedIOException();
            return (int)left;
        }
        String request(String path,String body) throws Exception {
            // The map API spaces uncached searches by 1.1 seconds.
            for (int attempt=0;;attempt++) {
                int timeout=remaining();
                HttpURLConnection http=(HttpURLConnection)new URL(BuildConfig.ROUTE_API_BASE+path).openConnection();
                connection=http;
                try {
                    remaining();
                    http.setInstanceFollowRedirects(false);
                    http.setUseCaches(false);
                    http.setConnectTimeout(timeout);
                    http.setReadTimeout(timeout);
                    if (body!=null) {
                        http.setRequestMethod("POST");
                        http.setDoOutput(true);
                        http.setRequestProperty("Content-Type","application/json");
                        byte[] bytes=body.getBytes(StandardCharsets.UTF_8);
                        http.setFixedLengthStreamingMode(bytes.length);
                        try (OutputStream out=http.getOutputStream()) { out.write(bytes); }
                    }
                    int status=http.getResponseCode();
                    if (status==200) {
                        try (BufferedReader reader=new BufferedReader(new InputStreamReader(http.getInputStream(),StandardCharsets.UTF_8))) {
                            StringBuilder text=new StringBuilder();
                            char[] buffer=new char[2048];
                            int count;
                            while ((count=reader.read(buffer))!=-1) {
                                remaining();
                                if (text.length()+count>65536) throw new IOException("Resposta longa");
                                text.append(buffer,0,count);
                            }
                            return text.toString();
                        }
                    }
                    if (status!=429 || body!=null || attempt!=0 || remaining()<=1150) throw new IOException("HTTP "+status);
                } finally { http.disconnect(); connection=null; }
                Thread.sleep(1150);
            }
        }
    }
    void cancel() {
        Call call=active; active=null;
        if(call==null)return;
        call.cancelled=true;
        call.work.cancel(true);
        HttpURLConnection connection=call.connection;
        if(connection!=null) workers.execute(connection::disconnect);
    }
    void close() { cancel(); workers.shutdown(); }
}
