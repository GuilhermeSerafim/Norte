package br.com.norte.android;

import java.util.Arrays;
import java.util.regex.Pattern;

/** Resolution recovery belongs to the pixels that justified the retry. */
final class CaptureResolution {
    private static final Pattern IDLE_LINE=Pattern.compile(
            "(?imu)^\\s*(?:(?:aguardando|buscando|procurando) viagens|(?:voc[eê] est[aá] |estou )?offline)[.!]?\\s*$");
    private static final Pattern ACTION=Pattern.compile("(?iu)\\b(?:aceitar|selecionar)\\b");
    private byte[] retryDigest, rejectedDigest;

    void retry(byte[] digest) { retryDigest=digest; }

    boolean takeRetry(byte[] digest) {
        boolean match=retryDigest!=null && Arrays.equals(retryDigest,digest);
        retryDigest=null;
        return match;
    }

    void rejected(byte[] digest,boolean full,DriverOffer.Rejection reason,String visible) {
        boolean idle=reason==DriverOffer.Rejection.OFFER_MISSING_MARKER && IDLE_LINE.matcher(visible).find()
                && !DriverOffer.hasOfferHint(visible) && !ACTION.matcher(visible).find();
        boolean finalRead=full || multipleOffers(reason) || idle;
        retryDigest=finalRead ? null : digest;
        rejectedDigest=finalRead ? digest : null;
    }

    boolean skipRejected(byte[] digest) {
        if (rejectedDigest!=null && Arrays.equals(rejectedDigest,digest)) return true;
        rejectedDigest=null;
        return false;
    }

    void clear() { retryDigest=rejectedDigest=null; }

    static boolean multipleOffers(DriverOffer.Rejection reason) {
        return reason==DriverOffer.Rejection.OFFER_MULTIPLE_CARDS
                || reason==DriverOffer.Rejection.OFFER_MULTIPLE_FARES
                || reason==DriverOffer.Rejection.OFFER_MULTIPLE_TRIP_LINES;
    }
}
