package br.com.norte.android;

import java.time.LocalDate;
import java.time.ZoneId;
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
    @Test public void ambiguousMapResultKeepsItsReasonBehindTheCompactSummary() {
        AddressGeocoder.Match match=new AddressGeocoder.Match(null,AddressGeocoder.AMBIGUOUS);
        DestinationPresentation result=DestinationPresentation.from(null,match,"Local fictício",false,true);
        assertEquals("Endereço do destino não confirmado",result.summary);
        assertTrue(result.detail.contains(AddressGeocoder.AMBIGUOUS));
        assertFalse(result.hasHistory);
        assertTrue(result.unavailable);
    }
    @Test public void confirmedHistoryStaysInTheSummaryWithThePlatformWarningInDetails() {
        DestinationContext.Safety safety=new DestinationContext.Safety(2,0,0,"novembro",LocalDate.now());
        DestinationPresentation result=DestinationPresentation.from(safety,null,"Destino de teste",true,true);
        assertEquals("2 roubos\nVeículos · histórico até 1 km",result.summary);
        assertTrue(result.detail.contains("O app de corridas sinalizou o destino"));
        assertTrue(result.detail.contains("Segurança Pública de SP (SSP)"));
        assertTrue(result.hasHistory);
        assertTrue(result.hasVehicleRecords);
        assertTrue(result.hasWarning);
        assertFalse(result.unavailable);
    }

    @Test public void thePlatformWarningDoesNotCountAsConfirmedHistory() {
        AddressGeocoder.Match ambiguous=new AddressGeocoder.Match(null,AddressGeocoder.AMBIGUOUS);
        DestinationPresentation result=DestinationPresentation.from(null,ambiguous,"Destino de teste",true,true);
        assertFalse(result.hasHistory);
        assertFalse(result.hasVehicleRecords);
        assertTrue(result.hasWarning);
        assertTrue(result.unavailable);
        assertEquals("O app de corridas sinalizou o destino",result.summary);
        assertTrue(result.detail.contains("O app de corridas sinalizou o destino"));
    }

    @Test public void thePlatformWarningStaysVisibleWhenConfirmedHistoryHasZeroRecords() {
        DestinationContext.Safety safety=new DestinationContext.Safety(0,0,0,"novembro",LocalDate.now());
        DestinationPresentation result=DestinationPresentation.from(safety,null,"Destino de teste",true,true);

        assertEquals("O app de corridas sinalizou o destino",result.summary);
        assertTrue(result.detail.contains("Nenhum roubo ou furto de veículo registrado."));
        assertTrue(result.hasHistory);
        assertFalse(result.hasVehicleRecords);
        assertTrue(result.hasWarning);
        assertFalse(result.unavailable);
    }

    @Test public void zeroRecordsAndUnavailableHistoryStayNeutralWithoutThePlatformWarning() {
        DestinationContext.Safety safety=new DestinationContext.Safety(0,0,0,"novembro",LocalDate.now());
        DestinationPresentation zero=DestinationPresentation.from(safety,null,"Destino de teste",false,true);
        assertEquals("Sem registros de roubo ou furto de veículos · até 1 km",zero.summary);
        assertFalse(zero.hasWarning);
        assertFalse(zero.unavailable);

        AddressGeocoder.Match failed=new AddressGeocoder.Match(null,AddressGeocoder.UNAVAILABLE);
        DestinationPresentation missing=DestinationPresentation.from(null,failed,"Destino de teste",false,true);
        assertEquals("Histórico do destino indisponível",missing.summary);
        assertFalse(missing.hasWarning);
        assertTrue(missing.unavailable);

        DestinationPresentation loading=DestinationPresentation.from(null,null,"Destino de teste",false,true);
        assertFalse(loading.hasWarning);
        assertFalse(loading.unavailable);
    }

    @Test public void oldSspDataRemainsConfirmedHistoryWithItsPeriodAndAge() {
        LocalDate today=LocalDate.now(ZoneId.of("America/Sao_Paulo"));
        DestinationContext.Safety old=new DestinationContext.Safety(0,1,0,"setembro",today.minusDays(61));
        DestinationPresentation result=DestinationPresentation.from(old,null,"Destino de teste",false,true);
        assertTrue(result.hasHistory);
        assertTrue(result.hasVehicleRecords);
        assertFalse(result.unavailable);
        assertTrue(result.detail.contains("setembro · base antiga"));
        DestinationContext.Safety current=new DestinationContext.Safety(0,1,0,"setembro",today.minusDays(59));
        assertFalse(current.detail().contains("base antiga"));
    }
}
