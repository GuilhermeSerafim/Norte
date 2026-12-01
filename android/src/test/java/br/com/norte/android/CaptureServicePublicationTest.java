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
