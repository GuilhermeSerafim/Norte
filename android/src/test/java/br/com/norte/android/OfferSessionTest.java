package br.com.norte.android;

import java.time.LocalDate;
import java.util.Collections;
import org.junit.Test;
import static org.junit.Assert.*;

public class OfferSessionTest {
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
