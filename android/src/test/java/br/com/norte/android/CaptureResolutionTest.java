package br.com.norte.android;

import org.junit.Test;

import static br.com.norte.android.DriverOffer.Rejection.*;
import static org.junit.Assert.*;

public class CaptureResolutionTest {
    // A separate byte array models each fresh ImageReader digest, even for identical pixels.
    private static byte[] pixels(int value) {
        return new byte[]{(byte)value};
    }

    @Test public void aMapMissAndTwoStaleOcrCallbacksNeverPromoteTheIncomingOffer() {
        CaptureResolution resolution=new CaptureResolution();
        resolution.rejected(pixels(1),false,OFFER_MISSING_MARKER,"");

        // The host saw two slow reads discarded during verification before the offer appeared.
        // A discard never calls rejected(). Resolution selection still runs on every new sample.
        boolean firstMapFull=resolution.takeRetry(pixels(2));
        boolean secondMapFull=resolution.takeRetry(pixels(3));
        boolean incomingOfferFull=resolution.takeRetry(pixels(4));
        assertArrayEquals(new boolean[]{false,false,false},
                new boolean[]{firstMapFull,secondMapFull,incomingOfferFull});
    }

    @Test public void aStableImageOnlyScreenGetsOneFullAttemptThenWaitsForChangedPixels() {
        CaptureResolution resolution=new CaptureResolution();
        resolution.rejected(pixels(5),false,OFFER_MISSING_MARKER,"");
        assertFalse(resolution.skipRejected(pixels(5)));
        assertTrue(resolution.takeRetry(pixels(5)));

        resolution.rejected(pixels(5),true,OFFER_MISSING_MARKER,"");
        assertTrue(resolution.skipRejected(pixels(5)));
        assertTrue(resolution.skipRejected(pixels(5)));
        assertFalse(resolution.takeRetry(pixels(5)));
        assertFalse(resolution.skipRejected(pixels(6)));
        assertFalse(resolution.skipRejected(pixels(5)));
    }

    @Test public void partialOfferRecoveryCannotFollowChangedPixelsOrReviveOnReturningPixels() {
        CaptureResolution resolution=new CaptureResolution();
        resolution.rejected(pixels(7),false,OFFER_ONE_LEG,"UberX");
        assertTrue(resolution.takeRetry(pixels(7)));
        assertFalse(resolution.takeRetry(pixels(7)));

        resolution.retry(pixels(7));
        assertFalse(resolution.takeRetry(pixels(8)));
        assertFalse(resolution.takeRetry(pixels(7)));
    }

    @Test public void multipleCardFareAndTripEvidenceNeverRequestsSharpening() {
        for (DriverOffer.Rejection reason : new DriverOffer.Rejection[]{
                OFFER_MULTIPLE_CARDS,OFFER_MULTIPLE_FARES,OFFER_MULTIPLE_TRIP_LINES}) {
            CaptureResolution resolution=new CaptureResolution();
            resolution.rejected(pixels(9),false,reason,"");
            assertFalse(reason.name(),resolution.takeRetry(pixels(9)));
        }
    }

    @Test public void recognizedIdleScreensNeedNoMoreOcrUntilTheirPixelsChange() {
        for (String idle : new String[]{"Aguardando viagens","Você está offline"}) {
            CaptureResolution resolution=new CaptureResolution();
            resolution.rejected(pixels(10),false,OFFER_MISSING_MARKER,idle);
            assertFalse(idle,resolution.takeRetry(pixels(10)));
            assertTrue(idle,resolution.skipRejected(pixels(10)));
            assertFalse(idle,resolution.skipRejected(pixels(11)));
        }
    }

    @Test public void offerHintsBesideAnIdleLabelKeepTheFullResolutionFallback() {
        for (String hint : new String[]{"UberX","Aceitar","R$ 18,00"}) {
            CaptureResolution resolution=new CaptureResolution();
            String visible="Aguardando viagens\n"+hint;
            resolution.rejected(pixels(12),false,DriverOffer.readAddresses(visible).rejection,visible);
            assertFalse(hint,resolution.skipRejected(pixels(12)));
            assertTrue(hint,resolution.takeRetry(pixels(12)));
        }
    }
}
