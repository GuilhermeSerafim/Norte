package br.com.norte.api;

import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.net.ProxySelector;
import java.net.Socket;
import java.net.URI;
import java.util.Arrays;
import java.util.Locale;
import javax.net.ssl.SSLSocket;
import javax.net.ssl.SSLSocketFactory;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

final class GeocoderConnectionProbe {
    private static final Logger LOG = LoggerFactory.getLogger(GeocoderConnectionProbe.class);
    private static final String PHOTON = "photon.komoot.io";

    static void run(String endpoint) {
        String phase = "configuration";
        long started = System.nanoTime();
        try {
            URI uri = URI.create(endpoint);
            boolean https = "https".equalsIgnoreCase(uri.getScheme());
            int port = uri.getPort() >= 0 ? uri.getPort() : https ? 443 : 80;
            String host = uri.getHost();
            LOG.info("Geocoder probe scheme={} host={} port={} defaultPath={}",
                    uri.getScheme(), host, port, "/api/".equals(uri.getPath()));
            if (!https || !PHOTON.equalsIgnoreCase(host) || port != 443) return;
            var proxySelector = ProxySelector.getDefault();
            if (proxySelector != null) LOG.info("Geocoder probe proxyTypes={}",
                    proxySelector.select(uri).stream().map(p -> p.type().name()).distinct().toList());

            phase = "dns";
            InetAddress[] answers = InetAddress.getAllByName(host);
            LOG.info("Geocoder probe dns={}", Arrays.stream(answers).map(InetAddress::getHostAddress).toList());
            phase = "tcp";
            try (var socket = new Socket()) {
                socket.connect(new InetSocketAddress(host, port), 4000);
                LOG.info("Geocoder probe tcp=connected");
                phase = "tls";
                var factory = (SSLSocketFactory) SSLSocketFactory.getDefault();
                try (var tls = (SSLSocket) factory.createSocket(socket, host, port, true)) {
                    tls.setSoTimeout(4000);
                    var options = tls.getSSLParameters();
                    options.setEndpointIdentificationAlgorithm("HTTPS");
                    tls.setSSLParameters(options);
                    tls.startHandshake();
                    LOG.info("Geocoder probe tls=verified protocol={}", tls.getSession().getProtocol());
                }
            }
        } catch (Exception error) {
            // Only emit a known network reason, never a request URI or free-form message.
            String message = String.valueOf(error.getMessage()).toLowerCase(Locale.ROOT);
            String reason = java.util.stream.Stream.of("connection refused", "network is unreachable",
                            "no route to host", "timed out", "connection reset", "permission denied")
                    .filter(message::contains).findFirst().orElse("unspecified");
            LOG.info("Geocoder probe failed phase={} type={} reason={} elapsedMs={}",
                    phase, error.getClass().getSimpleName(), reason, (System.nanoTime() - started) / 1_000_000);
        }
    }
}
