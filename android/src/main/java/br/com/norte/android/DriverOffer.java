package br.com.norte.android;

import java.text.Normalizer;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** Reads a single visible Brazilian offer. */
final class DriverOffer {
    private static final String NUM = "(\\d{1,4}(?:\\s*[.,]\\s*\\d{1,2})?)";
    private static final String SPACE = "[\\s(·•|,/–—-]*";
    static final Pattern PRICE = Pattern.compile("(?i)\\bR\\s*[$S]\\s*(\\d{1,4}\\s*[,.]\\s*\\d{2})(?!\\d)");
    private static final String PER_KM = "/[ \\t]*k[ \\t]*m\\b(?![ \\t]*/)";
    private static final Pattern RATE_UNIT = Pattern.compile("(?i)[ \\t]*(?:" + PER_KM + "|/[ \\t]*h[ \\t]+est\\b\\.?|por[ \\t]+hora\\b)");
    private static final Pattern ESTIMATED_KM_SUMMARY = Pattern.compile(
            "(?iu)[ \\t]*est\\.?(?:[ \\t]+de[ \\t]+|[ \\t]*[·•|,–—-]?[ \\t]*)" + PRICE.pattern() + "[ \\t]*" + PER_KM + "[ \\t\\r]*");
    private static final Pattern OPTIONAL_INCLUDED_BONUS = Pattern.compile(
            "(?iu)\\s*(?:\\+[ \\t]*" + PRICE.pattern() + "[ \\t]+inclu[ií]d[oa]\\s*)?");
    // On the small public card the lightning icon reads as 9 and "incluído" as "ncuco".
    private static final Pattern BLURRED_BONUS_ICON = Pattern.compile("(?:^|\\n)\\s*[9⚡]\\s*$");
    private static final Pattern BLURRED_INCLUDED = Pattern.compile("(?iu)^[il1]?nc[li1]?u[ií1l]?[dc][oa]\\b");
    private static final Pattern LEG = Pattern.compile("(?iu)(?<![\\d,.])\\b(?:[aà]\\s*)?(?:(\\d{1,2})\\s*h(?:oras?)?\\s*(?:e\\s*)?)?"
            + "(\\d{1,3})\\s*min(?:uto)?s?\\.?(?:\\s+de\\s+dist[aâ]ncia)?" + SPACE + NUM + "\\s*(km|m)\\b\\s*\\)?");
    static final Pattern PRODUCT = Pattern.compile("(?i)\\b(?:uber\\s*(?:x(?:l)?|comfort|black|bag|flash|moto|green)|comfort|exclusivo|aceitar|selecionar)\\b");
    static final Pattern CATEGORY = Pattern.compile("(?i)\\b(?:uber\\s*(?:x(?:l)?|comfort|black|bag|flash|moto|green)|comfort)\\b");
    private static final String DESTINATION_LABEL = "\\bdestin[oc0]\\s*:\\s*";
    private static final Pattern LABELED_TRIP = Pattern.compile("(?isu)\\bviagem\\s+de\\b.*?"+DESTINATION_LABEL);
    private static final Pattern BRAZIL_ADDRESS_END = Pattern.compile(
            "(?iu)\\b(?:AC|AL|AP|AM|BA|CE|DF|ES|GO|MA|MT|MS|MG|PA|PB|PR|PE|PI|RJ|RN|RS|RO|RR|SC|SP|SE|TO)\\s*,\\s*Brasil\\b");
    private static final Pattern ONE_MINUTE_PICKUP = Pattern.compile("(?iu)\\ba\\s*[li]\\s*min(?=\\s*\\()");
    private static final Pattern TRIP_LINE = Pattern.compile("(?imu)^.*?\\bviagem\\s+de\\s+\\d[^\\n]*");
    private static final Pattern ACCEPT_LINE = Pattern.compile("(?imu)^[ \\t]*(?:aceitar|selecionar)[ \\t\\r]*$");
    private static final Pattern STREET_LINE = Pattern.compile(
            "(?imu)^[ \\t]*(?:(embarque|destin[oc0])[ \\t]*:[ \\t]*)?"
                    + "((?:av(?:enida)?\\.?|r(?:ua)?\\.?|alameda|travessa|estrada|rodovia|pra[çc]a|largo|viela|ladeira|via|marginal|viaduto)"
                    + "[ \\t]+[\\p{L}\\d][^\\r\\n]*)");
    private static final Pattern LOCALITY_LINE = Pattern.compile(
            "(?iu)[–—-]?[ \\t]*[\\p{L}][\\p{L}\\p{M} .,'’–—-]*[,–—-][ \\t]*[A-Z]{2}(?:,[ \\t]*Brasil)?[ .]*");
    private static final Pattern DISTANCE_RATE = Pattern.compile(PRICE.pattern()+"[ \\t]*"+PER_KM);
    private static final Pattern PICKUP_CUE = Pattern.compile("(?iu)^[ \\t]*(?:a|à)\\s*\\d|\\bde\\s+dist[aâ]ncia\\b");
    private static final Pattern RESIDUAL_METRIC = Pattern.compile(
            "(?imu)^(?:viagem[ \\t]+de(?:[ \\t]*$|[ \\t]+(?=[\\d?…]))|"
                    + "(?:(?:a|à)[ \\t]*)?(?:\\d{1,3}|[?…]+)[ \\t]*min(?:uto)?s?\\b(?=[ \\t]*(?:$|[.(?|·])))");
    private static final Pattern PAYMENT_FOOTER = Pattern.compile(
            "(?iu)(?:pagamento[ \\t]+(?:no[ \\t]+app|em[ \\t]+dinheiro|em[ \\t]+esp[eé]cie)[.!]?\\s*)+");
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
        AddressRead street = streetAddresses(text,fare);
        if (street!=null) return street.addresses==null ? null : new DriverOffer(fare);
        Matcher leg = tripLegs(text);
        int minutes = 0, count = 0, end = 0;
        double distance = 0;
        while (leg.find()) {
            if (++count > 2) return null;
            int legMinutes = Integer.parseInt(leg.group(2)) + (leg.group(1) == null ? 0 : 60 * Integer.parseInt(leg.group(1)));
            double legKm = number(leg.group(3)) / (leg.group(4).equalsIgnoreCase("m") ? 1000 : 1);
            // A dropped decimal in a photo can read 176 km instead of 17.6 km. Allow one minute for rounding.
            if (legKm * 60 > (legMinutes + 1) * 200) return null;
            minutes += legMinutes;
            distance += legKm;
            end = leg.end();
        }
        if (count != 2 || minutes <= 0 || distance <= 0) return null;
        String tail=destinationAfter(text.substring(end));
        if (!tail.isEmpty() && destinationIssue(tail)!=null) return null;
        return new DriverOffer(fare);
    }

    static boolean isTripLine(String text) {
        return TRIP_LINE.matcher(text).find();
    }

    static boolean hasOfferHint(String text) {
        return PRODUCT.matcher(text).find() || PRICE.matcher(text).find() || isTripLine(text);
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
        return readAddresses(input).addresses;
    }

    enum Rejection {
        OFFER_MULTIPLE_CARDS, OFFER_MULTIPLE_FARES, OFFER_INVALID_FARE, OFFER_MISSING_MARKER,
        OFFER_MULTIPLE_TRIP_LINES, OFFER_NO_LEGS, OFFER_ONE_LEG, OFFER_EXTRA_LEGS, OFFER_EMPTY_DESTINATION;

        final AddressRead rejected = new AddressRead(null, this);
    }

    static final class AddressRead {
        final Addresses addresses;
        final Rejection rejection;

        private AddressRead(Addresses addresses, Rejection rejection) {
            this.addresses = addresses;
            this.rejection = rejection;
        }
    }

    private static final double MULTIPLE_FARES = -2;

    static AddressRead readAddresses(String input) {
        String text = ONE_MINUTE_PICKUP.matcher(Normalizer.normalize(input, Normalizer.Form.NFKC)
                .replaceAll("\\p{Cf}", "").replaceAll("\\p{Zs}", " ")).replaceAll("A 1 min");
        if (multipleCards(text)) return Rejection.OFFER_MULTIPLE_CARDS.rejected;
        double fare = singleFare(text,true);
        if (fare == MULTIPLE_FARES) return Rejection.OFFER_MULTIPLE_FARES.rejected;
        if (fare < 0) return Rejection.OFFER_INVALID_FARE.rejected;
        if (!PRODUCT.matcher(text).find() && !LABELED_TRIP.matcher(text).find()) return Rejection.OFFER_MISSING_MARKER.rejected;
        AddressRead street=streetAddresses(text,fare);
        if (street!=null && street.rejection!=null) return street;
        AddressRead legacy=legAddresses(text);
        if (street==null || (legacy.rejection==null
                && legacy.addresses.pickup.startsWith(street.addresses.pickup)
                && legacy.addresses.destination.startsWith(street.addresses.destination))) return legacy;
        return street;
    }

    private static AddressRead legAddresses(String text) {
        Matcher leg = tripLegs(text);
        Matcher trip = TRIP_LINE.matcher(text);
        String pickup = "", destination;
        int firstEnd = leg.find() ? leg.end() : -1;
        int firstStart = firstEnd<0 ? -1 : leg.start();
        int tripStart=-1, tripEnd=-1;
        if(trip.find()) {
            tripStart=trip.start(); tripEnd=trip.end();
            if(trip.find()) return Rejection.OFFER_MULTIPLE_TRIP_LINES.rejected;
        }
        if (firstEnd >= 0 && leg.find()) {
            // With an unreadable pickup metric, these two matches can be the rate and the trip.
            int street=streetAfterCardSummary(text,firstStart,firstEnd,leg.start(),leg.end());
            pickup = text.substring(street<0 ? firstEnd : street, leg.start())
                    .replaceFirst("(?iu)\\bviagem\\s+de\\s*$", "");
            destination = destinationAfter(text.substring(leg.end()));
            if (leg.find()) return Rejection.OFFER_EXTRA_LEGS.rejected;
        } else if (tripEnd>=0) {
            if(firstEnd>=0 && firstEnd<=tripStart) pickup=text.substring(firstEnd,tripStart);
            destination=destinationAfter(text.substring(tripEnd));
        } else return firstEnd < 0 ? Rejection.OFFER_NO_LEGS.rejected : Rejection.OFFER_ONE_LEG.rejected;
        pickup = pickup.replaceFirst("(?iu)^\\s*(?:de dist[âa]ncia|de embarque)\\s*", "").trim();
        Rejection issue=destinationIssue(destination);
        if (issue==Rejection.OFFER_EXTRA_LEGS) return issue.rejected;
        return new AddressRead(new Addresses(pickup,issue==null ? destination : ""),issue);
    }

    private static Rejection destinationIssue(String destination) {
        if (destination.isEmpty() || PAYMENT_FOOTER.matcher(destination).matches()) return Rejection.OFFER_EMPTY_DESTINATION;
        if (RESIDUAL_METRIC.matcher(destination).lookingAt()) return Rejection.OFFER_EXTRA_LEGS;
        return null;
    }

    private static AddressRead streetAddresses(String text,double fare) {
        // Bound the address lines to one card so nearby map or app text cannot fill a missing endpoint.
        Matcher category=CATEGORY.matcher(text);
        if (fare<=0 || !category.find()) return null;
        Matcher price=PRICE.matcher(text).region(category.end(),text.length());
        if (!price.find() || number(price.group(1))!=fare
                || RATE_UNIT.matcher(text).region(price.end(),text.length()).lookingAt()) return null;
        Matcher action=ACCEPT_LINE.matcher(text).region(price.end(),text.length());
        if (!action.find()) return null;
        int actionStart=action.start();
        if (action.find()) return Rejection.OFFER_MULTIPLE_CARDS.rejected;

        Matcher street=STREET_LINE.matcher(text).region(price.end(),actionStart);
        if (!street.find()) return null;
        int pickupStart=street.start(2), pickupEnd=street.end();
        String pickupLine=street.group(2).trim();
        boolean conflictingLabel=street.group(1)!=null && !street.group(1).equalsIgnoreCase("embarque");
        if (!street.find()) return null;
        int destinationStart=street.start(2), destinationEnd=street.end();
        String destinationLine=street.group(2).trim();
        if (conflictingLabel || "embarque".equalsIgnoreCase(street.group(1)) || street.find())
            return Rejection.OFFER_EXTRA_LEGS.rejected;

        Matcher trip=TRIP_LINE.matcher(text).region(price.end(),actionStart);
        boolean labeledTrip=trip.find();
        if (labeledTrip) {
            int tripStart=trip.start(), tripEnd=trip.end();
            if (trip.find()) return Rejection.OFFER_MULTIPLE_TRIP_LINES.rejected;
            if (tripStart<pickupEnd || tripEnd>destinationStart)
                return Rejection.OFFER_EXTRA_LEGS.rejected;
        }

        Matcher leg=LEG.matcher(text).region(price.end(),actionStart);
        int pickupLegs=0, tripLegs=0;
        boolean sawSummary=false;
        while (leg.find()) {
            if (leg.end()<=pickupStart) {
                if (!sawSummary && pickupLegs==0 && beforePickupRate(text,leg,pickupStart)) sawSummary=true;
                else if (++pickupLegs>1) return Rejection.OFFER_EXTRA_LEGS.rejected;
            } else if (leg.start()>=pickupEnd && leg.end()<=destinationStart) {
                if (++tripLegs>1) return Rejection.OFFER_EXTRA_LEGS.rejected;
            } else return Rejection.OFFER_EXTRA_LEGS.rejected;
        }
        if (!sawSummary && pickupLegs==0 && labeledTrip) return null;

        String pickup=withLocality(text,pickupLine,pickupEnd,destinationStart);
        String destination=withLocality(text,destinationLine,destinationEnd,actionStart);
        return new AddressRead(new Addresses(pickup,destination),null);
    }

    private static boolean beforePickupRate(String text,Matcher leg,int pickupStart) {
        int startOfLine=text.lastIndexOf('\n',leg.start()-1)+1;
        int endOfLine=text.indexOf('\n',leg.start());
        int boundary=endOfLine<0 ? pickupStart : Math.min(endOfLine,pickupStart);
        if (leg.end()>boundary || PICKUP_CUE.matcher(text).region(startOfLine,boundary).find()) return false;
        return DISTANCE_RATE.matcher(text).region(leg.end(),boundary).find();
    }

    private static String withLocality(String text,String street,int streetEnd,int limit) {
        int breakAt=text.indexOf('\n',streetEnd);
        if (breakAt<0 || breakAt+1>=limit) return street;
        int nextBreak=text.indexOf('\n',breakAt+1);
        int end=nextBreak<0 ? limit : Math.min(nextBreak,limit);
        String next=text.substring(breakAt+1,end).trim();
        return LOCALITY_LINE.matcher(next).matches() ? street+"\n"+next : street;
    }

    private static double singleFare(String text,boolean readingAddress) {
        Matcher price = PRICE.matcher(text);
        double fare = 0;
        boolean sawRate = false;
        while (price.find()) {
            if (RATE_UNIT.matcher(text).region(price.end(), text.length()).lookingAt()) {
                if (sawRate) return MULTIPLE_FARES;
                sawRate = true;
                continue;
            }
            String before = text.substring(Math.max(0, price.start() - 32), price.start()).trim();
            String after = text.substring(price.end(), Math.min(text.length(), price.end() + 18)).trim();
            if (readingAddress && fare>0 && BLURRED_BONUS_ICON.matcher(before).find()
                    && BLURRED_INCLUDED.matcher(after).find()) continue;
            if (before.endsWith("+") || after.matches("(?isu)^inclu[ií]d[oa].*")
                    || before.matches("(?isu).*(?:adicional|b[oô]nus)\\s*[:+]?$")) continue;
            double amount = number(price.group(1));
            if (fare != 0) return MULTIPLE_FARES;
            if (amount <= 0) return -1;
            fare = amount;
        }
        return fare;
    }

    private static Matcher tripLegs(String text) {
        Matcher legs = LEG.matcher(text);
        Summary summary=locateSummary(text,legs);
        if (summary==Summary.SKIPPED) return legs.region(legs.start(),text.length());
        if (summary==Summary.RATE_FORMAT || summary==Summary.INTERVENING_TEXT) {
            int pickup=pickupAfterCardSummary(text);
            if (pickup>=0) return legs.region(pickup,text.length());
        }
        return legs.reset();
    }

    // Corroborate a noisy rate line with both passenger metrics inside one card.
    // Only the pickup needs a street prefix; the trip metric delimits a named destination.
    private static int pickupAfterCardSummary(String text) {
        Matcher legs=LEG.matcher(text);
        if (!legs.find()) return -1;
        int header=legs.start(), headerEnd=legs.end(), lineEnd=text.indexOf('\n',header);
        if (!legs.find() || legs.start()<=lineEnd) return -1;
        int pickup=legs.start(), pickupEnd=legs.end();
        if (RESIDUAL_METRIC.matcher(text.substring(lineEnd,pickup).trim()).find() || !legs.find()) return -1;
        int street=streetAfterCardSummary(text,header,headerEnd,legs.start(),legs.end());
        return street>=pickupEnd && !legs.find() ? pickup : -1;
    }

    private static int streetAfterCardSummary(String text,int header,int headerEnd,int trip,int tripEnd) {
        int lineEnd=text.indexOf('\n',header);
        if (lineEnd<headerEnd || lineEnd>=trip || !Character.isDigit(text.charAt(header))) return -1;
        Matcher rate=DISTANCE_RATE.matcher(text).region(headerEnd,lineEnd);
        if (!rate.find() || !text.substring(rate.end(),lineEnd).trim().isEmpty()
                || text.substring(headerEnd,rate.start()).codePoints().noneMatch(Character::isLetter)) return -1;
        int lineStart=text.lastIndexOf('\n',header-1)+1;
        if (!text.substring(lineStart,header).trim().isEmpty()) return -1;
        Matcher category=CATEGORY.matcher(text).region(0,lineStart);
        if (!category.find() || !PRICE.matcher(text).region(category.end(),lineStart).find()) return -1;
        Matcher action=ACCEPT_LINE.matcher(text);
        if (!action.find() || action.start()<tripEnd || action.find()) return -1;
        Matcher street=STREET_LINE.matcher(text).region(lineEnd,trip);
        if (!street.find() || (street.group(1)!=null && !street.group(1).equalsIgnoreCase("embarque"))) return -1;
        int start=street.start(2);
        return street.find() ? -1 : start;
    }

    enum Summary { NO_RATE_OR_LEG, LINE_BREAK, PREFIX, RATE_FORMAT, NO_NEXT_LEG, INTERVENING_TEXT, SKIPPED }

    static Summary summaryShape(String input) {
        String text=ONE_MINUTE_PICKUP.matcher(Normalizer.normalize(input,Normalizer.Form.NFKC)
                .replaceAll("\\p{Cf}", "").replaceAll("\\p{Zs}", " ")).replaceAll("A 1 min");
        return locateSummary(text,LEG.matcher(text));
    }

    private static Summary locateSummary(String text,Matcher legs) {
        if (text.indexOf('/') < 0 || !legs.find()) return Summary.NO_RATE_OR_LEG;

        int start = legs.start();
        int lineStart = text.lastIndexOf('\n', start - 1) + 1;
        int lineEnd = text.indexOf('\n', start);
        if (lineEnd < legs.end()) return Summary.LINE_BREAK;
        if (!Character.isDigit(text.charAt(start)) || !text.substring(lineStart,start).trim().isEmpty()) return Summary.PREFIX;
        if (!ESTIMATED_KM_SUMMARY.matcher(text).region(legs.end(),lineEnd).matches()) return Summary.RATE_FORMAT;

        // Only skip a header when the next leg follows directly or after an included bonus.
        if (!legs.find()) return Summary.NO_NEXT_LEG;
        return OPTIONAL_INCLUDED_BONUS.matcher(text).region(lineEnd+1,legs.start()).matches()
                ? Summary.SKIPPED : Summary.INTERVENING_TEXT;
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

    static boolean singleCardControls(String text) {
        Matcher category=CATEGORY.matcher(text),action=ACCEPT_LINE.matcher(text);
        return category.find() && !category.find() && action.find() && !action.find();
    }

    private static double number(String raw) {
        return Double.parseDouble(raw.replaceAll("\\s", "").replace(',', '.'));
    }

}
