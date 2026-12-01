package br.com.norte.android;

import java.time.LocalDate;
import org.junit.Test;
import static org.junit.Assert.*;

public class DestinationPresentationTest {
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
}
