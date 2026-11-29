package br.com.norte.api;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import jakarta.validation.Valid;
import jakarta.validation.constraints.DecimalMax;
import jakarta.validation.constraints.DecimalMin;
import java.io.IOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.time.Duration;
import java.util.Locale;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.server.ResponseStatusException;

@RestController
@RequestMapping("/api/v1")
public class TravelController {
    private static final int MAX_RESPONSE_BYTES = 2_000_000;
    private final RoutePavement pavement;
    private final ObjectMapper json;
    private final String routingEndpoint;
    private final HttpClient http = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(5)).build();
    private long lastRoute;

    public TravelController(ObjectMapper json, RoutePavement pavement,
                            @Value("${routing.url:https://router.project-osrm.org/route/v1/driving/}") String routingEndpoint) {
        this.json = json;
        this.pavement = pavement;
        this.routingEndpoint = routingEndpoint.endsWith("/") ? routingEndpoint : routingEndpoint + "/";
    }

    public record RouteRequest(
            @DecimalMin("-24.1") @DecimalMax("-23.3") double fromLat,
            @DecimalMin("-46.9") @DecimalMax("-46.3") double fromLon,
            @DecimalMin("-24.1") @DecimalMax("-23.3") double toLat,
            @DecimalMin("-46.9") @DecimalMax("-46.3") double toLon) {}

    @PostMapping("/route/pavement")
    public RoutePavement.Result pavement(@Valid @RequestBody RouteRequest route) {
        if (!pavement.contains(route.fromLon(), route.fromLat())
                || !pavement.contains(route.toLon(), route.toLat())) {
            return RoutePavement.unavailable();
        }
        return pavement.inspect(fetchRoute(route));
    }

    private synchronized JsonNode fetchRoute(RouteRequest route) {
        long now = System.currentTimeMillis();
        if (now - lastRoute < 1100) {
            throw new ResponseStatusException(HttpStatus.TOO_MANY_REQUESTS,
                    "Aguarde um instante antes de consultar outra rota.");
        }
        lastRoute = now;
        String coordinates = String.format(Locale.ROOT, "%.6f,%.6f;%.6f,%.6f",
                route.fromLon(), route.fromLat(), route.toLon(), route.toLat());
        try {
            var request = HttpRequest.newBuilder(URI.create(routingEndpoint
                    + coordinates + "?overview=full&geometries=geojson&steps=true&alternatives=false"))
                    .timeout(Duration.ofSeconds(5)).header("User-Agent", "NorteLocalPilot/0.1").GET().build();
            var result = json.readTree(UpstreamResponse.read(http, request, MAX_RESPONSE_BYTES));
            var routes = result.path("routes");
            if (!result.path("code").asText().equals("Ok") || !routes.isArray() || routes.isEmpty()) {
                throw new IOException();
            }
            var estimatedRoute = routes.get(0);
            var points = estimatedRoute.path("geometry").path("coordinates");
            if (!points.isArray() || points.size() < 2
                    || !estimatedRoute.path("duration").isNumber() || !estimatedRoute.path("distance").isNumber()) {
                throw new IOException();
            }
            return estimatedRoute;
        } catch (Exception e) {
            if (e instanceof InterruptedException) Thread.currentThread().interrupt();
            throw new ResponseStatusException(HttpStatus.SERVICE_UNAVAILABLE,
                    "Não foi possível calcular a rota agora. Tente novamente.");
        }
    }
}
