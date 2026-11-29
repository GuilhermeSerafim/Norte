package br.com.norte.android;

import java.text.Normalizer;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** Visible Brazilian offer cards with a fare and two distinct time/distance pairs. */
final class DriverOffer {
    private static final String NUM = "(\\d{1,4}(?:\\s*[.,]\\s*\\d{1,2})?)";
    private static final String SPACE = "[\\s(·•|,/–—-]*";
    private static final Pattern PRICE = Pattern.compile("(?i)\\bR\\s*[$S]\\s*(\\d{1,4}\\s*[,.]\\s*\\d{2})(?!\\d)");
    // On the small public card the lightning icon reads as 9 and "incluído" as "ncuco".
    private static final Pattern BLURRED_BONUS_ICON = Pattern.compile("(?:^|\\n)\\s*[9⚡]\\s*$");
    private static final Pattern BLURRED_INCLUDED = Pattern.compile("(?iu)^[il1]?nc[li1]?u[ií1l]?[dc][oa]\\b");
    private static final Pattern LEG = Pattern.compile("(?iu)(?<![\\d,.])\\b(?:[aà]\\s*)?(?:(\\d{1,2})\\s*h(?:oras?)?\\s*(?:e\\s*)?)?"
            + "(\\d{1,3})\\s*min(?:uto)?s?\\.?(?:\\s+de\\s+dist[aâ]ncia)?" + SPACE + NUM + "\\s*(km|m)\\b\\s*\\)?");
    private static final Pattern PRODUCT = Pattern.compile("(?i)\\b(?:uber\\s*(?:x(?:l)?|comfort|black|bag|flash|moto|green)|comfort|exclusivo|aceitar|selecionar)\\b");
    private static final Pattern CATEGORY = Pattern.compile("(?i)\\b(?:uber\\s*(?:x(?:l)?|comfort|black|bag|flash|moto|green)|comfort)\\b");
    private static final String DESTINATION_LABEL = "\\bdestin[oc0]\\s*:\\s*";
    private static final Pattern LABELED_TRIP = Pattern.compile("(?isu)\\bviagem\\s+de\\b.*?"+DESTINATION_LABEL);
    private static final Pattern BRAZIL_ADDRESS_END = Pattern.compile(
            "(?iu)\\b(?:AC|AL|AP|AM|BA|CE|DF|ES|GO|MA|MT|MS|MG|PA|PB|PR|PE|PI|RJ|RN|RS|RO|RR|SC|SP|SE|TO)\\s*,\\s*Brasil\\b");
    private static final Pattern ONE_MINUTE_PICKUP = Pattern.compile("(?iu)\\ba\\s*[li]\\s*min(?=\\s*\\()");
    private static final Pattern TRIP_LINE = Pattern.compile("(?imu)^.*?\\bviagem\\s+de\\s+\\d[^\\n]*");
    final double fare;

    private DriverOffer(double fare) {
        this.fare = fare;
    }

    static DriverOffer parse(String input) {
        String text = Normalizer.normalize(input, Normalizer.Form.NFKC)
                .replaceAll("\\p{Cf}", "").replaceAll("\\p{Zs}", " ");
        text = ONE_MINUTE_PICKUP.matcher(text).replaceAll("A 1 min");
        if (multipleCards(text) || (!PRODUCT.matcher(text).find() && !LABELED_TRIP.matcher(text).find())) return null;
        double fare = singleFare(text,false);
        if (fare <= 0) return null;
        Matcher leg = LEG.matcher(text);
        int minutes = 0, count = 0;
        double distance = 0;
        while (leg.find()) {
            if (++count > 2) return null;
            int legMinutes = Integer.parseInt(leg.group(2)) + (leg.group(1) == null ? 0 : 60 * Integer.parseInt(leg.group(1)));
            double legKm = number(leg.group(3)) / (leg.group(4).equalsIgnoreCase("m") ? 1000 : 1);
            // A dropped decimal in a photo can read 176 km instead of 17.6 km. Allow one minute for rounding.
            if (legKm * 60 > (legMinutes + 1) * 200) return null;
            minutes += legMinutes;
            distance += legKm;
        }
        if (count != 2 || minutes <= 0 || distance <= 0) return null;
        return new DriverOffer(fare);
    }

    static boolean isTripLine(String text) {
        return TRIP_LINE.matcher(text).find();
    }

    static final class Addresses {
        final String pickup, destination;
        Addresses(String pickup, String destination) {
            this.pickup = pickup;
            this.destination = destination;
        }

        boolean needsSharperPickup() {
            return CapitalAddress.read(pickup)==null && CapitalAddress.read(destination)!=null;
        }

        boolean recoversPickupFor(Addresses preview) {
            CapitalAddress previous=CapitalAddress.read(preview.destination);
            CapitalAddress current=CapitalAddress.read(destination);
            return previous!=null && current!=null && CapitalAddress.read(pickup)!=null
                    && CapitalAddress.key(previous.term).equals(CapitalAddress.key(current.term))
                    && previous.district.equals(current.district);
        }
    }

    static Addresses addresses(String input) {
        String text = ONE_MINUTE_PICKUP.matcher(Normalizer.normalize(input, Normalizer.Form.NFKC)
                .replaceAll("\\p{Cf}", "").replaceAll("\\p{Zs}", " ")).replaceAll("A 1 min");
        if (multipleCards(text) || singleFare(text,true) < 0) return null;
        if (!PRODUCT.matcher(text).find() && !LABELED_TRIP.matcher(text).find()) return null;
        Matcher leg = LEG.matcher(text);
        Matcher trip = TRIP_LINE.matcher(text);
        String pickup = "", destination;
        int firstEnd = leg.find() ? leg.end() : -1;
        int tripStart=-1, tripEnd=-1;
        if(trip.find()) {
            tripStart=trip.start(); tripEnd=trip.end();
            if(trip.find()) return null;
        }
        if (firstEnd >= 0 && leg.find()) {
            pickup = text.substring(firstEnd, leg.start()).replaceFirst("(?iu)\\bviagem\\s+de\\s*$", "");
            destination = destinationAfter(text.substring(leg.end()));
            if (leg.find()) return null;
        } else if (tripEnd>=0) {
            if(firstEnd>=0 && firstEnd<=tripStart) pickup=text.substring(firstEnd,tripStart);
            destination=destinationAfter(text.substring(tripEnd));
        } else return null;
        pickup = pickup.replaceFirst("(?iu)^\\s*(?:de dist[âa]ncia|de embarque)\\s*", "").trim();
        return new Addresses(pickup,destination);
    }

    private static double singleFare(String text,boolean readingAddress) {
        Matcher price = PRICE.matcher(text);
        double fare = 0;
        while (price.find()) {
            String before = text.substring(Math.max(0, price.start() - 32), price.start()).trim();
            String after = text.substring(price.end(), Math.min(text.length(), price.end() + 18)).trim();
            if (readingAddress && fare>0 && BLURRED_BONUS_ICON.matcher(before).find()
                    && BLURRED_INCLUDED.matcher(after).find()) continue;
            if (before.endsWith("+") || after.matches("(?isu)^inclu[ií]d[oa].*")
                    || before.matches("(?isu).*(?:adicional|b[oô]nus)\\s*[:+]?$")) continue;
            double amount = number(price.group(1));
            if (fare != 0 || amount <= 0) return -1;
            fare = amount;
        }
        return fare;
    }

    private static String destinationAfter(String tail) {
        tail = tail.trim();
        String[] labeled = tail.split("(?iu)"+DESTINATION_LABEL, 2);
        if (labeled.length == 2) tail = labeled[1];
        tail = tail.split("(?iu)\\b(?:aceitar|selecionar|recusar|exclusivo|outro print|voltar às ofertas|menos de \\d+ viagens)\\b", 2)[0]
                .replaceFirst("(?iu)^\\s*(?:de viagem|de trajeto)\\s*", "").trim();
        Matcher end=BRAZIL_ADDRESS_END.matcher(tail);
        return end.find() ? tail.substring(0,end.end()) : tail;
    }

    static boolean multipleCards(String text) {
        Matcher category = CATEGORY.matcher(text);
        return category.find() && category.find();
    }

    private static double number(String raw) {
        return Double.parseDouble(raw.replaceAll("\\s", "").replace(',', '.'));
    }

}
