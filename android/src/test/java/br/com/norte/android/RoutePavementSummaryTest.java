package br.com.norte.android;

import java.time.LocalDate;
import java.time.ZoneId;
import java.util.Arrays;
import java.util.Collections;
import org.junit.Test;
import static org.junit.Assert.*;

public class RoutePavementSummaryTest {
    @Test public void routeDetailsExplainWhenTheOfferOnlyNamesThePickupStreet() {
        RoutePavementClient.Result missing=RoutePavementClient.Result.unavailable();
        assertTrue(missing.detailForPickup("R. do Lápis Azul, Bairro das Nuvens, São Paulo")
                .contains("rua de embarque sem número"));
        assertEquals(missing.detail,missing.detailForPickup("R. do Lápis Azul, 514, Bairro das Nuvens, São Paulo"));
        assertTrue(missing.detailForPickup("R. do Lápis Azul, Outro Município - SP")
                .contains("cobre apenas a cidade de São Paulo"));
        assertEquals(missing.detail,missing.detailForPickup("R. do Lápis Azul, Jardim São Paulo"));
    }
    private final LocalDate today=LocalDate.now(ZoneId.of("America/Sao_Paulo"));

    @Test public void compactAlertNamesFirstStreetAndDetailsExplainCoverage() {
        RoutePavementClient.Result result=RoutePavementClient.Result.forRoute(true,today,
                Arrays.asList("Avenida Nove de Julho","Avenida Cidade Jardim"));
        assertEquals("Pediram conserto na Av. Nove de Julho",result.summary);
        assertTrue(result.detail.startsWith("Pediram conserto em 2 vias.\n• Avenida Nove de Julho\n• Avenida Cidade Jardim"));
        assertTrue(result.detail.contains("Faltam dados em parte do caminho."));
        RoutePavementClient.Result snapshot=RoutePavementClient.Result.forRoute(true,LocalDate.of(2026,10,13),
                Collections.singletonList("Avenida Nove de Julho"));
        assertTrue(snapshot.detail.contains("Prefeitura de SP (SP156) · base atualizada em 13/10/2026"));
    }

    @Test public void readsNaturallyWithDifferentStreetNames() {
        assertEquals("Pediram conserto no Viaduto do Chá",
                RoutePavementClient.Result.forRoute(false,today,Collections.singletonList("Viaduto do Chá")).summary);
        assertEquals("SP-270 · pedido de conserto",
                RoutePavementClient.Result.forRoute(false,today,Collections.singletonList("SP-270")).summary);
    }

    @Test public void distinguishesMissingCoverageFromNoRepairRequests() {
        RoutePavementClient.Result partial=RoutePavementClient.Result.forRoute(true,today,Collections.emptyList());
        assertEquals("Trechos sem dados",partial.summary);
        assertTrue(partial.detail.startsWith("Nenhum pedido de conserto nos trechos consultados.\nFaltam dados"));
        RoutePavementClient.Result full=RoutePavementClient.Result.forRoute(false,today,Collections.emptyList());
        assertEquals("Sem pedidos de reparo",full.summary);
        assertTrue(full.detail.startsWith("Nenhum pedido de conserto registrado neste caminho."));
        assertFalse(full.detail.contains("Faltam dados"));
        assertEquals("Percurso indisponível",RoutePavementClient.Result.unavailable().summary);
        assertFalse(RoutePavementClient.Result.unavailable().detail.contains("Nenhum pedido"));
    }
}
