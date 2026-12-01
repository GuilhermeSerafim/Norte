package br.com.norte.android;

import org.junit.Test;

import static org.junit.Assert.*;

public class CaptureTimingTest {
    private static final String PARTIAL="Rua Piloto - Centro, São Paulo - SP";
    private static final String NUMBERED="Rua Piloto, 12 - Centro, São Paulo - SP";
    private static final String DEST="Rua Exemplo, 40 - Centro, São Paulo - SP";
    private static final int FARE=2400;
    private static final long PREVIEW=1000;

    private static AddressGeocoder.Match resolved() {
        return new AddressGeocoder.Match(new DestinationContext.Point(0,0),"");
    }

    @Test public void destinationArrivesBeforeOptionalPickupAndIsReusedForTheRoute() {
        OfferSession s=new OfferSession();
        long token=s.observe(PARTIAL,DEST,FARE,PREVIEW);
        assertNull(s.pickupPlace);
        assertNotNull(s.destinationPlace);
        assertFalse(s.beginPickupDetail(PREVIEW));
        assertTrue(s.start(token,PREVIEW));
        assertFalse(s.beginPickupDetail(PREVIEW+450));
        assertTrue(s.accepts(token,PREVIEW+968));
        AddressGeocoder.Match match=resolved();
        s.destinationMatch=match;
        assertTrue(s.isPresentable());
        assertTrue(s.beginPickupDetail(PREVIEW+1000));
        assertFalse(s.beginPickupDetail(PREVIEW+1450));

        s.pavement=RoutePavementClient.Result.unavailable();
        DriverOffer.Addresses detail=new DriverOffer.Addresses(NUMBERED,DEST);
        assertTrue(s.recoverPickup(detail,FARE,PREVIEW+2100));
        assertEquals("12",s.pickupPlace.number);
        assertSame(match,s.destinationMatch);
        assertEquals(token,s.currentToken());
        assertNull(s.pavement);
        assertTrue(s.start(token,PREVIEW+2101));
        assertEquals(OfferSession.LIMIT_MS-2101,s.remaining(PREVIEW+2101));
        assertFalse(s.accepts(token,PREVIEW+OfferSession.LIMIT_MS));
    }

    @Test public void detailNeverGuessesANumberOrRepairsADifferentOffer() {
        OfferSession s=new OfferSession();
        long old=s.observe(PARTIAL,DEST,FARE,PREVIEW);
        assertTrue(s.start(old,PREVIEW));
        s.destinationMatch=resolved();
        assertTrue(s.beginPickupDetail(PREVIEW+968));
        assertFalse(s.recoverPickup(new DriverOffer.Addresses(PARTIAL,DEST),FARE,2100));
        assertFalse(s.recoverPickup(new DriverOffer.Addresses(NUMBERED.replace("Piloto","Outra"),DEST),FARE,2100));
        assertFalse(s.recoverPickup(new DriverOffer.Addresses(NUMBERED,DEST.replace("40","41")),FARE,2100));
        assertFalse(s.recoverPickup(new DriverOffer.Addresses(NUMBERED,DEST),FARE+100,2100));
        assertNull(s.pickupPlace);

        long next=s.observe(PARTIAL,DEST.replace("40","41"),FARE,2200);
        assertNotEquals(old,next);
        assertFalse(s.recoverPickup(new DriverOffer.Addresses(NUMBERED,DEST),FARE,2300));
        assertFalse(s.accepts(old,2300));
        assertNull(s.destinationMatch);
    }

    @Test public void completedOrLateReadsDoNotStartAnotherPickupPass() {
        OfferSession s=new OfferSession();
        long numbered=s.observe(NUMBERED,DEST,FARE,PREVIEW);
        assertTrue(s.start(numbered,PREVIEW));
        s.destinationMatch=resolved();
        assertFalse(s.beginPickupDetail(PREVIEW+968));
        long partial=s.observe(PARTIAL,DEST,FARE,3000);
        assertTrue(s.start(partial,3000));
        s.destinationMatch=new AddressGeocoder.Match(null,AddressGeocoder.UNAVAILABLE);
        assertFalse(s.beginPickupDetail(3968));
        s.destinationMatch=resolved();
        assertTrue(s.beginPickupDetail(4000));
        assertFalse(s.recoverPickup(new DriverOffer.Addresses(NUMBERED,DEST),FARE,3000+OfferSession.LIMIT_MS));
        assertNull(s.pickupPlace);
    }

    @Test public void identicalOfferAfterNoCardRequiresItsOwnCallbacksAndPickupRead() {
        OfferSession s=new OfferSession();
        long removed=s.observe(PARTIAL,DEST,FARE,PREVIEW);
        assertTrue(s.start(removed,PREVIEW));
        s.destinationMatch=resolved();
        assertTrue(s.beginPickupDetail(PREVIEW+968));
        s.clear();
        assertFalse(s.accepts(removed,2000));

        long returned=s.observe(PARTIAL,DEST,FARE,2100);
        assertNotEquals(removed,returned);
        assertTrue(s.start(returned,2100));
        assertFalse(s.accepts(removed,2200));
        assertFalse(s.recoverPickup(new DriverOffer.Addresses(NUMBERED,DEST),FARE,2200));
        assertNull(s.destinationMatch);
        assertNull(s.pickupPlace);
        assertTrue(s.accepts(returned,3068));
        s.destinationMatch=resolved();
        assertTrue(s.beginPickupDetail(3100));
    }

    @Test public void publicControlRouteCanRenderDuringAPeriodicLayoutRead() {
        OfferSession s=new OfferSession();
        long lastLayout=6860;
        long token=s.observe(NUMBERED,DEST,FARE,lastLayout);
        assertTrue(s.start(token,lastLayout));
        s.destinationMatch=resolved();
        TrackedLayout layout=new TrackedLayout();
        assertFalse(layout.needsRead(9359,lastLayout,false));
        assertFalse(layout.needsRead(10562,lastLayout,true));
        assertTrue(layout.needsRead(10562,lastLayout,false));
        layout.start(10644);
        assertFalse(layout.needsRead(10890,lastLayout,false));
        assertTrue(s.accepts(token,10890));
        assertTrue(layout.mayPresent(10890));
        assertTrue(s.isPresentable());
        assertTrue(layout.mayPresent(11824));
        assertFalse(layout.mayPresent(11894));
        for (long sample=11900; sample<15436; sample+=450) layout.matched(sample);
        assertTrue(layout.mayPresent(15436));

        // The next sampled anchors diverge. A pending lookup may no longer update the notice.
        layout.clear();
        assertTrue(s.beginVerification(16142,1250));
        assertFalse(s.isPresentable());
        s.clear();
        assertFalse(s.accepts(token,16143));
        assertTrue(layout.needsRead(18000,lastLayout,false));
    }

    @Test public void repeatedAnchorSamplesCannotExtendAnUnfinishedLayoutRead() {
        TrackedLayout layout=new TrackedLayout();
        long started=10000;
        layout.start(started);
        for (long now=started+450; now<started+OfferSession.LIMIT_MS; now+=450) {
            layout.matched(now);
            assertFalse(layout.needsRead(now,0,false));
            assertTrue(layout.mayPresent(now));
        }
        assertFalse(layout.mayPresent(started+OfferSession.LIMIT_MS));
    }

    @Test public void delayedSingleCardDoesNotCertifyAnExteriorWithASecondCard() {
        int width=40,height=60;
        int[] original=new int[width*height], animated=original.clone(), twoCards=original.clone();
        for (int y=30;y<50;y++) for (int x=8;x<32;x++) animated[y*width+x]=(x%2)*180;
        for (int y=12;y<20;y++) for (int x=8;x<32;x++) twoCards[y*width+x]=(x%2)*180;
        LayoutEvidence evidence=LayoutEvidence.fromSamples(original,width,height,7,28,33,51);
        TrackedLayout layout=new TrackedLayout();
        layout.start(1000);
        assertTrue(layout.acceptsResult(1300,false,true,evidence.matchesSamples(animated)));
        assertFalse(layout.acceptsResult(1300,false,true,evidence.matchesSamples(twoCards)));
        assertTrue(layout.acceptsResult(1300,true,false,false));
    }

    @Test public void anExpiredLayoutResultCannotBePromotedEvenWithCurrentAnchors() {
        TrackedLayout layout=new TrackedLayout();
        layout.start(1000);
        long expired=1000+OfferSession.LIMIT_MS;
        layout.matched(expired);
        assertFalse(layout.acceptsResult(expired,true,true,true));
    }

    @Test public void gradualShadeAndAnIsolatedMovingMapMarkerDoNotInvalidateTheLayout() {
        int width=40,height=60;
        int[] original=new int[width*height], shaded=new int[width*height];
        for (int y=0;y<height;y++) for (int x=0;x<width;x++) {
            int i=y*width+x;
            original[i]=70+(y/3);
            shaded[i]=original[i]+x/2+12;
        }
        original[10*width+5]=190;
        shaded[11*width+6]=209;
        LayoutEvidence evidence=LayoutEvidence.fromSamples(original,width,height,7,28,33,51);
        assertTrue(evidence.matchesSamples(shaded));
    }

    @Test public void optionalPickupReadCannotExpireAnOtherwiseCurrentPresentation() {
        TrackedLayout layout=new TrackedLayout();
        layout.start(1000,true);
        long expired=1000+OfferSession.LIMIT_MS;
        layout.matched(expired,true);
        assertFalse(layout.acceptsResult(expired,true,true,true));
        assertTrue(layout.mayPresent(expired+TrackedLayout.ANCHOR_VALIDITY_MS));
        assertFalse(layout.mayPresent(expired+OfferSession.LIMIT_MS));
    }

    @Test public void statusBandChangesPrioritizeReadingWithoutHidingContentBelowTheInset() {
        int width=40,height=60,inset=6;
        int[] original=new int[width*height], status=original.clone(), twoCards=original.clone();
        for (int x=8;x<32;x++) {
            status[2*width+x]=(x%2)*180;
            twoCards[2*width+x]=(x%2)*180;
            twoCards[inset*width+x]=(x%2)*180;
        }
        LayoutEvidence evidence=LayoutEvidence.fromSamples(original,width,height,7,28,33,51);
        assertTrue(evidence.matchesBodySamples(status,inset));
        assertFalse(evidence.matchesBodySamples(twoCards,inset));
        assertFalse(evidence.matchesBodySamples(status,0));
        assertFalse(evidence.matchesSamples(status));
        assertTrue(evidence.matchesSamples(original));
    }

    @Test public void statusReviewRechecksTheWholeLayoutWithoutRenewingItsDeadline() {
        TrackedLayout layout=new TrackedLayout();
        layout.start(1000);
        assertFalse(layout.acceptsResult(1400,false,true,false));
        assertTrue(layout.acceptsResult(1600,true,false,false));
        assertTrue(CaptureResolution.multipleOffers(DriverOffer.Rejection.OFFER_MULTIPLE_CARDS));
        layout.start(7500);
        layout.matched(7900);
        assertFalse(layout.acceptsResult(8000,true,true,true));
    }

    @Test public void displayInsetsIncludeThePortionAboveAnOffsetOverlay() {
        int width=108,height=240,displayHeight=1920;
        int[] original=new int[width*height], status=original.clone();
        for (int x=2;x<=49;x++) status[2*width+x]=((x+1)%2)*180;
        for (int x=2;x<=21;x++) status[4*width+x]=((x+1)%2)*180;
        LayoutEvidence evidence=LayoutEvidence.fromSamples(original,width,height,5,80,104,210);

        assertFalse(evidence.matchesBodySamples(status,LayoutEvidence.statusSampleLimit(34,displayHeight,height)));
        int physical=LayoutEvidence.displayStatusInset(displayHeight,true,51,34,17);
        assertEquals(51,physical);
        assertEquals(51,LayoutEvidence.displayStatusInset(displayHeight,false,0,34,17));
        assertEquals(0,LayoutEvidence.displayStatusInset(displayHeight,false,0,34,-1));
        assertEquals(0,LayoutEvidence.displayStatusInset(displayHeight,false,0,0,17));

        int limit=LayoutEvidence.statusSampleLimit(physical,displayHeight,height);
        assertEquals(6,limit);
        assertTrue(evidence.matchesBodySamples(status,limit));
        assertFalse(evidence.matchesSamples(status));
        for (int x=2;x<=21;x++) status[limit*width+x]=((x+1)%2)*180;
        assertFalse(evidence.matchesBodySamples(status,limit));
    }

    @Test public void wholeBodyMatchesAcrossChromeAndToneButDetectsNewContentInsideAndOutsideTheCard() {
        int width=40,height=60,inset=6;
        int[] original=new int[width*height];
        for (int y=32;y<40;y++) for (int x=10;x<29;x++) original[y*width+x]=(x%2)*180;
        int[] chromeAndShade=original.clone();
        for (int y=0;y<height;y++) for (int x=0;x<width;x++)
            chromeAndShade[y*width+x]=y<inset ? (x%2)*180 : original[y*width+x]+12+x/3;
        LayoutEvidence evidence=LayoutEvidence.fromSamples(original,width,height,7,28,33,51);
        assertTrue(evidence.matchesBodySamples(chromeAndShade,inset));
        assertFalse(evidence.matchesBodySamples(chromeAndShade,0));
        int[] inside=chromeAndShade.clone(), outside=chromeAndShade.clone();
        for (int x=10;x<29;x++) {
            inside[45*width+x]=(x%2)*180;
            outside[inset*width+x]=(x%2)*180;
        }
        assertEquals(LayoutEvidence.Match.EXTERIOR,evidence.compareSamples(inside,inset));
        assertEquals(LayoutEvidence.Match.DIFFERENT,evidence.compareSamples(outside,inset));
    }

    @Test public void matchingBodyMayRetainTheNoticeWithoutExtendingThePendingRead() {
        TrackedLayout layout=new TrackedLayout();
        layout.start(1000);
        layout.matched(7900,true);
        assertTrue(layout.mayPresent(8000));
        assertFalse(layout.acceptsResult(8000,true,true,true));
        assertTrue(layout.mayPresent(7900+TrackedLayout.ANCHOR_VALIDITY_MS));
        layout.matched(8001,false);
        assertFalse(layout.mayPresent(8001));
    }

    @Test public void positiveBodySurvivesACaptureGapButDoesNotHoldIndefinitelyWithoutFrames() {
        TrackedLayout layout=new TrackedLayout();
        long first=10000;
        layout.start(first,true);
        layout.matched(first,true);
        long nextFrame=first+TrackedLayout.ANCHOR_VALIDITY_MS+450;
        assertTrue(layout.mayPresent(nextFrame));
        layout.matched(nextFrame,true);
        assertTrue(layout.mayPresent(nextFrame+OfferSession.LIMIT_MS-1));
        assertFalse(layout.mayPresent(nextFrame+OfferSession.LIMIT_MS));
        assertFalse(layout.acceptsResult(first+OfferSession.LIMIT_MS,true,true,true));
    }

    @Test public void firstAmbiguousFrameAfterPositiveBodyUsesTheShortWindowAgain() {
        TrackedLayout layout=new TrackedLayout();
        long first=10000, ambiguous=11500;
        layout.start(first);
        layout.matched(first,true);
        layout.matched(ambiguous,false);
        assertEquals(TrackedLayout.ANCHOR_VALIDITY_MS,layout.remaining(ambiguous));
        assertFalse(layout.mayPresent(ambiguous+TrackedLayout.ANCHOR_VALIDITY_MS));
        assertFalse(layout.acceptsResult(ambiguous+100,false,true,false));
    }
}
