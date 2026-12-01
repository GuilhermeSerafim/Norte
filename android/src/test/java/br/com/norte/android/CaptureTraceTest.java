package br.com.norte.android;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import org.junit.Test;
import static org.junit.Assert.assertEquals;
import static br.com.norte.android.CaptureTrace.Stage.*;

public class CaptureTraceTest {
    @Test public void comparesTheEndpointsEvenWhenSummaryFormattingDiffersBetweenOcrPasses() {
        String head="UberX\nR$ 24,00\n12 min (3,4 km) est. de R$ 3,20/km\n";
        String body="3 min (1,4 km)\nRua Fictícia 119\n10 min (2,4 km)\nRua Piloto 123\nAceitar";
        String first=head+body, other=head+body.replace("119","118");
        assertEquals("preview=READ full=READ preview_summary=SKIPPED full_summary=SKIPPED pickup=DIGITS destination=SAME fare=SAME",
                CaptureTrace.pair(first,DriverOffer.readAddresses(first),other,DriverOffer.readAddresses(other)));
        String extra=head+"Texto sintético intermediário\n"+body;
        assertEquals("preview=READ full=READ preview_summary=INTERVENING_TEXT full_summary=SKIPPED pickup=SAME destination=SAME fare=SAME",
                CaptureTrace.pair(extra,DriverOffer.readAddresses(extra),first,DriverOffer.readAddresses(first)));
        String blurredRate=first.replace("est.","esl.");
        assertEquals("preview=READ full=READ preview_summary=SKIPPED full_summary=RATE_FORMAT pickup=SAME destination=SAME fare=SAME",
                CaptureTrace.pair(first,DriverOffer.readAddresses(first),blurredRate,DriverOffer.readAddresses(blurredRate)));
    }

    @Test public void reportsResolutionAndGeocodingShapeWithoutRawTextOrDigest() {
        CaptureTrace trace=new CaptureTrace(stage -> {});
        DriverOffer.Addresses addresses=new DriverOffer.Addresses("Rua Exemplo, 19, São Paulo",
                "Rua Fictícia, São Paulo");
        assertEquals("prev=NONE src=PREVIEW pixels=FIRST anchors=YES pickup=USABLE destination=NO_NUMBER",
                trace.sample(new byte[]{71},false,true,true,true,addresses));
        assertEquals("prev=PREVIEW src=FULL pixels=SAME anchors=NO pickup=USABLE destination=NO_NUMBER",
                trace.sample(new byte[]{71},true,false,true,false,addresses));
        assertEquals("AFTER_CITY",CaptureTrace.addressForm("Rua Fictícia, 18, São Paulo - texto de rodapé"));
    }

    @Test public void explainsWhyAnOfferCouldNotYieldADestinationWithoutLoggingItsText() {
        List<String> events = new ArrayList<>();
        CaptureTrace trace = new CaptureTrace(stage -> events.add(stage.toString()));
        String[] samples = {
                "UberX\nR$ 12,00\nR$ 16,00",
                "UberX\nR$ 23,00\nR$ 47,00",
                "UberX\nComfort",
                "UberX\nR$ 0,00",
                "UberX\nViagem de 1 minuto\nViagem de 2 minutos",
                "R$ 12,00\n2 min (1 km)",
                "UberX\nR$ 12,00",
                "UberX\n2 min (1 km)\nRua Teste",
                "UberX\n2 min (1 km)\n3 min (2 km)\n4 min (3 km)",
                "UberX\n2 min (1 km)\n3 min (2 km)\nAceitar"
        };
        for (String text : samples) trace.read(text, DriverOffer.readAddresses(text));
        assertEquals(Arrays.asList("OFFER_MULTIPLE_FARES_WITH_OFFER_HINT", "OFFER_MULTIPLE_CARDS", "OFFER_INVALID_FARE",
                "OFFER_MULTIPLE_TRIP_LINES", "OFFER_MISSING_MARKER", "OFFER_NO_LEGS",
                "OFFER_ONE_LEG", "OFFER_EXTRA_LEGS", "OFFER_EMPTY_DESTINATION"), events);
    }

    @Test public void distinguishesOfferMarkersWhenMultipleAmountsBlockTheRead() {
        List<String> events = new ArrayList<>();
        CaptureTrace trace = new CaptureTrace(stage -> events.add(stage.name()));
        read(trace, "R$ 12,00\nR$ 18,00");
        read(trace, "R$ 21,00\nR$ 24,00\nRua de teste");
        read(trace, "R$ 12,00\nViagem de 8 minutos\nR$ 18,00");
        read(trace, "UberX\nR$ 12,00\nR$ 18,00\nAceitar");
        read(trace, "UberX\nR$ 21,00\nR$ 24,00\nSelecionar");
        read(trace, "R$ 12,00\nComfort\nR$ 18,00\nAceitar");
        assertEquals(Arrays.asList("OFFER_MULTIPLE_FARES_NO_OFFER_MARKER", "OFFER_MULTIPLE_FARES_WITH_OFFER_HINT",
                "OFFER_MULTIPLE_FARES_WITH_ACTION", "OFFER_MULTIPLE_FARES_WITH_ACTION_PRICE_BEFORE_CATEGORY"), events);
    }

    @Test public void reportsOnlyFixedStateChangesFromUnrecognizedAndRecognizedFrames() {
        List<Enum<?>> events = new ArrayList<>();
        CaptureTrace trace = new CaptureTrace(events::add);
        trace.report(CAPTURE_STARTED);
        trace.frameReceived();
        read(trace, "  ");
        trace.frameReceived();
        read(trace, "");
        read(trace, "Rua Exemplo, 123");
        read(trace, "Rua Particular, 789");
        read(trace, "UberX\nR$ 12,00");
        trace.report(CHANGED_DURING_OCR);
        trace.report(CHANGED_DURING_OCR);
        String offer = "UberX\nA 2 min (1 km)\nRua de teste\nViagem de 3 min (2 km)\nParque de teste\nAceitar";
        read(trace, offer);
        assertEquals(Arrays.asList(CAPTURE_STARTED, FIRST_FRAME, NO_TEXT, TEXT_WITHOUT_OFFER,
                DriverOffer.Rejection.OFFER_NO_LEGS, CHANGED_DURING_OCR, OFFER_READ), events);
    }

    private static void read(CaptureTrace trace, String text) {
        trace.read(text, DriverOffer.readAddresses(text));
    }
}
