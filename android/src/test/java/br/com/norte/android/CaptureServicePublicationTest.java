package br.com.norte.android;

import org.junit.Test;
import static org.junit.Assert.*;

public class CaptureServicePublicationTest {
    @Test public void dataWaitsForASubsequentPositiveFrameOfTheSameOffer() {
        CaptureService.Publication<String> publication = new CaptureService.Publication<>();
        publication.begin(1);
        publication.sampled();
        assertEquals("old", publication.publish(1, () -> "old"));
        publication.dataReceived(1);
        assertNull(publication.publish(1, () -> "destination"));
        assertEquals("old", publication.displayed());

        publication.sampled();
        assertEquals("destination", publication.publish(1, () -> "destination"));
        publication.dataReceived(1);
        assertNull(publication.publish(1, () -> "route"));
        assertEquals("destination", publication.displayed());
        publication.sampled();
        assertEquals("route", publication.publish(1, () -> "route"));
    }

    @Test public void matchingTheOldPrintOnATwoCardFrameOnlyHoldsTheDisplayedSnapshot() {
        CaptureService.Publication<String> publication = new CaptureService.Publication<>();
        publication.begin(1);
        publication.sampled();
        assertEquals("old", publication.publish(1, () -> "old"));
        publication.dataReceived(1);
        publication.sampled();

        assertEquals(CaptureService.FrameProof.PRINT_ONLY, CaptureService.FrameProof.assess(false,true));
        assertFalse(publication.suspendIfUnproven(true));
        assertEquals("old", publication.displayed());
        assertEquals(CaptureService.FrameProof.CONFIRMED, CaptureService.FrameProof.assess(true,false));
    }

    @Test public void missingPrintSuspendsTheSnapshotWithoutArchivingPendingResults() {
        OfferSession session = new OfferSession();
        long token=session.observe("Rua Exemplo, 120, S\u00e3o Paulo","Rua Modelo, 40, S\u00e3o Paulo",0,100);
        assertTrue(session.start(token,110));
        CaptureService.Publication<String> publication = new CaptureService.Publication<>();
        publication.begin(token);
        publication.sampled();
        assertEquals("old", publication.publish(token, () -> "old"));
        publication.dataReceived(token);

        assertEquals(CaptureService.FrameProof.NONE,CaptureService.FrameProof.assess(false,false));
        assertTrue(session.beginVerification(180));
        assertTrue(publication.suspendIfUnproven(false));
        assertNull(publication.displayed());
        assertFalse(session.isPresentable());
        assertTrue(session.accepts(token,200));
        assertFalse(session.start(token,200));
        assertEquals(token,session.currentToken());

        publication.sampled();
        session.confirmFrame();
        assertEquals("saved result", publication.publish(token, () -> "saved result"));
    }

    @Test public void aMapAmbiguityOrDifferentTokenCannotPublishPendingData() {
        CaptureService.Publication<String> publication = new CaptureService.Publication<>();
        publication.begin(1);
        publication.sampled();
        publication.dataReceived(1);

        publication.sampled();
        assertNull(publication.publish(-1, () -> "ambiguous or map"));
        assertNull(publication.publish(2, () -> "different offer"));
        assertNull(publication.displayed());
        publication.suspend();
        assertNull(publication.displayed());
    }

    @Test public void archiveClearsTheSnapshotAndIgnoresLateDataForTheOldToken() {
        CaptureService.Publication<String> publication = new CaptureService.Publication<>();
        publication.begin(1);
        publication.sampled();
        assertEquals("old", publication.publish(1, () -> "old"));
        publication.dataReceived(1);

        publication.begin(-1);
        assertNull(publication.displayed());
        publication.sampled();
        assertNull(publication.publish(1, () -> "late"));
        publication.begin(2);
        publication.dataReceived(1);
        assertEquals("new", publication.publish(2, () -> "new"));
    }
}
