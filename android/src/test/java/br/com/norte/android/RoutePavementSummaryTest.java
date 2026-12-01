package br.com.norte.android;

import java.time.LocalDate;
import java.time.ZoneId;
import java.util.Arrays;
import java.util.Collections;
import org.junit.Test;
import static org.junit.Assert.*;

public class RoutePavementSummaryTest {
    private final LocalDate today=LocalDate.now(ZoneId.of("America/Sao_Paulo"));

    @Test public void compactAlertNamesFirstStreetAndDetailsExplainCoverage() {
        RoutePavementClient.Result result=RoutePavementClient.Result.forRoute(true,today,
                Arrays.asList("Avenida Nove de Julho","Avenida Cidade Jardim"));
        assertEquals("Pedido de tapa-buraco na Av. Nove de Julho",result.summary);
        assertTrue(result.hasRepair);
        assertTrue(result.partialCoverage);
        assertFalse(result.unavailable);
        assertTrue(result.detail.startsWith("Pediram conserto em 2 vias.\n• Avenida Nove de Julho\n• Avenida Cidade Jardim"));
        assertTrue(result.detail.contains("Faltam dados em parte do caminho."));
        RoutePavementClient.Result snapshot=RoutePavementClient.Result.forRoute(true,LocalDate.of(2026,10,13),
                Collections.singletonList("Avenida Nove de Julho"));
        assertEquals("Pedido de tapa-buraco na Av. Nove de Julho",snapshot.summary);
        assertTrue(snapshot.partialCoverage);
        assertTrue(snapshot.detail.contains("Prefeitura de SP (SP156) · base atualizada em 13/10/2026"));
    }

    @Test public void readsNaturallyWithDifferentStreetNames() {
        assertEquals("Pedido de tapa-buraco no Viaduto do Chá",
                RoutePavementClient.Result.forRoute(false,today,Collections.singletonList("Viaduto do Chá")).summary);
        assertEquals("SP-270 · pedido de tapa-buraco",
                RoutePavementClient.Result.forRoute(false,today,Collections.singletonList("SP-270")).summary);
    }

    @Test public void distinguishesMissingCoverageFromNoRepairRequests() {
        RoutePavementClient.Result partial=RoutePavementClient.Result.forRoute(true,today,Collections.emptyList());
        assertEquals("Nenhum pedido de tapa-buraco",partial.summary);
        assertTrue(partial.partialCoverage);
        assertFalse(partial.unavailable);
        assertTrue(partial.detail.startsWith("Nenhum pedido de conserto nos trechos consultados.\nFaltam dados"));
        RoutePavementClient.Result full=RoutePavementClient.Result.forRoute(false,today,Collections.emptyList());
        assertEquals("Nenhum pedido de tapa-buraco",full.summary);
        assertFalse(full.partialCoverage);
        assertFalse(full.unavailable);
        assertTrue(full.detail.startsWith("Nenhum pedido de conserto registrado neste caminho."));
        assertFalse(full.detail.contains("Faltam dados"));
        RoutePavementClient.Result unavailable=RoutePavementClient.Result.unavailable();
        assertEquals("Dados do trajeto indisponíveis",unavailable.summary);
        assertTrue(unavailable.unavailable);
        assertFalse(unavailable.partialCoverage);
        assertFalse(unavailable.detail.contains("Nenhum pedido"));
    }
}
