package br.com.norte.api;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.sun.net.httpserver.HttpServer;
import java.net.InetSocketAddress;
import java.net.ServerSocket;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.Executors;
import java.util.concurrent.atomic.AtomicInteger;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import static org.assertj.core.api.Assertions.assertThat;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTimeoutPreemptively;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

class PlaceControllerTest {
    @Test
    @ExtendWith(OutputCaptureExtension.class)
    void identifiesTlsFailuresFromTheExceptionChain(CapturedOutput output) throws Exception {
        try (var workers = Executors.newVirtualThreadPerTaskExecutor();
             var socket = new ServerSocket()) {
            socket.bind(new InetSocketAddress("127.0.0.1", 0));
            workers.submit(() -> {
                try (var peer = socket.accept()) {
                    peer.setSoTimeout(3000);
                    var input = new java.io.DataInputStream(peer.getInputStream());
                    input.skipNBytes(3); // TLS record type and version.
                    input.skipNBytes(input.readUnsignedShort());
                    peer.getOutputStream().write("HTTP/1.1 400 Bad Request\r\n\r\n".getBytes(StandardCharsets.US_ASCII));
                }
                return null;
            });
            String endpoint = "https://127.0.0.1:" + socket.getLocalPort() + "/api/";
            var api = MockMvcBuilders.standaloneSetup(new PlaceController(new ObjectMapper(), endpoint)).build();
            api.perform(get("/api/v1/places").param("q", "Private-TLS-Address"))
                    .andExpect(status().isServiceUnavailable());
            assertThat(output.getAll()).contains("provider=photon", "chain=ExecutionException>", "SSL")
                    .doesNotContain("Private-TLS-Address");
        }
    }

    @Test
    @ExtendWith(OutputCaptureExtension.class)
    void logsProviderStatusWithoutTheAddressOrResponseBody(CapturedOutput output) throws Exception {
        var photon = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        photon.createContext("/api/", exchange -> {
            byte[] body = "private-provider-detail".getBytes(StandardCharsets.UTF_8);
            try (exchange) {
                exchange.sendResponseHeaders(403, body.length);
                exchange.getResponseBody().write(body);
            }
        });
        photon.start();
        try {
            String endpoint = "http://127.0.0.1:" + photon.getAddress().getPort() + "/api/";
            var api = MockMvcBuilders.standaloneSetup(new PlaceController(new ObjectMapper(), endpoint)).build();
            api.perform(get("/api/v1/places").param("q", "Private-Test-Address-123").param("fresh", "true"))
                    .andExpect(status().isServiceUnavailable());
            assertThat(output.getAll()).contains("provider=photon", "status=403")
                    .doesNotContain("Private-Test-Address-123", "private-provider-detail");
        } finally {
            photon.stop(0);
        }
    }

    @Test void repeatedFreshSearchesReachPhotonEvenWithARecentCachedResult() throws Exception {
        var requests=new AtomicInteger();
        var photon=HttpServer.create(new InetSocketAddress("127.0.0.1",0),0);
        photon.createContext("/api/", exchange -> {
            requests.incrementAndGet();
            byte[] body="{\"features\":[]}".getBytes(StandardCharsets.UTF_8);
            exchange.sendResponseHeaders(200,body.length);
            try (var out=exchange.getResponseBody()) { out.write(body); }
        });
        photon.start();
        try {
            String endpoint="http://127.0.0.1:"+photon.getAddress().getPort()+"/api/";
            var api=MockMvcBuilders.standaloneSetup(new PlaceController(new ObjectMapper(),endpoint)).build();
            var path="/api/v1/places";
            var address="Avenida Paulista 1578";
            api.perform(get(path).param("q",address)).andExpect(status().isOk());
            api.perform(get(path).param("q",address)).andExpect(status().isOk());
            assertEquals(1,requests.get());
            for (int expected=2;expected<=3;expected++) {
                Thread.sleep(1150);
                api.perform(get(path).param("q",address).param("fresh","true")).andExpect(status().isOk());
                assertEquals(expected,requests.get());
            }
        } finally { photon.stop(0); }
    }

    @Test void excludesResultsOutsideTheMunicipalityEvenWithASaoPauloLabel() throws Exception {
        var photon = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        photon.createContext("/api/", exchange -> {
            byte[] body = """
                {"features":[
                  {"geometry":{"coordinates":[-46.7917,-23.5326]},
                   "properties":{"name":"Prédio fora da capital","city":"São Paulo"}},
                  {"geometry":{"coordinates":[-46.6559,-23.5613]},
                   "properties":{"name":"Prédio na capital","city":"São Paulo"}}
                ]}
                """.getBytes(StandardCharsets.UTF_8);
            exchange.sendResponseHeaders(200, body.length);
            try (var out = exchange.getResponseBody()) { out.write(body); }
        });
        photon.start();
        try {
            String endpoint = "http://127.0.0.1:" + photon.getAddress().getPort() + "/api/";
            var api = MockMvcBuilders.standaloneSetup(new PlaceController(new ObjectMapper(), endpoint)).build();
            api.perform(get("/api/v1/places").param("fresh", "true").param("q", "Prédio"))
                    .andExpect(status().isOk())
                    .andExpect(header().string("Cache-Control", "no-store"))
                    .andExpect(jsonPath("$.length()").value(1))
                    .andExpect(jsonPath("$[0].name").value("Prédio na capital"));
        } finally {
            photon.stop(0);
        }
    }

    @Test void keepsTheCapitalPointWhenAnUpstreamDuplicateComesFirstOutsideTheCity() throws Exception {
        var photon = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        photon.createContext("/api/", exchange -> {
            byte[] body = """
                {"features":[
                  {"geometry":{"coordinates":[-46.7609,-23.545]},
                   "properties":{"name":"Prédio de Teste","city":"São Paulo"}},
                  {"geometry":{"coordinates":[-46.7601,-23.545]},
                   "properties":{"name":"Prédio de Teste","city":"São Paulo"}}
                ]}
                """.getBytes(StandardCharsets.UTF_8);
            exchange.sendResponseHeaders(200, body.length);
            try (var out = exchange.getResponseBody()) { out.write(body); }
        });
        photon.start();
        try {
            String endpoint = "http://127.0.0.1:" + photon.getAddress().getPort() + "/api/";
            var api = MockMvcBuilders.standaloneSetup(new PlaceController(new ObjectMapper(), endpoint)).build();
            api.perform(get("/api/v1/places").param("fresh", "true").param("q", "Prédio de Teste"))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.length()").value(1))
                    .andExpect(jsonPath("$[0].longitude").value(-46.7601));
        } finally {
            photon.stop(0);
        }
    }

    @Test void timesOutAStalledBodyAndAllowsTheNextSearch() throws Exception {
        var requests = new AtomicInteger();
        var releaseBody = new CountDownLatch(1);
        var photon = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        try (var workers = Executors.newVirtualThreadPerTaskExecutor()) {
            photon.setExecutor(workers);
            photon.createContext("/api/", exchange -> {
                byte[] body = "{\"features\":[]}".getBytes(StandardCharsets.UTF_8);
                exchange.sendResponseHeaders(200, body.length);
                try (var out = exchange.getResponseBody()) {
                    if (requests.incrementAndGet() == 1) {
                        out.write(body, 0, 1);
                        out.flush();
                        releaseBody.await();
                        out.write(body, 1, body.length - 1);
                    } else {
                        out.write(body);
                    }
                } catch (InterruptedException e) {
                    Thread.currentThread().interrupt();
                }
            });
            photon.start();
            try {
                String endpoint = "http://127.0.0.1:" + photon.getAddress().getPort() + "/api/";
                var api = MockMvcBuilders.standaloneSetup(new PlaceController(new ObjectMapper(), endpoint)).build();
                assertTimeoutPreemptively(Duration.ofSeconds(13), () -> {
                    api.perform(get("/api/v1/places").param("fresh", "true").param("q", "Endereço de teste"))
                            .andExpect(status().isServiceUnavailable());
                    api.perform(get("/api/v1/places").param("fresh", "true").param("q", "Outro endereço"))
                            .andExpect(status().isOk())
                            .andExpect(jsonPath("$.length()").value(0));
                });
                assertEquals(2, requests.get());
            } finally {
                releaseBody.countDown();
                photon.stop(0);
            }
        }
    }
}
