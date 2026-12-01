package br.com.norte.api;

import com.fasterxml.jackson.databind.ObjectMapper;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import java.net.URI;
import java.net.URLEncoder;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.StringJoiner;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.server.ResponseStatusException;

@RestController
@RequestMapping("/api/v1")
public class PlaceController {
    private static final Logger LOG = LoggerFactory.getLogger(PlaceController.class);
    private static final int MAX_RESPONSE_BYTES = 1_000_000;
    private final ObjectMapper json;
    private final String endpoint;
    private final CityBoundary boundary;
    private final HttpClient http = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(4)).build();
    private final Map<String, Cached> cache = new LinkedHashMap<>();
    private long lastRequest;

    private record Cached(long time, List<Place> places) {}

    public record Place(String id, String name, String address, double latitude, double longitude,
                        String accuracy, String city, String street, String district) {}

    public PlaceController(ObjectMapper json,
                           @Value("${places.url:https://photon.komoot.io/api/}") String endpoint) throws IOException {
        this.json = json;
        this.endpoint = endpoint;
        this.boundary = CityBoundary.load(json);
    }

    @org.springframework.context.event.EventListener(org.springframework.boot.context.event.ApplicationReadyEvent.class)
    void checkGeocoderConnection() {
        if (System.getenv("RENDER_INSTANCE_ID") != null) {
            Thread.startVirtualThread(() -> GeocoderConnectionProbe.run(endpoint));
        }
    }

    @GetMapping("/places")
    public synchronized List<Place> search(@RequestParam String q,
                                           @RequestParam(defaultValue = "false") boolean fresh,
                                           HttpServletResponse clientResponse) {
        if (fresh) clientResponse.setHeader("Cache-Control", "no-store");
        String term = q.strip().replaceAll("\\s+", " ");
        if (term.length() < 3 || term.length() > 120) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Digite entre 3 e 120 caracteres.");
        }
        if (term.equalsIgnoreCase("Paulista")) term = "Avenida Paulista";

        String key = term.toLowerCase(Locale.ROOT);
        long now = System.currentTimeMillis();
        Cached hit = fresh ? null : cache.get(key);
        if (hit != null && now - hit.time() < 3_600_000) return hit.places();
        if (now - lastRequest < 1100) {
            throw new ResponseStatusException(HttpStatus.TOO_MANY_REQUESTS, "Aguarde um instante antes de buscar novamente.");
        }
        lastRequest = now;

        try {
            var uri = URI.create(endpoint + "?q=" + URLEncoder.encode(term, StandardCharsets.UTF_8)
                    + "&limit=8&lat=-23.5505&lon=-46.6333&bbox=-46.9,-24.1,-46.3,-23.3");
            var request = HttpRequest.newBuilder(uri).timeout(Duration.ofSeconds(10))
                    .header("User-Agent", "NorteLocalPilot/0.1");
            if (fresh) request.header("Cache-Control", "no-cache, no-store");

            var root = json.readTree(UpstreamResponse.read(http, request.GET().build(), MAX_RESPONSE_BYTES));
            if (!root.path("features").isArray()) throw new IOException();
            List<Place> result = PlaceResults.parse(root, term, boundary);
            if (!fresh) {
                if (cache.size() >= 200) cache.remove(cache.keySet().iterator().next());
                cache.put(key, new Cached(now, result));
            }
            return result;
        } catch (Exception e) {
            if (e instanceof InterruptedException) Thread.currentThread().interrupt();
            // Exception messages and request URIs can contain the driver's destination.
            logLookupFailure(e);
            throw new ResponseStatusException(HttpStatus.SERVICE_UNAVAILABLE,
                    "A busca de endereços está indisponível. Tente novamente.");
        }
    }

    private static void logLookupFailure(Exception failure) {
        var chain = new StringJoiner(">");
        for (Throwable cause = failure; cause != null; cause = cause.getCause()) {
            if (cause instanceof UpstreamResponse.UnexpectedStatus response) {
                LOG.warn("Place lookup failed provider=photon status={}", response.status);
                return;
            }
            chain.add(cause.getClass().getSimpleName());
        }
        var firstCause = failure.getCause() == null ? failure : failure.getCause();
        var frames = firstCause.getStackTrace();
        String origin = frames.length == 0 ? "unknown" : frames[0].getClassName() + "." + frames[0].getMethodName();
        LOG.warn("Place lookup failed provider=photon chain={} origin={}", chain, origin);
    }
}
