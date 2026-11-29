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
    @Test public void simulatorReadsRealFieldsWithoutMagicTitle() {
        DriverOffer offer = DriverOffer.parse(FIRST);
        assertNotNull(offer); assertEquals(24, offer.fare, .001);
        assertEquals("Morumbi Shopping, São Paulo - SP",DriverOffer.addresses(FIRST).destination);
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
