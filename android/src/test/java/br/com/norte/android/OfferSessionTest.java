package br.com.norte.android;

import java.time.LocalDate;
import java.util.Collections;
import org.junit.Test;
import static org.junit.Assert.*;

public class OfferSessionTest {
    private static final String PICKUP="Av. Paulista, 119 - Paraíso, São Paulo - SP";
    private static final String DEST="Av. Paulista, 1578 - Bela Vista, São Paulo - SP";
    private static final String OTHER=DEST.replace("1578","1573");

    @Test public void verifiedCardPixelsKeepTheOfferDuringRepeatedUnusableAddressReads() {
        OfferSession session=new OfferSession();
        long token=session.observe("Rua Piloto","Rua Exemplo",2400,100);
        assertTrue(session.start(token,100));
        for (long time : new long[]{150,650,1350,2350}) {
            assertTrue(session.beginVerification(time));
            assertEquals(OfferSession.Decision.VERIFY,session.assess("Rua Piioto","Rua Exernplo",2400));
            assertTrue(session.confirmVisibleCard(true,true));
            assertFalse(session.expireVerification(time+OfferSession.VERIFICATION_MS));
            assertTrue(session.isPresentable());
        }
        assertEquals(token,session.currentToken());
        assertFalse(session.start(token,3000));
        assertTrue(session.beginVerification(3100));
        assertFalse(session.confirmVisibleCard(true,false));
        assertFalse(session.confirmVisibleCard(false,true));
        assertTrue(session.expireVerification(3100+OfferSession.VERIFICATION_MS));
        session.clear();
        assertFalse(session.confirmVisibleCard(true,true));
    }

    @Test public void visualConfirmationPreservesASecondReadThatCanImproveTheAddress() {
        OfferSession session=new OfferSession();
        session.observe("Av. Paulista",DEST,2400,100);
        assertEquals(OfferSession.Decision.VERIFY,session.assess(PICKUP,DEST,2400));
        assertTrue(session.confirmVisibleCard(true,true));
        assertEquals(OfferSession.Decision.REFINE,session.assess(PICKUP,DEST,2400));
    }

    @Test public void lossOfThePrintedCardShortensAnOngoingMapCheck() {
        OfferSession session=new OfferSession();
        session.observe(PICKUP,DEST,2400,100);
        assertTrue(session.beginVerification(200,TrackedLayout.FRAME_ABSENCE_MS));
        assertTrue(session.beginVerification(700,OfferSession.VERIFICATION_MS));
        assertFalse(session.beginVerification(800,TrackedLayout.FRAME_ABSENCE_MS));
        assertFalse(session.expireVerification(1449));
        assertTrue(session.expireVerification(1450));
    }

    @Test public void holdingRequiresExactlyOneProductAndOneAction() {
        String controls="UberX\nR$ 24,00\nAceitar";
        assertTrue(DriverOffer.singleCardControls(controls));
        assertFalse(DriverOffer.singleCardControls(controls+"\nSelecionar"));
        assertFalse(DriverOffer.singleCardControls("Comfort\n"+controls));
        assertFalse(DriverOffer.singleCardControls("Buscando viagens\nUberX"));
    }

    @Test public void partialReadCannotReplaceAnOfferOrRestartItsLookup() {
        OfferSession s=new OfferSession();
        long first=s.observe(PICKUP,DEST,2400,100);
        assertTrue(s.start(first,100));
        assertEquals(OfferSession.Decision.VERIFY,s.assess(PICKUP,"Av. Paulista",2400));
        assertEquals(OfferSession.Decision.VERIFY,s.assess(PICKUP,"Av. Paulista",2400));
        s.suspendPresentation();
        assertEquals(OfferSession.Decision.SAME,s.assess(PICKUP,DEST,2400));
        s.confirmFrame();
        assertEquals(first,s.currentToken());
        assertFalse(s.start(first,1400));
    }

    @Test public void repeatedUnusablePickupCannotReplaceOfferWithStableDestinationAndUnknownFare() {
        OfferSession session=new OfferSession();
        String original="Rua Piloto, Bairro do Teste, São Paulo";
        String noisy="Rua Piioto de 17 Selo, Bairro do Tste, São Paulo";
        assertNull(CapitalAddress.read(original));
        assertNull(CapitalAddress.read(noisy));
        long token=session.observe(original,DEST,2400,100);
        assertTrue(session.start(token,110));
        AddressGeocoder.Match match=new AddressGeocoder.Match(new DestinationContext.Point(-23.56,-46.65),"");
        session.destinationMatch=match;
        RoutePavementClient.Result route=RoutePavementClient.Result.unavailable();
        session.pavement=route;

        assertEquals(OfferSession.Decision.VERIFY,session.assess(noisy,DEST,0));
        assertEquals(OfferSession.Decision.VERIFY,session.assess(noisy,DEST,0));
        assertFalse(session.hasCandidate());
        assertEquals(token,session.currentToken());
        assertSame(match,session.destinationMatch);
        assertSame(route,session.pavement);
        assertEquals(6200,session.remaining(900));
        assertFalse(session.start(token,900));
    }

    @Test public void pendingResultWithUnreadablePickupRequiresFreshVisualProofToBecomePresentable() {
        OfferSession session=new OfferSession();
        long token=session.observe("Rua Piloto",DEST,0,100);
        assertTrue(session.start(token,110));
        assertTrue(session.beginVerification(200));
        AddressGeocoder.Match match=new AddressGeocoder.Match(new DestinationContext.Point(-23.56,-46.65),"");
        assertTrue(session.accepts(token,250));
        session.destinationMatch=match;

        assertEquals(OfferSession.Decision.VERIFY,session.assess("Rua Piioto de 17 Selo",DEST,0));
        assertFalse(session.confirmVisibleCard(false,true));
        assertFalse(session.isPresentable());
        assertTrue(session.expireVerification(200+OfferSession.VERIFICATION_MS));
        session.suspendPresentation();
        assertFalse(session.confirmVisibleCard(false,false));
        assertFalse(session.confirmVisibleCard(true,false));
        assertFalse(session.isPresentable());
        assertSame(match,session.destinationMatch);

        assertTrue(session.confirmVisibleCard(true,true));
        assertTrue(session.isPresentable());
        assertEquals(token,session.currentToken());
        assertSame(match,session.destinationMatch);
        assertFalse(session.start(token,1000));
    }

    @Test public void freshSingleCardWithSameReadableDestinationCanConfirmThePendingDestinationOnly() {
        OfferSession session=new OfferSession();
        long token=session.observe("Rua Piloto",DEST,2400,100);
        assertNull(session.pickupPlace);
        assertTrue(session.start(token,110));
        assertTrue(session.beginVerification(200));
        AddressGeocoder.Match match=new AddressGeocoder.Match(new DestinationContext.Point(-23.56,-46.65),"");
        session.destinationMatch=match;
        session.pavement=RoutePavementClient.Result.unavailable();

        assertFalse(session.isPresentable());
        assertEquals(OfferSession.Decision.SAME,session.assess("Rua Piioto de 17 Selo",DEST,0,true));
        assertFalse(session.isPresentable());
        session.confirmFrame();
        assertTrue(session.isPresentable());
        assertFalse(session.expireVerification(200+OfferSession.VERIFICATION_MS));
        assertEquals(token,session.currentToken());
        assertSame(match,session.destinationMatch);
        assertNull(session.pickupPlace);
        assertEquals(RoutePavementClient.UNAVAILABLE,session.pavement.summary);
        assertFalse(session.start(token,1100));
    }

    @Test public void destinationOnlyConfirmationRequiresSingleCardControlsAndNoContradictoryFields() {
        String noise="Rua Piioto de 17 Selo";
        OfferSession unreadablePickup=new OfferSession();
        unreadablePickup.observe("Rua Piloto",DEST,2400,100);
        assertEquals(OfferSession.Decision.VERIFY,unreadablePickup.assess(noise,DEST,0,false));
        assertEquals(OfferSession.Decision.VERIFY,unreadablePickup.assess(noise,DEST,0,false));
        assertEquals(OfferSession.Decision.VERIFY,unreadablePickup.assess(noise,DEST,2500,true));
        assertEquals(OfferSession.Decision.NEW,unreadablePickup.assess(noise,DEST,2500,true));

        OfferSession readablePickup=new OfferSession();
        readablePickup.observe(PICKUP,DEST,2400,100);
        assertEquals(OfferSession.Decision.VERIFY,readablePickup.assess(noise,DEST,0,true));
        assertEquals(OfferSession.Decision.VERIFY,readablePickup.assess(noise,DEST,0,true));

        OfferSession unreadableDestination=new OfferSession();
        unreadableDestination.observe("Rua Piloto","Rua Exemplo",2400,100);
        assertEquals(OfferSession.Decision.VERIFY,unreadableDestination.assess(noise,"Rua Exemplo",0,true));
    }

    @Test public void differentReadablePickupCanReplaceTheOfferEvenWithoutItsFare() {
        OfferSession session=new OfferSession();
        long token=session.observe(PICKUP,DEST,2400,100);
        assertTrue(session.start(token,110));
        String different=PICKUP.replace("119","121");
        assertNotNull(CapitalAddress.read(different));
        assertEquals(OfferSession.Decision.VERIFY,session.assess(different,DEST,0,true));
        assertEquals(OfferSession.Decision.NEW,session.assess(different,DEST,0,true));
        long next=session.observe(different,DEST,0,900);
        assertNotEquals(token,next);
        assertFalse(session.accepts(token,901));
        assertTrue(session.start(next,901));
    }

    @Test public void provedDifferentDestinationCanReplaceOfferWithUnusablePickupAndNoFare() {
        OfferSession session=new OfferSession();
        String unreadable="Rua Piloto de 17";
        assertNull(CapitalAddress.read(unreadable));
        session.observe(unreadable,DEST,2400,100);
        assertEquals(OfferSession.Decision.VERIFY,session.assess(unreadable,OTHER,0,true));
        assertEquals(OfferSession.Decision.NEW,session.assess(unreadable,OTHER,0,true));
    }

    @Test public void samePartiallyReadOfferCanEnterAgainAfterThePreviousOneDisappears() {
        OfferSession session=new OfferSession();
        String partial="Rua Piloto, Bairro do Teste, São Paulo";
        long token=session.observe(partial,DEST,0,100);
        assertTrue(session.start(token,110));
        session.clear();

        assertEquals(OfferSession.Decision.NEW,session.assess(partial,DEST,0));
        long next=session.observe(partial,DEST,0,900);
        assertNotEquals(token,next);
        assertFalse(session.accepts(token,901));
        assertTrue(session.start(next,901));
    }

    @Test public void anotherNumberInTheSameStreetRequiresTwoReadsAndClearsOldCallbacks() {
        OfferSession s=new OfferSession();
        long first=s.observe(PICKUP,DEST,2400,100);
        assertTrue(s.start(first,100));
        assertEquals(OfferSession.Decision.VERIFY,s.assess(PICKUP,OTHER,2400));
        assertEquals(OfferSession.Decision.SAME,s.assess(PICKUP,DEST,2400));
        assertEquals(OfferSession.Decision.VERIFY,s.assess(PICKUP,OTHER,2400));
        assertEquals(OfferSession.Decision.NEW,s.assess(PICKUP,OTHER,2400));
        long next=s.observe(PICKUP,OTHER,2400,900);
        assertNotEquals(first,next);
        assertFalse(s.accepts(first,901));
    }

    @Test public void alternatingTwoUnresolvableOcrStringsDoesNotOpenAnotherOffer() {
        OfferSession s=new OfferSession();
        long first=s.observe("Rua Piloto","Rua Exemplo",2400,100);
        for (int i=0;i<9;i++) {
            assertEquals(OfferSession.Decision.VERIFY,s.assess("Rua Piioto 1","Rua Exernplo",2400));
            assertEquals(OfferSession.Decision.SAME,s.assess("Rua Piloto","Rua Exemplo",2400));
        }
        assertEquals(first,s.currentToken());
        s.clear();
        assertEquals(OfferSession.Decision.NEW,s.assess("Rua Piloto","Rua Exemplo",2400));
    }

    @Test public void confirmedPickupRecoveryKeepsTokenDestinationResultAndOriginalDeadline() {
        OfferSession s=new OfferSession();
        long first=s.observe("Av. Paulista",DEST,2400,100);
        assertTrue(s.start(first,110));
        assertEquals(OfferSession.Decision.VERIFY,s.assess(PICKUP,DEST,2400));
        assertEquals(OfferSession.Decision.REFINE,s.assess(PICKUP,DEST,2400));
        s.refine(PICKUP,DEST,2400);
        assertTrue(s.accepts(first,500));
        s.destinationMatch=new AddressGeocoder.Match(new DestinationContext.Point(-23.56,-46.65),"");
        assertTrue(s.retryWithPickup());
        assertTrue(s.start(first,510));
        assertFalse(s.retryWithPickup());
        assertNotNull(s.destinationMatch.point);
        assertEquals(6590,s.remaining(510));
    }

    @Test public void aPreviouslyEmptyPickupCanBeRecoveredWithTheSameDestination() {
        OfferSession s=new OfferSession();
        s.observe("",DEST,2400,100);
        assertEquals(OfferSession.Decision.VERIFY,s.assess(PICKUP,DEST,2400));
        assertEquals(OfferSession.Decision.REFINE,s.assess(PICKUP,DEST,2400));
    }

    @Test public void aDifferentStreetDoesNotRefineAPartialPickup() {
        OfferSession s=new OfferSession();
        s.observe("Rua Augusta",DEST,2400,100);
        assertEquals(OfferSession.Decision.VERIFY,s.assess(PICKUP,DEST,2400));
        assertEquals(OfferSession.Decision.NEW,s.assess(PICKUP,DEST,2400));
    }

    @Test public void anExplicitDifferentNumberDoesNotRefineAPartialPickup() {
        OfferSession s=new OfferSession();
        s.observe("Av. Paulista, 120",DEST,2400,100);
        assertEquals(OfferSession.Decision.VERIFY,s.assess(PICKUP,DEST,2400));
        assertEquals(OfferSession.Decision.NEW,s.assess(PICKUP,DEST,2400));
    }

    @Test public void anExplicitDifferentNumberDoesNotRefineAPartialDestination() {
        OfferSession s=new OfferSession();
        s.observe(PICKUP,"Av. Paulista, 1573",2400,100);
        assertEquals(OfferSession.Decision.VERIFY,s.assess(PICKUP,DEST,2400));
        assertEquals(OfferSession.Decision.NEW,s.assess(PICKUP,DEST,2400));
    }

    @Test public void aMissingNumberCanBeRecoveredForTheSameStreetAndDistrict() {
        OfferSession s=new OfferSession();
        s.observe(PICKUP,"Av. Paulista - Bela Vista, São Paulo - SP",2400,100);
        assertEquals(OfferSession.Decision.VERIFY,s.assess(PICKUP,DEST,2400));
        assertEquals(OfferSession.Decision.REFINE,s.assess(PICKUP,DEST,2400));
    }

    @Test public void theSameNumberCanBeCompletedWithTheMissingCity() {
        OfferSession s=new OfferSession();
        s.observe(PICKUP,"Av. Paulista, 1578",2400,100);
        assertEquals(OfferSession.Decision.VERIFY,s.assess(PICKUP,DEST,2400));
        assertEquals(OfferSession.Decision.REFINE,s.assess(PICKUP,DEST,2400));
    }

    @Test public void debugTraceNamesOnlyFieldsThatActuallyReplacedAnExistingOffer() {
        java.util.List<String> changes=new java.util.ArrayList<>();
        OfferSession session=new OfferSession(changes::add);
        session.observe("Rua Piloto 123","Rua Teste 456",1800,10);
        session.observe("R. Piloto, 123","Rua Teste, 456",0,20);
        session.observe("Rua Piloto 12","Rua Teste 456",0,30);
        session.observe("Rua Piloto 12","Rua Teste 456",1800,40);
        session.observe("Rua Piloto 12","Rua Teste 456 extra",1900,50);
        session.clear();
        session.observe("Outra rua","Outro destino",1200,60);
        assertEquals(java.util.Arrays.asList("pickup=DIGITS destination=SAME fare=UNAVAILABLE",
                "pickup=SAME destination=APPENDED fare=CHANGED"),changes);
    }

    @Test public void trackedCardSurvivesPartialThenBlankButCannotRenewItsGracePeriod() {
        OfferSession session=new OfferSession();
        session.observe("A","B",2400,100);
        assertTrue(session.beginVerification(1000,1250));
        String partial="UberX\n3 min (1 km)\nAceitar";
        assertTrue(session.retryUncertainFrame(partial,DriverOffer.readAddresses(partial),1100,true));
        assertTrue(session.retryUncertainFrame("",DriverOffer.readAddresses(""),1700,true));
        assertFalse(session.beginVerification(2100,1250));
        assertFalse(session.retryUncertainFrame("",DriverOffer.readAddresses(""),2250,true));
        assertTrue(session.expireVerification(2250));
    }

    @Test public void partialCardCanBeRecheckedOnlyWithinTheOriginalVerificationWindow() {
        OfferSession session=new OfferSession();
        long first=session.observe("A","B",2400,100);
        assertTrue(session.start(first,105));
        assertTrue(session.beginVerification(1000));
        String covered="UberX\nR$ 24,00\n3 min (1 km)\nAceitar";
        assertTrue(session.retryUncertainFrame(covered,1100));
        assertFalse(session.isPresentable());
        assertFalse(session.beginVerification(1200));
        assertFalse(session.retryUncertainFrame(covered,1750));
        assertEquals(first,session.observe("A","B",2400,1800));
        assertFalse(session.start(first,1801));
    }
    @Test public void oneEmptyFrameInsideVerificationPreservesTheSameOfferAndLookup() {
        OfferSession session=new OfferSession();
        long offer=session.observe("A","B",2400,100);
        assertTrue(session.start(offer,110));
        session.pavement=RoutePavementClient.Result.unavailable();
        RoutePavementClient.Result route=session.pavement;
        assertTrue(session.beginVerification(1000));

        assertTrue(session.retryUncertainFrame("\n ",1100));
        assertFalse(session.isPresentable());
        assertFalse(session.beginVerification(1300));
        assertEquals(offer,session.observe("A","B",2400,1500));
        assertFalse(session.isRetryingUncertainFrame());
        assertSame(route,session.pavement);
        assertFalse(session.start(offer,1501));
        assertEquals(100+OfferSession.LIMIT_MS-1501,session.remaining(1501));
        assertFalse(session.expireVerification(1750));
    }

    @Test public void blankRetryNeedsAPreviousOfferAndCannotExtendVerification() {
        OfferSession session=new OfferSession();
        assertFalse(session.retryUncertainFrame("",0));
        long offer=session.observe("A","B",2400,100);
        assertTrue(session.start(offer,100));
        assertFalse(session.retryUncertainFrame("",110));
        assertTrue(session.beginVerification(1000));
        assertFalse(session.retryUncertainFrame("Buscando viagens",1050));
        assertFalse(session.retryUncertainFrame("UberX R$ 22,00\nUberX R$ 30,00",1050));
        assertTrue(session.retryUncertainFrame("",1749));
        assertFalse(session.retryUncertainFrame("",1749));
        assertTrue(session.expireVerification(1750));
        assertFalse(session.retryUncertainFrame("",1751));
        session.clear();
        assertFalse(session.isRetryingUncertainFrame());
        assertFalse(session.accepts(offer,1800));
    }

    @Test public void newOfferAfterOneBlankNeverInheritsThePreviousRouteOrItsCallbacks() {
        OfferSession session=new OfferSession();
        long first=session.observe("A","B",2400,100);
        assertTrue(session.start(first,110));
        session.pavement=RoutePavementClient.Result.unavailable();
        assertTrue(session.beginVerification(200));
        assertTrue(session.retryUncertainFrame("",250));
        long next=session.observe("A","C",2400,300);
        assertNotEquals(first,next);
        assertNull(session.pavement);
        assertFalse(session.isRetryingUncertainFrame());
        assertFalse(session.accepts(first,301));
        assertTrue(session.start(next,301));
    }

    @Test public void verificationFreezesUpdatesAndExpiresOnlyOnceFromTheFirstChangedFrame() {
        OfferSession session=new OfferSession();
        assertFalse(session.beginVerification(0));
        long offer=session.observe("A","B",2400,100);
        assertTrue(session.start(offer,100));

        assertTrue(session.beginVerification(146));
        assertFalse(session.isPresentable());
        assertTrue(session.accepts(offer,150));
        assertFalse(session.beginVerification(600));
        assertFalse(session.expireVerification(895));
        assertTrue(session.expireVerification(896));
        assertFalse(session.expireVerification(897));
        assertFalse(session.beginVerification(1000));
        assertFalse(session.isPresentable());

        assertEquals(offer,session.observe("A","B",2400,1100));
        assertTrue(session.isPresentable());
        assertFalse(session.start(offer,1100));
        assertTrue(session.beginVerification(1200));
    }

    @Test public void confirmationCancelsWithdrawalAndKeepsResultsReceivedWhileFrozen() {
        OfferSession session=new OfferSession();
        long offer=session.observe("A","B",2400,100);
        assertTrue(session.start(offer,100));
        assertTrue(session.beginVerification(150));
        assertTrue(session.accepts(offer,230));
        session.pavement=RoutePavementClient.Result.unavailable();
        RoutePavementClient.Result route=session.pavement;
        assertFalse(session.isPresentable());

        assertEquals(offer,session.observe("A","B",2400,300));
        assertTrue(session.isPresentable());
        assertSame(route,session.pavement);
        assertFalse(session.expireVerification(900));
        assertFalse(session.start(offer,901));
    }

    @Test public void replacingOrClearingTheOfferDiscardsTheHeldResultAndTimerImmediately() {
        OfferSession session=new OfferSession();
        long first=session.observe("A","B",2400,100);
        assertTrue(session.start(first,110));
        session.pavement=RoutePavementClient.Result.unavailable();
        assertTrue(session.beginVerification(146));

        long second=session.observe("A","C",2400,200);
        assertNotEquals(first,second);
        assertNull(session.pavement);
        assertFalse(session.accepts(first,201));
        assertFalse(session.expireVerification(896));

        assertTrue(session.start(second,900));
        assertTrue(session.beginVerification(910));
        session.clear();
        assertFalse(session.expireVerification(1660));
        assertFalse(session.accepts(second,1661));
        assertFalse(session.isPresentable());
    }

    @Test public void repeatedFramesKeepDeadlineAndRejectOldCallbacks() {
        OfferSession s=new OfferSession();
        long first=s.observe("MASP, SP","Morumbi, SP",2400,100);
        assertTrue(s.start(first,100));
        assertEquals(first,s.observe("MASP,  SP","Morumbi, SP",0,1200));
        assertFalse(s.start(first,1200));
        assertFalse(s.accepts(first,7101));
        long second=s.observe("MASP, SP","Morumbi, SP",1800,7200);
        assertNotEquals(first,second); assertTrue(s.start(second,7200));
        assertFalse(s.accepts(first,7300)); assertTrue(s.accepts(second,7300));
        s.clear();
        assertFalse(s.accepts(second,7400));
        assertNotEquals(second,s.observe("MASP, SP","Morumbi, SP",1800,7500));
    }
    @Test public void newDestinationInvalidatesPendingRequest() {
        OfferSession s=new OfferSession();
        long a=s.observe("A","B",0,0);
        s.start(a,10);
        long b=s.observe("A","C",0,20);
        assertFalse(s.accepts(a,30));
        assertTrue(s.start(b,30));
    }

    @Test public void restoresUsefulResultsAfterSlowConfirmationWithoutRepeatingTheRequest() {
        OfferSession session=new OfferSession();
        long offer=session.observe("A","B",2400,100);
        assertTrue(session.start(offer,100));
        DestinationContext.Point point=new DestinationContext.Point(-23.56,-46.65);
        session.destinationMatch=new AddressGeocoder.Match(point,"");
        session.suspendPresentation();
        assertFalse(session.isPresentable());

        // The route may complete while the changed frame is still being checked.
        assertTrue(session.accepts(offer,500));
        RoutePavementClient.Result route=RoutePavementClient.Result.forRoute(false,LocalDate.now(),Collections.emptyList());
        session.pavement=route;
        assertFalse(session.isPresentable());
        long afterDeadline=100+OfferSession.LIMIT_MS+1;
        assertEquals(offer,session.observe("A","B",2400,afterDeadline));
        assertTrue(session.isPresentable());
        assertSame(point,session.destinationMatch.point);
        assertSame(route,session.pavement);
        assertFalse(session.start(offer,afterDeadline));
    }

    @Test public void aDifferentOfferDropsSuspendedResultsAndRejectsTheOldCallback() {
        OfferSession session=new OfferSession();
        long old=session.observe("A","B",2400,100);
        assertTrue(session.start(old,100));
        session.destinationMatch=new AddressGeocoder.Match(new DestinationContext.Point(-23.56,-46.65),"");
        session.pavement=RoutePavementClient.Result.unavailable();
        session.suspendPresentation();

        long next=session.observe("A","C",2400,1300);
        assertNotEquals(old,next);
        assertTrue(session.isPresentable());
        assertNull(session.destinationMatch);
        assertNull(session.pavement);
        assertFalse(session.accepts(old,1300));
        assertTrue(session.start(next,1300));
    }
}
