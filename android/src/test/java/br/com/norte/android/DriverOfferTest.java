package br.com.norte.android;

import org.junit.Test;
import static org.junit.Assert.*;

public class DriverOfferTest {
    @Test public void repeatsAnIncompletePickupReadBeforeLookingUpThePaulistaOffer() {
        String paulista="Uber Black\nR$ 27,18\nA 4 min (2,4 km) de distância\n"
                +"Av. Paulista, 119 -\nParaíso, São Paulo - SP\nViagem de 10 minutos (2,4 km)\n"
                +"Av. Paulista, 1578 -\nBela Vista, São Paulo - SP\nAceitar";
        DriverOffer.Addresses preview=DriverOffer.addresses(paulista.replace("A 4 min (2,4 km)", "A ? min"));
        DriverOffer.Addresses detailed=DriverOffer.addresses(paulista);
        assertNotNull(preview);
        assertTrue(preview.needsSharperPickup());
        assertFalse(detailed.needsSharperPickup());
        assertTrue(detailed.recoversPickupFor(preview));
        assertFalse(preview.recoversPickupFor(preview));
        assertFalse(DriverOffer.addresses(paulista.replace("1578", "1573")).recoversPickupFor(preview));
        assertFalse(DriverOffer.addresses(paulista.replace("Bela Vista, São Paulo - SP", ""))
                .recoversPickupFor(preview));
        assertFalse(DriverOffer.addresses(paulista.replace("São Paulo", "Guarulhos")).needsSharperPickup());
    }
    @Test public void extractsEndpointsIndependentlyOfFare() {
        String card="UberX\nA 2 min (1 km) de distância\nMASP, São Paulo - SP\nViagem de 18 min (7 km)\nDestino: Morumbi Shopping, São Paulo - SP\nAceitar";
        DriverOffer.Addresses a=DriverOffer.addresses(card);
        assertEquals("MASP, São Paulo - SP",a.pickup);
        assertEquals("Morumbi Shopping, São Paulo - SP",a.destination);
        assertNull(DriverOffer.addresses(card+"\n"+card));
        assertEquals("",DriverOffer.addresses(card.replace("A 2 min (1 km)","")).pickup);
    }
    @Test public void retainsDestinationInSingleLineOcr() {
        String text="UberX R$ 24,00 A 2 min (1 km) MASP, São Paulo - SP Viagem de 18 min (7 km) Destino: Morumbi Shopping, São Paulo - SP Aceitar";
        DriverOffer.Addresses a=DriverOffer.addresses(text);
        assertEquals("MASP, São Paulo - SP",a.pickup);
        assertEquals("Morumbi Shopping, São Paulo - SP",a.destination);
    }
    @Test public void readsCompleteSimulatorAddressesWithoutADestinationLabel() {
        String card="Comfort · Oferta fictícia\nR$ 18,99\n+ R$ 2,50 incluído\nA 3 min (1,7 km) de distância\n"
                +"Av. Paulista, 1578 -\nBela Vista, São Paulo - SP\nViagem de 16 minutos (4,6 km)\n"
                +"Av. Brigadeiro Luís Antônio, 4131 -\nMoema, São Paulo - SP\nAceitar\nPausar Próxima Prints";
        DriverOffer.Addresses addresses=DriverOffer.addresses(card);
        assertNotNull(addresses);
        CapitalAddress pickup=CapitalAddress.read(addresses.pickup);
        CapitalAddress destination=CapitalAddress.read(addresses.destination);
        assertNotNull(pickup);
        assertNotNull(destination);
        assertEquals("1578",pickup.number);
        assertEquals("bela vista",pickup.district);
        assertEquals("4131",destination.number);
        assertEquals("moema",destination.district);
        CapitalAddress withoutDash=CapitalAddress.read(addresses.pickup.replace("1578 -","1578"));
        assertNotNull(withoutDash);
        assertEquals("bela vista",withoutDash.district);
        CapitalAddress withPeriod=CapitalAddress.read(addresses.destination.replace("4131 -","4131."));
        assertNotNull(withPeriod);
        assertEquals("moema",withPeriod.district);
    }
    private static final String FIRST = "UberX · Oferta fictícia\nR$ 24,00\nA 2 min (1,0 km)\nAv. Paulista, Bela Vista\n"
            + "Viagem de 18 minutos (7,0 km)\nDestino: Morumbi Shopping, São Paulo - SP\nAceitar\nPausar Próxima Prints";
    private static final String STREET_CARD = "UberX\nR$ 27,18\n12 min (3,4 km) esl. de R$ 3,20/km\nPagamento no app\n"
            + "A 4 min (2,4 km) de distância\nRua Vergueiro\nViagem de 10 minutos (2,4 km)\nAv. Paulista, 1578\nAceitar";

    @Test public void readsTheSameStreetAndNamedDestinationAcrossSummaryReadings() {
        String pickup="R. dos Lumes, Vila de Teste,\nSão Paulo";
        String destination="Shopping Estrela de Papel, Vila de Teste, São\nPaulo";
        String card=STREET_CARD.replace("Rua Vergueiro",pickup).replace("Av. Paulista, 1578",destination)
                .replace("Pagamento no app","+ R$ 2,30 incluído\nPagamento no app");
        OfferSession session=new OfferSession();
        long id=-1;
        String splitUnit=card.replace("A 4 min (2,4 km)","A 4 min (2,4 k m)");
        String damagedMinutes=card.replace("A 4 min","A 4 rnin");
        for (String frame : new String[]{card,splitUnit,splitUnit,damagedMinutes,card.replace("esl.", "est."),card}) {
            DriverOffer.AddressRead read=DriverOffer.readAddresses(frame);
            assertNull(read.rejection);
            assertEquals(pickup,read.addresses.pickup);
            assertEquals(destination,read.addresses.destination);
            int cents=(int)Math.round(100*DriverOffer.parse(frame).fare);
            assertEquals(2718,cents);
            if (id<0) {
                id=session.observe(read.addresses.pickup,read.addresses.destination,cents,0);
                assertTrue(session.start(id,1));
            } else {
                assertEquals(OfferSession.Decision.SAME,session.assess(read.addresses.pickup,read.addresses.destination,cents));
                assertEquals(id,session.currentToken());
                assertFalse(session.start(id,10));
            }
        }
    }

    @Test public void namedDestinationCannotRescueCompetingCardsPricesOrRealLegs() {
        String card=STREET_CARD.replace("Av. Paulista, 1578","Shopping Estrela de Papel");
        for (String ambiguous : new String[]{card+"\n"+card,card.replace("Aceitar","Aceitar\nAceitar"),
                card.replace("Pagamento no app","R$ 22,22"),
                card.replace("Pagamento no app","A 1 min (1 km)"),
                card.replace("12 min", "Viagem de 12 min"),
                card.replace("Shopping Estrela","A 1 min (1 km)\nShopping Estrela")}) {
            assertNotNull(DriverOffer.readAddresses(ambiguous).rejection);
            assertNull(DriverOffer.parse(ambiguous));
        }
        assertNull(DriverOffer.parse(card.replace("10 minutos (2,4 km)", "10 minutos (240 km)")));
    }

    @Test public void separatesStreetAddressesFromTheFinancialSummaryAndPaymentLine() {
        for (String card : new String[] {STREET_CARD, STREET_CARD.replace("esl.", "est."),
                STREET_CARD.replace("Pagamento no app\n", "")}) {
            DriverOffer.AddressRead read=DriverOffer.readAddresses(card);
            assertNull(read.rejection);
            assertEquals("Rua Vergueiro",read.addresses.pickup);
            assertEquals("Av. Paulista, 1578",read.addresses.destination);
            assertNull(CapitalAddress.read(read.addresses.pickup));
            assertNull(CapitalAddress.read(read.addresses.destination));
            assertEquals(27.18,DriverOffer.parse(card).fare,.001);
        }
    }

    @Test public void keepsAddressRolesWithUnreadableLegsAndWrappedLocalities() {
        String card=STREET_CARD.replace("A 4 min (2,4 km) de distância\n", "A ? min\n")
                .replace("Viagem de 10 minutos (2,4 km)\n", "Viagem de ? minutos\n")
                .replace("Rua Vergueiro", "Rua Vergueiro, 100 -\nLiberdade, São Paulo - SP")
                .replace("Av. Paulista, 1578", "Av. Paulista, 1578\nBela Vista, São Paulo - SP");
        DriverOffer.Addresses read=DriverOffer.addresses(card);
        assertNotNull(read);
        assertEquals("Rua Vergueiro, 100 -\nLiberdade, São Paulo - SP",read.pickup);
        assertEquals("Av. Paulista, 1578\nBela Vista, São Paulo - SP",read.destination);
        assertEquals("100",CapitalAddress.read(read.pickup).number);
        assertEquals("1578",CapitalAddress.read(read.destination).number);
    }

    @Test public void aStreetWithoutANumberDoesNotBecomeAPreciseLocation() {
        String card=STREET_CARD.replace("Rua Vergueiro", "Rua Vergueiro, São Paulo - SP");
        DriverOffer.Addresses read=DriverOffer.addresses(card);
        assertEquals("Rua Vergueiro, São Paulo - SP",read.pickup);
        assertNull(CapitalAddress.read(read.pickup));
        assertNull(CapitalAddress.read(read.destination));
    }

    @Test public void keepsTheFullLegacyAddressAndIgnoresStreetLinesOutsideTheCard() {
        String pickup="Rua Vergueiro, 100 -\nLiberdade,\nSão Paulo - SP";
        String card="Rua Augusta\n"+STREET_CARD.replace("12 min (3,4 km) esl. de R$ 3,20/km\n", "")
                .replace("Rua Vergueiro",pickup)+"\nRua da Consolação";
        DriverOffer.Addresses read=DriverOffer.addresses(card);
        assertEquals(pickup,read.pickup);
        assertEquals("Av. Paulista, 1578",read.destination);
    }

    @Test public void addressLinesDoNotRescueMultipleCardsOrExtraRealLegs() {
        assertEquals(DriverOffer.Rejection.OFFER_MULTIPLE_CARDS,
                DriverOffer.readAddresses(STREET_CARD+"\n"+STREET_CARD).rejection);
        String unreadableSecondCard=STREET_CARD+"\nRua Augusta\nRua da Consolação\nAceitar";
        assertEquals(DriverOffer.Rejection.OFFER_MULTIPLE_CARDS,
                DriverOffer.readAddresses(unreadableSecondCard).rejection);
        assertNull(DriverOffer.parse(unreadableSecondCard));
        assertEquals(DriverOffer.Rejection.OFFER_MULTIPLE_FARES,
                DriverOffer.readAddresses(STREET_CARD.replace("Pagamento no app", "R$ 29,17")).rejection);
        for (String card : new String[] {STREET_CARD.replace("Pagamento no app", "A 1 min (1 km)\nPagamento no app"),
                STREET_CARD.replace("Av. Paulista, 1578", "Rua Augusta\nA 1 min (1 km)\nAv. Paulista, 1578"),
                STREET_CARD.replace("esl. de R$", "esl.\nR$"),
                STREET_CARD.replace("Aceitar", "A 1 min (1 km)\nAceitar")}) {
            assertEquals(DriverOffer.Rejection.OFFER_EXTRA_LEGS,DriverOffer.readAddresses(card).rejection);
            assertNull(DriverOffer.parse(card));
        }
    }

    @Test public void rejectsResidualTripMetricsAsDestinationsEvenWhenTruncated() {
        String prefix="UberX\nR$ 24,00\nA 3 min (1,4 km)\n8 min (3,1 km)\n";
        for (String tail : new String[] {"Viagem de 10 minutos (? km)","Viagem de ? minutos (2,4 km)",
                "Viagem de", "? minutos (2,4 km)"}) {
            String card=prefix+tail+"\nAceitar";
            assertEquals(tail,DriverOffer.Rejection.OFFER_EXTRA_LEGS,DriverOffer.readAddresses(card).rejection);
            assertNull(tail,DriverOffer.addresses(card));
            assertNull(tail,DriverOffer.parse(card));
        }
    }

    @Test public void aPaymentFooterIsNotADestination() {
        String prefix="UberX\nR$ 24,00\n12 min (3,4 km) est. de R$ 3,20/km\nA 3 min (1,4 km)\n"
                +"Viagem de 10 minutos (2,4 km)\n";
        String footerOnly=prefix+"Pagamento no app\nAceitar";
        assertEquals(DriverOffer.Rejection.OFFER_EMPTY_DESTINATION,DriverOffer.readAddresses(footerOnly).rejection);
        assertNull(DriverOffer.parse(footerOnly));
        assertEquals("Praça da Sé",DriverOffer.addresses(prefix+"Praça da Sé\nAceitar").destination);
        assertEquals("25 de Março",DriverOffer.addresses(prefix+"25 de Março\nAceitar").destination);
    }

    @Test public void simulatorReadsRealFieldsWithoutMagicTitle() {
        DriverOffer offer = DriverOffer.parse(FIRST);
        assertNotNull(offer); assertEquals(24, offer.fare, .001);
        assertEquals("Morumbi Shopping, São Paulo - SP",DriverOffer.addresses(FIRST).destination);
    }

    @Test public void hourlyEstimateKeepsTheTripFareAndBothAddresses() {
        DriverOffer.Addresses control = DriverOffer.addresses(FIRST);
        assertEquals(24, DriverOffer.parse(FIRST).fare, .001);
        for (String unit : new String[] {"/ h est.", "por hora"}) {
            String card = FIRST.replace("R$ 24,00", "R$ 24,00\nR$ 42,00 " + unit);
            DriverOffer.AddressRead read = DriverOffer.readAddresses(card);
            assertNull(unit, read.rejection);
            assertEquals(control.pickup, read.addresses.pickup);
            assertEquals(control.destination, read.addresses.destination);
            assertEquals(24, DriverOffer.parse(card).fare, .001);
            assertNull(DriverOffer.addresses(card + "\n" + card));
            assertNull(DriverOffer.parse(card + "\n" + card));
            assertNull(DriverOffer.addresses(card + "\nR$ 17,00"));
            assertNull(DriverOffer.parse(card + "\nR$ 17,00"));
        }
    }

    @Test public void hourlyEstimateCannotBorrowTheNextLineOrHideExtraPrices() {
        for (String extra : new String[] {"R$ 42,00", "R$ 42,00\n/ h est.",
                "R$ 42,00 por\nhora", "R$ 42,00\n1 h 2 min (4 km)",
                "R$ 42,00 / h est.\nR$ 12,00 / h est."}) {
            String card = FIRST.replace("R$ 24,00", "R$ 24,00\n" + extra);
            assertEquals(extra, DriverOffer.Rejection.OFFER_MULTIPLE_FARES, DriverOffer.readAddresses(card).rejection);
            assertNull(extra, DriverOffer.parse(card));
        }
    }

    @Test public void pricePerKilometerAfterEstimatedDurationPreservesFareAndEndpoints() {
        DriverOffer.Addresses control = DriverOffer.addresses(FIRST);
        for (String rate : new String[] {"R$ 2,40/km", "RS 2, 40 / km", "R$ 2,40\t/ \tk m"}) {
            String card = FIRST.replace("R$ 24,00", "R$ 24,00\n20 min est. • " + rate + "\n+R$ 2,00 incluído");
            DriverOffer.AddressRead read = DriverOffer.readAddresses(card);
            assertNull(rate, read.rejection);
            assertEquals(control.pickup, read.addresses.pickup);
            assertEquals(control.destination, read.addresses.destination);
            assertEquals(24, DriverOffer.parse(card).fare, .001);
            assertEquals(DriverOffer.Rejection.OFFER_MULTIPLE_FARES, DriverOffer.readAddresses(card + "\nR$ 16,00").rejection);
            assertNull(DriverOffer.parse(card + "\nR$ 16,00"));
            assertEquals(DriverOffer.Rejection.OFFER_MULTIPLE_CARDS, DriverOffer.readAddresses(card + "\n" + card).rejection);
            assertNull(DriverOffer.parse(card + "\n" + card));
        }
    }

    @Test public void kilometerUnitMustBeAttachedToThePriceOnTheSameLine() {
        for (String suffix : new String[] {"", "\n/km", " /\nkm", " km", "/km2", "/km/h"}) {
            String card = FIRST.replace("R$ 24,00", "R$ 24,00\n20 min est. • R$ 2,40" + suffix + "\n+R$ 2,00 incluído");
            assertEquals(suffix, DriverOffer.Rejection.OFFER_MULTIPLE_FARES, DriverOffer.readAddresses(card).rejection);
            assertNull(suffix, DriverOffer.parse(card));
        }
    }

    @Test public void estimatedKilometerSummaryBeforePickupIsNotAThirdTripLeg() {
        DriverOffer.Addresses control = DriverOffer.addresses(FIRST);
        for (String header : new String[] {"12 min (3,4 km) est. · R$ 2,40 / km\n+R$ 2,00 incluído",
                "12 min • 3,4 km est · R$ 2,40/km",
                "12 min (3,4 km) est. de R$ 3,20/km\n+R$ 2,00 incluído",
                "12 min • 3,4 km est de R$ 3,20 / km"}) {
            String card = FIRST.replace("R$ 24,00", "R$ 24,00\n" + header);
            DriverOffer.AddressRead read = DriverOffer.readAddresses(card);
            assertNull(header, read.rejection);
            assertEquals(control.pickup, read.addresses.pickup);
            assertEquals(control.destination, read.addresses.destination);
            assertEquals(24, DriverOffer.parse(card).fare, .001);
        }
    }

    @Test public void threeLegsRemainAmbiguousWithoutAConfirmedHeaderSummary() {
        String summary = "12 min (3,4 km) est. · R$ 2,40 / km";
        for (String card : new String[] {
                FIRST.replace("R$ 24,00", "R$ 24,00\n12 min (3,4 km)"),
                FIRST.replace("R$ 24,00", "R$ 24,00\n" + summary.replace("est.", "")),
                FIRST.replace("R$ 24,00", "R$ 24,00\n" + summary.replace("est.", "\nest.")),
                FIRST.replace("Viagem de 18", summary + "\nViagem de 18"),
                FIRST.replace("A 2 min", summary + "\nRua da Primeira Parada\nA 2 min"),
                FIRST.replace("A 2 min", "A " + summary + "\nRua da Primeira Parada\nA 2 min")}) {
            assertEquals(DriverOffer.Rejection.OFFER_EXTRA_LEGS, DriverOffer.readAddresses(card).rejection);
            assertNull(DriverOffer.parse(card));
        }
    }
    @Test public void public2021Card() {
        String text = "UberX\nR$32,96\n+ R$ 11,00 incluído\n5,00 ★\n5 minutos (1.2 km) de distância\n"
                + "Avenida Doutor Alcides de Araújo\nViagem de 35 minutos (24.1 km)\nDestino: Praia Grande";
        DriverOffer offer = DriverOffer.parse(text);
        assertNotNull(offer); assertEquals(32.96,offer.fare,.001);
        assertEquals("Praia Grande",DriverOffer.addresses(text).destination);
    }
    @Test public void public2022Card() {
        String text = "UberX\nR$ 35,25\n+R$4,25 incluído\n5,00 ★\nA 1 min (0.2 km)\nRua Vergueiro\n"
                + "Viagem de 25 minutos (17.6 km)\nDestino: Av Guarulhos 3810, Guarulhos - SP, Brasil";
        DriverOffer offer = DriverOffer.parse(text);
        assertNotNull(offer); assertEquals(35.25,offer.fare,.001);
    }
    @Test public void toleratesMisreadLabelAndStopsAtTheCountryInPublicOcr() {
        String legacy="UberX\n5 minutos (L2 km) de distância\nRua A\nViagem de 35 minutos (241 km)\nDestinc: Praia Grande";
        assertEquals("Praia Grande",DriverOffer.addresses(legacy).destination);
        String card="2 uber\nR$ 35,25\nViagem de 25 minutos (176 km)\nO Destino: Av Guarulhos 3810,\nGuarulhos - SP, Brasil la\n2 Menos de 5 viagens";
        assertEquals("Av Guarulhos 3810,\nGuarulhos - SP, Brasil",DriverOffer.addresses(card).destination);
        assertNull(DriverOffer.parse(card));
    }
    @Test public void ambiguousTotalsOnAPrintDoNotHideOneLabeledDestination() {
        String card="Uberx\nR$32,96 o\n9 R$11,00 ncuco\n5,00\n5 minutos (12 km) de distância\nRua A\n"
                +"Viagem de 35 minutos (24l km)\nDestinc: Praia Grande";
        assertEquals("Praia Grande",DriverOffer.addresses(card).destination);
        assertNull(DriverOffer.parse(card));
        assertNull(DriverOffer.addresses(card+"\n"+card));
        assertNull(DriverOffer.addresses(card+"\nR$20,00"));
    }
    @Test public void metersHoursAndSpacedDecimalAreSupported() {
        DriverOffer offer = DriverOffer.parse("Comfort\nRS24, 80\nA 3 min (450 m)\nViagem de 1 h 5 min (20,5 km)\nAceitar");
        assertNotNull(offer); assertEquals(24.80,offer.fare,.001);
    }
    @Test public void readsLabeledCardWhenOcrMissesStylizedProductName() {
        String card = "Uber*\nR$ 35,25\n+R$ 4,25 incluído\nA 1 min (0.2 km)\nRua Vergueiro\n"
                + "Viagem de 25 minutos (17.6 km)\nDestino: Av. Guarulhos, Guarulhos - SP\nOutro print Voltar às ofertas";
        DriverOffer offer = DriverOffer.parse(card);
        assertNotNull(offer); assertEquals(35.25, offer.fare, .001);
        assertEquals("Av. Guarulhos, Guarulhos - SP", DriverOffer.addresses(card).destination);
        assertNull(DriverOffer.parse(card.replace("Destino:", "Armazém:")));
    }
    @Test public void emptyPartialAndMultipleCardsClearPreviousData() {
        assertNull(DriverOffer.parse("Buscando próxima oferta…"));
        assertNull(DriverOffer.parse("UberX R$ 30,00 A 3 min (1,2 km)"));
        assertNull(DriverOffer.parse(FIRST+"\n"+FIRST));
        assertNull(DriverOffer.parse(FIRST+"\nR$ 25,00"));
        assertEquals("",DriverOffer.addresses(FIRST.substring(0,FIRST.indexOf("Destino:"))).destination);
    }
    @Test public void readsPickupPrefixJoinedToMinutesOnAndroid() {
        DriverOffer offer = DriverOffer.parse(FIRST.replace("A 2 min", "A2 min"));
        assertNotNull(offer); assertEquals(24, offer.fare, .001);
    }
    @Test public void rejectsImplausibleDistanceWhenOcrDropsDecimalOnPublicPrint() {
        String card = "UberX\nR$ 35,25\n+R$4,25 incluído\nAlmin (0.2 km)\nViagem de 25 minutos (17.6 km)\nDestino: Guarulhos";
        DriverOffer offer = DriverOffer.parse(card);
        assertNotNull(offer); assertEquals(35.25, offer.fare, .001);
        assertNull(DriverOffer.parse(card.replace("17.6 km", "176 km")));
    }
    @Test public void destinationIsUsableWhenFareOrDistanceIsUnreadable() {
        String partial = "UberX Exclusivo\nR$ ??\n7 minutos (3.0 km)\nAv. Lineu Machado\n"
                + "Viagem de 10 minutos (?.? km)\nRua São Francisco, 763 - Siqueira\n- Fortaleza - CE, 60546-120\nAceitar";
        assertNull(DriverOffer.parse(partial));
        assertTrue(DriverOffer.addresses(partial).destination.startsWith("Rua São Francisco"));
        assertNull(DriverOffer.addresses(partial+"\n"+partial));
        assertNull(DriverOffer.addresses(partial+"\nViagem de 7 minutos"));
        assertNull(DriverOffer.addresses(partial+"\nR$ 12,00\nR$ 10,00"));
    }
}
