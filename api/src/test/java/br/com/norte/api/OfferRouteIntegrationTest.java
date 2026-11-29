package br.com.norte.api;

import com.fasterxml.jackson.databind.JsonNode;
import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpServer;
import java.io.IOException;
import java.net.InetSocketAddress;
import java.net.URLDecoder;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.client.TestRestTemplate;
import org.springframework.http.HttpStatus;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;

import static org.assertj.core.api.Assertions.assertThat;

@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
class OfferRouteIntegrationTest {
    private static HttpServer providers;
    @Autowired private TestRestTemplate client;

    @DynamicPropertySource
    static void localProviders(DynamicPropertyRegistry registry) throws IOException {
        providers = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        providers.createContext("/api/", exchange -> {
            if (!query(exchange).contains("q=Rua São Carlos do Pinhal 246")) {
                respond(exchange, 200, "{\"type\":\"FeatureCollection\",\"features\":[]}");
                return;
            }
            respond(exchange, 200, """
                {"type":"FeatureCollection","features":[{"type":"Feature",
                 "geometry":{"type":"Point","coordinates":[-46.64991,-23.56492]},
                 "properties":{"osm_type":"N","osm_id":1,"osm_key":"building","osm_value":"yes",
                 "street":"Rua São Carlos do Pinhal","housenumber":"246","district":"Bela Vista",
                 "city":"São Paulo","state":"São Paulo","countrycode":"BR","type":"house"}}]}
                """);
        });
        String profile = "/route/v1/driving/";
        providers.createContext(profile, exchange -> {
            if (!query(exchange).containsAll(List.of("steps=true", "geometries=geojson"))) {
                respond(exchange, 400, "{\"code\":\"InvalidOptions\"}");
                return;
            }
            // Echo the requested coordinates so a reversed latitude/longitude cannot yield a repair.
            String[] points = exchange.getRequestURI().getPath().substring(profile.length()).split(";");
            String geometry = """
                    {"type":"LineString","coordinates":[[%s],[%s]]}
                    """.formatted(points[0], points[1]);
            respond(exchange, 200, """
                    {"code":"Ok","routes":[{"distance":65,"duration":12,"geometry":%s,
                    "legs":[{"steps":[{"name":"Rua São Carlos do Pinhal","geometry":%s}]}]}]}
                    """.formatted(geometry, geometry));
        });
        providers.start();
        String origin = "http://127.0.0.1:" + providers.getAddress().getPort();
        registry.add("places.url", () -> origin + "/api/");
        registry.add("routing.url", () -> origin + profile);
    }

    @AfterAll
    static void stopProviders() {
        if (providers != null) providers.stop(0);
    }

    private static List<String> query(HttpExchange exchange) {
        String raw = exchange.getRequestURI().getRawQuery();
        return raw == null ? List.of() : List.of(URLDecoder.decode(raw, StandardCharsets.UTF_8).split("&"));
    }

    private static void respond(HttpExchange exchange, int status, String json) throws IOException {
        byte[] bytes = json.getBytes(StandardCharsets.UTF_8);
        try (exchange) {
            exchange.getResponseHeaders().set("Content-Type", "application/json");
            exchange.sendResponseHeaders(status, bytes.length);
            exchange.getResponseBody().write(bytes);
        }
    }

    @Test
    void findsTheOpenRepairOnTheRouteToTheGeocodedDestination() {
        var places = client.getForEntity("/api/v1/places?fresh=true&q={q}", JsonNode.class,
                "Rua São Carlos do Pinhal 246");
        assertThat(places.getStatusCode()).isEqualTo(HttpStatus.OK);
        JsonNode destination = places.getBody().required(0);
        assertThat(destination.required("street").asText()).isEqualTo("Rua São Carlos do Pinhal");
        double latitude = destination.required("latitude").doubleValue();
        double longitude = destination.required("longitude").doubleValue();
        assertThat(latitude).isEqualTo(-23.56492);
        assertThat(longitude).isEqualTo(-46.64991);

        var route = client.postForEntity("/api/v1/route/pavement", Map.of(
                "fromLat", -23.56511, "fromLon", -46.64934,
                "toLat", latitude, "toLon", longitude), JsonNode.class);

        assertThat(route.getStatusCode()).isEqualTo(HttpStatus.OK);
        JsonNode result = route.getBody();
        assertThat(result.required("coverage").asText()).isEqualTo("full");
        // The bundled SP156 snapshot has an open request at number 246.
        assertThat(result.required("streets").size()).isEqualTo(1);
        assertThat(result.required("streets").required(0).asText()).isEqualTo("Rua São Carlos do Pinhal");
    }
}
