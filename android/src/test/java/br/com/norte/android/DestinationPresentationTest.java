package br.com.norte.android;

import java.time.LocalDate;
import org.junit.Test;
import static org.junit.Assert.*;

public class DestinationPresentationTest {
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
