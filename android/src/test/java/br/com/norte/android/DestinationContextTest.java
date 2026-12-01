package br.com.norte.android;

import java.io.ByteArrayInputStream;
import java.io.FileInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.time.YearMonth;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.FutureTask;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;
import java.util.concurrent.atomic.AtomicInteger;
import org.junit.Test;
import static org.junit.Assert.*;

public class DestinationContextTest {
    @Test public void publishesPrimaryDataBeforePreloadAndSharesOptionalFailure() throws Exception {
        CountDownLatch catalogOpened = new CountDownLatch(1);
        CountDownLatch releaseCatalog = new CountDownLatch(1);
        AtomicInteger catalogOpens = new AtomicInteger();
        CapitalAddress shopping = CapitalAddress.read("Shopping de Teste, Distrito de Teste, São Paulo");
        CapitalAddress street = CapitalAddress.read("Rua de Teste 100, Distrito de Teste, São Paulo");
        assertNotNull(shopping);
        assertNotNull(street);
        DestinationContext.warm(name -> {
            if (!"official-malls.json".equals(name)) return emptyPrimaryAsset(name);
            catalogOpens.incrementAndGet();
            catalogOpened.countDown();
            try {
                if (!releaseCatalog.await(10, TimeUnit.SECONDS)) throw new AssertionError("Catalog test timed out");
            } catch (InterruptedException error) {
                Thread.currentThread().interrupt();
                throw new IOException(error);
            }
            throw new IllegalStateException("Optional catalog failed");
        });
        try {
            assertTrue("Startup worker should open the catalog", catalogOpened.await(2, TimeUnit.SECONDS));
            DestinationContext local = DestinationContext.cached;
            assertNotNull("Primary data should already be published", local);
            FutureTask<OfficialShoppingCenters.Footprint> numbered =
                    new FutureTask<>(() -> local.shoppingLot(street));
            new Thread(numbered).start();
            assertNull(numbered.get(2, TimeUnit.SECONDS));

            CountDownLatch landmarkStarted = new CountDownLatch(1);
            FutureTask<OfficialShoppingCenters.Footprint> landmark = new FutureTask<>(() -> {
                landmarkStarted.countDown();
                return local.shoppingLot(shopping);
            });
            new Thread(landmark).start();
            assertTrue(landmarkStarted.await(2, TimeUnit.SECONDS));
            assertThrows(TimeoutException.class, () -> landmark.get(100, TimeUnit.MILLISECONDS));
            assertEquals(1, catalogOpens.get());
            releaseCatalog.countDown();
            assertNull(landmark.get(2, TimeUnit.SECONDS));
            assertNull(local.shoppingLot(shopping));
            assertEquals(1, catalogOpens.get());
            assertFalse(DestinationContext.loadFailed);
            assertNotNull(local.safetyAt(new DestinationContext.Point(-23.56,-46.65)));
        } finally {
            releaseCatalog.countDown();
            DestinationContext.cached = null;
        }
    }

    @Test public void coldLandmarkLookupAttemptsOptionalCatalogOnlyOnce() throws IOException {
        AtomicInteger catalogOpens = new AtomicInteger();
        DestinationContext local = new DestinationContext(name -> {
            if (!"official-malls.json".equals(name)) return emptyPrimaryAsset(name);
            catalogOpens.incrementAndGet();
            throw new IOException("Optional catalog missing");
        });
        CapitalAddress shopping = CapitalAddress.read("Shopping de Teste, Distrito de Teste, São Paulo");
        assertNotNull(shopping);
        assertEquals(0, catalogOpens.get());
        assertNull(local.shoppingLot(shopping));
        assertNull(local.shoppingLot(shopping));
        assertEquals(1, catalogOpens.get());
    }

    private static InputStream emptyPrimaryAsset(String name) {
        byte[] data = "dates.tsv".equals(name)
                ? "2026-01\t2026-09".getBytes(StandardCharsets.UTF_8) : new byte[4];
        return new ByteArrayInputStream(data);
    }

    @Test public void namesTheReadDestinationWhenThereIsNoLocalCoverage() {
        assertEquals("Praia Grande\nHistórico do destino indisponível",
                DestinationContext.unknownSummary("Praia Grande"));
        assertEquals("Av Guarulhos 3810, Guarulhos - SP, Brasil\nHistórico do destino indisponível",
                DestinationContext.unknownSummary("Av Guarulhos 3810,\nGuarulhos - SP, Brasil"));
    }
    @Test public void countsUnknownHoursAndIncludesOnlyCellsWithinOneKilometer() throws IOException {
        DestinationContext context = new DestinationContext(name -> {
            java.io.ByteArrayOutputStream bytes=new java.io.ByteArrayOutputStream();
            java.io.DataOutputStream out=new java.io.DataOutputStream(bytes);
            switch (name) {
                case "boundary.bin":
                    out.writeInt(0); break;
                case "counts.bin":
                    out.writeInt(2);
                    out.writeDouble(-23.551016); out.writeDouble(-46.65);
                    out.writeInt(0); out.writeInt(1); out.writeInt(1);
                    out.writeDouble(-23.550997); out.writeDouble(-46.65);
                    out.writeInt(5); out.writeInt(7); out.writeInt(2);
                    break;
                default: out.writeBytes("2026-01\t2026-09");
            }
            return new java.io.ByteArrayInputStream(bytes.toByteArray());
        });
        DestinationContext.Safety result = context.safetyAt(new DestinationContext.Point(-23.56,-46.65));
        assertEquals(0, result.robberies);
        assertEquals(1, result.thefts);
        assertEquals(1, result.unknownHour);
        assertEquals("1 furto\nVeículos · histórico até 1 km",result.summary());
        assertFalse(result.summary().contains("SSP"));
        assertFalse(result.summary().contains("2026"));
        assertTrue(result.detail().startsWith("Nenhum roubo e 1 furto de veículo.\n"));
        assertEquals("janeiro a setembro de 2026", result.period);
    }

    @Test public void formatsSingleMonthAndCrossYearPeriodsInPortuguese() {
        YearMonth jan=YearMonth.of(2026,1);
        assertEquals("janeiro de 2026",DestinationContext.formatPeriod(jan,jan));
        assertEquals("dezembro de 2025 a janeiro de 2026",DestinationContext.formatPeriod(jan.minusMonths(1),jan));
    }

    @Test public void lookupUsesTheDestinationAndReplacesPreviousCounts() throws IOException {
        DestinationContext context = new DestinationContext(name ->
                new FileInputStream("build/generated/assets/context/" + name));
        DestinationContext.Safety safety = context.safetyAt(new DestinationContext.Point(-23.6234167,-46.6985436));
        assertEquals(3,safety.robberies); assertEquals(94,safety.thefts);
        assertEquals("3 roubos · 94 furtos\nVeículos · histórico até 1 km",safety.summary());
        assertTrue(safety.detail().startsWith("3 roubos e 94 furtos de veículos.\nSegurança Pública de SP (SSP) · "));
        assertEquals(1,context.safetyAt(new DestinationContext.Point(-23.5874,-46.6576)).robberies);
        assertFalse(context.contains(new DestinationContext.Point(-23.46,-46.53))); // Guarulhos
        assertTrue(context.contains(new DestinationContext.Point(-23.5614984,-46.6559642)));
    }

    @Test public void matchesStreetNumberDistrictAndMunicipalityFromTheSameCandidate() {
        CapitalAddress q=CapitalAddress.read("Av. Paulista, 1578 - Bela Vista,\nSão Paulo - SP, Brasil");
        assertNotNull(q);
        assertTrue(q.matches("Museu","Avenida Paulista, 1578, Bela Vista, São Paulo","São Paulo","Av. Paulista","Bela Vista",""));
        assertFalse(q.matches("Avenida Paulista, 1578","Av. Paulista, 1600, Bela Vista, São Paulo","São Paulo","Av. Paulista","Bela Vista",""));
        assertFalse(q.matches("Museu","Av. Paulista, 1578","Guarulhos","Av. Paulista","Bela Vista",""));
        assertFalse(q.matches("Museu","Av. Paulista, 1578","São Paulo","Av. Paulista","Centro",""));
        assertNull(CapitalAddress.read("Av. Guarulhos 3810, Guarulhos - SP, Brasil"));
        assertNull(CapitalAddress.read("Praia Grande"));
        assertNull(CapitalAddress.read("Av. Paulista, Bela Vista, São Paulo - SP"));
        assertNull(CapitalAddress.read("Moema, São Paulo - SP"));
        assertNull(CapitalAddress.read("Parque Ibirapuera, São Paulo de Olivença"));
        assertEquals("100",CapitalAddress.read("Rua 25 de Março 100, São Paulo").number);
        assertFalse(CapitalAddress.read("MASP, São Paulo - SP").matches("MASP Suplicy","Rua X","São Paulo","Rua X","",""));
    }
}
