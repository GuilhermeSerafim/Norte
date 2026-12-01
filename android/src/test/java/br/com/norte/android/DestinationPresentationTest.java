package br.com.norte.android;

import java.time.LocalDate;
import org.junit.Test;
import static org.junit.Assert.*;

public class DestinationPresentationTest {
    @Test public void anotherMunicipalityShowsPilotCoverageWhileMissingCityStaysUnconfirmed() {
        AddressGeocoder.Match incomplete=new AddressGeocoder.Match(null,AddressGeocoder.INCOMPLETE);
        DestinationPresentation outside=DestinationPresentation.from(null,incomplete,
                "Shopping Horizonte de Papel, Bairro das Nuvens, Cidade de Teste - SP",false,true);
        assertEquals("Cobertura apenas na capital",outside.summary);
        assertFalse(outside.hasHistory);
        DestinationPresentation unknown=DestinationPresentation.from(null,incomplete,
                "Shopping Horizonte de Papel, Bairro das Nuvens",false,true);
        assertNotEquals(outside.summary,unknown.summary);
    }
    @Test public void unsuccessfulQualifiedPlaceLookupMentionsTheDistrict() {
        AddressGeocoder.Match match=new AddressGeocoder.Match(null,AddressGeocoder.NO_MATCH);
        DestinationPresentation result=DestinationPresentation.from(null,match,
                "Shopping Horizonte de Papel, Bairro das Nuvens, São Paulo",false,true);
        assertTrue(result.detail.contains("nome no bairro indicado"));
        assertFalse(result.hasHistory);
    }
    @Test public void ambiguousMapResultHasADistinctVisibleSummary() {
        AddressGeocoder.Match match=new AddressGeocoder.Match(null,AddressGeocoder.AMBIGUOUS);
        DestinationPresentation result=DestinationPresentation.from(null,match,"Local fictício",false,true);
        assertEquals("Mais de um destino possível",result.summary);
        assertFalse(result.hasHistory);
    }
    @Test public void confirmedHistoryStaysInTheSummaryWithThePlatformWarningInDetails() {
        DestinationContext.Safety safety=new DestinationContext.Safety(2,0,0,"novembro",LocalDate.now());
        DestinationPresentation result=DestinationPresentation.from(safety,null,"Destino de teste",true,true);
        assertEquals("2 roubos de veículo · até 1 km",result.summary);
        assertTrue(result.detail.contains("Alerta da Uber no destino"));
        assertTrue(result.detail.contains("Segurança Pública de SP (SSP)"));
        assertTrue(result.hasHistory);
    }

    @Test public void thePlatformWarningDoesNotCountAsConfirmedHistory() {
        AddressGeocoder.Match ambiguous=new AddressGeocoder.Match(null,AddressGeocoder.AMBIGUOUS);
        DestinationPresentation result=DestinationPresentation.from(null,ambiguous,"Destino de teste",true,true);
        assertFalse(result.hasHistory);
        assertTrue(result.detail.contains("Alerta da Uber no destino"));
    }
}
