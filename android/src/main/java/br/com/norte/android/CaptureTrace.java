package br.com.norte.android;

import java.util.function.Consumer;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

final class CaptureTrace {
    enum Stage {
        CAPTURE_STARTED, FIRST_FRAME, NO_TEXT, TEXT_WITHOUT_OFFER, CHANGED_DURING_OCR, OFFER_READ, OFFER_TRACKED,
        OFFER_REPLACED, OFFER_RECHECK, OFFER_VERIFICATION_EXPIRED,
        OFFER_MULTIPLE_FARES_NO_OFFER_MARKER, OFFER_MULTIPLE_FARES_WITH_OFFER_HINT,
        OFFER_MULTIPLE_FARES_WITH_ACTION, OFFER_MULTIPLE_FARES_WITH_ACTION_PRICE_BEFORE_CATEGORY
    }

    private static final Pattern OFFER_ACTION = Pattern.compile("(?iu)\\b(?:aceitar|selecionar)\\b");
    private final Consumer<Enum<?>> sink;
    private Enum<?> last;
    private byte[] previousDigest;
    private boolean previousFull;

    CaptureTrace(Consumer<Enum<?>> sink) {
        this.sink = sink;
    }

    static String fieldChange(String before,String after) {
        if (before.equals(after)) return "SAME";
        if (before.isEmpty()) return "APPEARED";
        if (after.isEmpty()) return "LOST";
        if (after.startsWith(before+" ")) return "APPENDED";
        if (before.startsWith(after+" ")) return "TRUNCATED";
        if (after.endsWith(" "+before)) return "PREFIX_ADDED";
        if (before.endsWith(" "+after)) return "PREFIX_REMOVED";
        if (before.replaceAll("[0-9]+","#").equals(after.replaceAll("[0-9]+","#"))) return "DIGITS";
        return before.replaceAll("[^0-9]+"," ").trim().equals(after.replaceAll("[^0-9]+"," ").trim())
                ? "WORDS" : "WORDS_AND_DIGITS";
    }

    static String addressForm(String raw) {
        if (CapitalAddress.read(raw)!=null) return "USABLE";
        String key=DestinationContext.normalize(raw);
        if (key.isEmpty()) return "EMPTY";
        if (!(" "+key+" ").contains(" sao paulo ")) return "NO_CAPITAL";
        if (!key.matches(".*\\bsao paulo(?: sp)?(?: brasil)?$")) return "AFTER_CITY";
        return key.matches(".*[0-9].*") ? "UNPARSED" : "NO_NUMBER";
    }

    static String pair(String lowText,DriverOffer.AddressRead low,String fullText,DriverOffer.AddressRead full) {
        String result="preview="+(low.rejection==null ? "READ" : low.rejection.name())
                +" full="+(full.rejection==null ? "READ" : full.rejection.name())
                +" preview_summary="+DriverOffer.summaryShape(lowText)+" full_summary="+DriverOffer.summaryShape(fullText);
        if (low.addresses==null || full.addresses==null) return result;
        DriverOffer p=DriverOffer.parse(lowText),f=DriverOffer.parse(fullText);
        return result+" pickup="+fieldChange(DestinationContext.normalize(low.addresses.pickup),
                DestinationContext.normalize(full.addresses.pickup))
                +" destination="+fieldChange(DestinationContext.normalize(low.addresses.destination),
                DestinationContext.normalize(full.addresses.destination))
                +" fare="+(p==null || f==null ? "UNAVAILABLE" : p.fare==f.fare ? "SAME" : "CHANGED");
    }

    String sample(byte[] digest,boolean full,boolean initial,boolean report,boolean fingerprint,DriverOffer.Addresses addresses) {
        String result=null;
        if (report) {
            String previous=initial ? "NONE" : previousFull ? "FULL" : "PREVIEW";
            String pixels=initial ? "FIRST" : java.util.Arrays.equals(previousDigest,digest) ? "SAME" : "CHANGED";
            result="prev="+previous+" src="+(full ? "FULL" : "PREVIEW")+" pixels="+pixels
                    +" anchors="+(fingerprint ? "YES" : "NO")+" pickup="+addressForm(addresses.pickup)
                    +" destination="+addressForm(addresses.destination);
        }
        previousDigest=digest;
        previousFull=full;
        return result;
    }

    void report(Stage stage) {
        emit(stage);
    }

    private void emit(Enum<?> stage) {
        if (stage == last) return;
        last = stage;
        sink.accept(stage);
    }

    void frameReceived() {
        if (last == Stage.CAPTURE_STARTED) report(Stage.FIRST_FRAME);
    }

    void read(String text, DriverOffer.AddressRead read) {
        if (read.rejection == null) report(Stage.OFFER_READ);
        else if (text.trim().isEmpty()) report(Stage.NO_TEXT);
        else if (read.rejection == DriverOffer.Rejection.OFFER_MULTIPLE_FARES) report(multipleFares(text));
        else if (DriverOffer.hasOfferHint(text)) emit(read.rejection);
        else report(Stage.TEXT_WITHOUT_OFFER);
    }

    private static Stage multipleFares(String text) {
        if (OFFER_ACTION.matcher(text).find()) {
            Matcher category = DriverOffer.CATEGORY.matcher(text);
            Matcher price = DriverOffer.PRICE.matcher(text);
            if (category.find() && price.find() && price.start() < category.start()) {
                return Stage.OFFER_MULTIPLE_FARES_WITH_ACTION_PRICE_BEFORE_CATEGORY;
            }
            return Stage.OFFER_MULTIPLE_FARES_WITH_ACTION;
        }
        if (DriverOffer.PRODUCT.matcher(text).find() || DriverOffer.isTripLine(text)) {
            return Stage.OFFER_MULTIPLE_FARES_WITH_OFFER_HINT;
        }
        return Stage.OFFER_MULTIPLE_FARES_NO_OFFER_MARKER;
    }
}
