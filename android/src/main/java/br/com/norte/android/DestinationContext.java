package br.com.norte.android;

import java.io.*;
import java.text.Normalizer;
import java.time.LocalDate;
import java.time.YearMonth;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.*;

final class DestinationContext {
    static volatile DestinationContext cached;
    static volatile boolean loadFailed;
    private static boolean loading;
    static synchronized void warm(Assets assets) {
        if (cached != null || loading) return;
        loading=true; loadFailed=false;
        new Thread(()->{
            DestinationContext local;
            try {
                local = new DestinationContext(assets);
                cached = local;
            } catch (IOException | RuntimeException error) {
                loadFailed = true;
                return;
            } finally {
                synchronized (DestinationContext.class) { loading = false; }
            }
            local.shoppingCenters();
        },"base-territorial").start();
    }
    static final String UNKNOWN = "Histórico do destino indisponível";
    static String unknownSummary(String address) {
        String line=address.trim().replaceAll("\\s+"," ");
        if(line.length()>90) line=line.substring(0,89)+"…";
        return line.isEmpty() ? UNKNOWN : line+"\n"+UNKNOWN;
    }
    private final Assets assets;
    private OfficialShoppingCenters shoppingCenters;
    private boolean shoppingCentersLoaded;

    OfficialShoppingCenters.Footprint shoppingLot(CapitalAddress address) {
        if (!address.number.isEmpty() || address.district.isEmpty()) return null;
        OfficialShoppingCenters catalog = shoppingCenters();
        return catalog == null ? null : catalog.find(address);
    }

    private synchronized OfficialShoppingCenters shoppingCenters() {
        if (!shoppingCentersLoaded) {
            try {
                shoppingCenters = OfficialShoppingCenters.load(assets);
            } catch (RuntimeException error) {
                // An optional catalog failure does not invalidate the boundary or SSP data.
            }
            shoppingCentersLoaded = true;
        }
        return shoppingCenters;
    }

    private final List<double[]> boundary = new ArrayList<>();
    private final List<Cell> counts = new ArrayList<>();
    private final String period;
    private final LocalDate periodEnd;
    private static final DateTimeFormatter MONTH=DateTimeFormatter.ofPattern("MMMM",new Locale("pt","BR"));
    private Point lastPoint;
    private Safety lastSafety;

    static class Point {
        final double lat, lon;
        Point(double lat, double lon) { this.lat = lat; this.lon = lon; }
    }

    private static final class Cell extends Point {
        final int robberies, thefts, unknownHour;
        Cell(DataInputStream in) throws IOException {
            super(in.readDouble(), in.readDouble());
            robberies = in.readInt();
            thefts = in.readInt();
            unknownHour = in.readInt();
        }
    }

    static final class Safety {
        final int robberies, thefts, unknownHour;
        final String period;
        final LocalDate periodEnd;
        Safety(int robberies, int thefts, int unknownHour, String period, LocalDate periodEnd) {
            this.robberies = robberies; this.thefts = thefts; this.unknownHour = unknownHour;
            this.period = period; this.periodEnd = periodEnd;
        }

        boolean hasVehicleRecords() {
            return robberies>0 || thefts>0;
        }

        String summary() {
            String radius=" · até 1 km";
            if (!hasVehicleRecords()) return "Sem registros de roubo ou furto de veículos"+radius;

            StringJoiner records=new StringJoiner(" · ");
            if (robberies>0) records.add(quantity(robberies,"roubo"));
            if (thefts>0) records.add(quantity(thefts,"furto"));
            return records+"\nVeículos · histórico até 1 km";
        }

        String detail() {
            String counts="Nenhum roubo ou furto de veículo registrado.";
            if (hasVehicleRecords()) {
                String robbery=robberies==0 ? "Nenhum roubo" : quantity(robberies,"roubo");
                String theft=thefts==0 ? "nenhum furto" : quantity(thefts,"furto");
                counts=robbery+" e "+theft+(robberies+thefts==1 ? " de veículo." : " de veículos.");
            }
            return counts+"\nSegurança Pública de SP (SSP) · "+period+(isStale() ? " · base antiga" : "");
        }

        private static String quantity(int count,String noun) {
            return count+" "+noun+(count==1 ? "" : "s");
        }

        private boolean isStale() {
            return periodEnd.isBefore(LocalDate.now(ZoneId.of("America/Sao_Paulo")).minusDays(60));
        }
    }

    interface Assets { InputStream open(String name) throws IOException; }
    DestinationContext(Assets assets) throws IOException {
        this.assets=assets;
        try (DataInputStream in = binary(assets,"boundary.bin")) {
            for (int rings=in.readInt(); rings>0; rings--) {
                double[] ring=new double[2*in.readInt()];
                for (int i=0;i<ring.length;i++) ring[i]=in.readDouble();
                boundary.add(ring);
            }
        }
        try (DataInputStream in = binary(assets,"counts.bin")) {
            for (int remaining=in.readInt(); remaining>0; remaining--) counts.add(new Cell(in));
        }
        try (BufferedReader reader = open(assets,"dates.tsv")) {
            String[] dates = reader.readLine().split("\t");
            YearMonth start=YearMonth.parse(dates[0]), end=YearMonth.parse(dates[1]);
            period=formatPeriod(start,end);
            periodEnd=end.atEndOfMonth();
        }
    }

    static String formatPeriod(YearMonth start, YearMonth end) {
        String last=end.format(MONTH)+" de "+end.getYear();
        if (start.equals(end)) return last;
        String first=start.format(MONTH);
        if (start.getYear()!=end.getYear()) first+=" de "+start.getYear();
        return first+" a "+last;
    }

    private static BufferedReader open(Assets assets,String name) throws IOException {
        return new BufferedReader(new InputStreamReader(assets.open(name),"UTF-8"));
    }

    private static DataInputStream binary(Assets assets,String name) throws IOException {
        return new DataInputStream(new BufferedInputStream(assets.open(name),32768));
    }

    static String normalize(String address) {
        return Normalizer.normalize(address, Normalizer.Form.NFD).replaceAll("\\p{M}+", "")
                .toLowerCase(Locale.ROOT).replaceAll("[^a-z0-9]+", " ").trim()
                .replaceFirst("^av\\b", "avenida").replaceFirst("^r\\b", "rua");
    }

    boolean contains(Point p) {
        boolean inside=false;
        for (double[] ring : boundary) {
            for (int i=0,j=ring.length-2;i<ring.length;j=i,i+=2) {
                double x=ring[i], y=ring[i+1], xx=ring[j], yy=ring[j+1];
                if ((y>p.lat)!=(yy>p.lat) && p.lon<(xx-x)*(p.lat-y)/(yy-y)+x) inside=!inside;
            }
        }
        return inside;
    }

    Safety safetyAt(Point point) {
        if (point == null) return null;
        if (point == lastPoint) return lastSafety;
        int robberies=0, thefts=0, unknown=0;
        for (Cell c : counts) {
            if (Math.abs(c.lat-point.lat) > .0091 || Math.abs(c.lon-point.lon) > .0101 || meters(point,c) > 1000) continue;
            robberies += c.robberies;
            thefts += c.thefts;
            unknown += c.unknownHour;
        }
        lastPoint = point;
        lastSafety = new Safety(robberies,thefts,unknown,period,periodEnd);
        return lastSafety;
    }

    static double meters(Point a, Point b) {
        double dy = Math.sin(Math.toRadians(a.lat-b.lat)/2);
        double dx = Math.sin(Math.toRadians(a.lon-b.lon)/2);
        double h = dy*dy + Math.cos(Math.toRadians(a.lat))*Math.cos(Math.toRadians(b.lat))*dx*dx;
        return 12742000 * Math.asin(Math.min(1,Math.sqrt(h)));
    }
}
