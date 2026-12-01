package br.com.norte.api;

import java.io.IOException;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.ByteBuffer;
import java.util.List;
import java.util.concurrent.CompletionStage;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.Flow;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;

final class UpstreamResponse {
    private UpstreamResponse() {}

    static final class UnexpectedStatus extends IOException {
        final int status;

        UnexpectedStatus(int status) {
            super("Unexpected upstream HTTP status " + status);
            this.status = status;
        }
    }

    static byte[] read(HttpClient client, HttpRequest request, int maxBytes)
            throws InterruptedException, ExecutionException, TimeoutException {
        long timeout = request.timeout().orElseThrow().toNanos();
        var response = client.sendAsync(request, info -> new BoundedBody(info.statusCode(), maxBytes));
        try {
            // Wait for the complete response, including the body, within the request timeout.
            return response.get(timeout, TimeUnit.NANOSECONDS).body();
        } finally {
            if (!response.isDone()) response.cancel(true);
        }
    }

    private static final class BoundedBody implements HttpResponse.BodySubscriber<byte[]> {
        private final HttpResponse.BodySubscriber<byte[]> body = HttpResponse.BodySubscribers.ofByteArray();
        private final int status;
        private int remaining;
        private Flow.Subscription subscription;

        BoundedBody(int status, int maxBytes) {
            this.status = status;
            this.remaining = maxBytes;
        }

        @Override public CompletionStage<byte[]> getBody() {
            return body.getBody();
        }

        @Override public void onSubscribe(Flow.Subscription subscription) {
            this.subscription = subscription;
            if (status != 200) {
                body.onError(new UnexpectedStatus(status));
                subscription.cancel();
                return;
            }
            body.onSubscribe(subscription);
        }

        @Override public void onNext(List<ByteBuffer> chunks) {
            for (var chunk : chunks) {
                remaining -= chunk.remaining();
                if (remaining < 0) {
                    subscription.cancel();
                    body.onError(new IOException("Resposta do serviço externo excedeu o limite."));
                    return;
                }
            }
            body.onNext(chunks);
        }

        @Override public void onError(Throwable error) {
            body.onError(error);
        }

        @Override public void onComplete() {
            body.onComplete();
        }
    }
}
