package br.com.norte.android;

import org.junit.Test;
import static org.junit.Assert.*;

public class RouteAvailabilityLabelTest {
    @Test public void explainsUnnumberedPickupOnTheCompactAlertOnceDestinationIsConfirmed() {
        RoutePavementClient.Result unavailable=RoutePavementClient.Result.unavailable();
        String pickup="R. Exemplo, Bairro Modelo,\nSão Paulo";
        assertEquals("Sem rota · embarque sem número",unavailable.summaryForPickup(pickup,true));
        assertEquals(RoutePavementClient.UNAVAILABLE,unavailable.summaryForPickup(pickup,false));
        assertEquals(RoutePavementClient.UNAVAILABLE,unavailable.summaryForPickup("Rua Exemplo, 128, São Paulo",true));
        RoutePavementClient.Result found=new RoutePavementClient.Result("Sem pedidos de reparo","",false);
        assertEquals(found.summary,found.summaryForPickup(pickup,true));
    }
}
