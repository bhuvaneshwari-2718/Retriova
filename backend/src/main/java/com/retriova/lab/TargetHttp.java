package com.retriova.lab;

import java.io.IOException;
import java.net.Proxy;
import java.net.ProxySelector;
import java.net.SocketAddress;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.ByteBuffer;
import java.time.Duration;
import java.util.List;
import java.util.concurrent.*;
import java.util.concurrent.Flow;
import org.springframework.stereotype.Component;
import static com.retriova.lab.ConnectedModels.*;

@Component
class TargetHttp {
    private static final int MAX_RESPONSE = 32 * 1024;
    private static final Duration TIMEOUT = Duration.ofSeconds(4);
    private final HttpClient client = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(2))
            .followRedirects(HttpClient.Redirect.NEVER).proxy(new ProxySelector() {
                @Override public List<Proxy> select(URI uri) { return List.of(Proxy.NO_PROXY); }
                @Override public void connectFailed(URI uri, SocketAddress address, IOException failure) {}
            }).build();

    record Response(Integer status, byte[] body, long durationMs, String error) {
        boolean success() { return error == null && status != null && status >= 200 && status < 300; }
    }

    Response probe(ApprovedTarget target) {
        return send(builder(target, target.probePath()).GET().build());
    }

    Response attempt(ApprovedTarget target, Profile profile, String workspace, String runId, String key, boolean delay) {
        var request = builder(target, profile.path());
        if (target.id() == Target.SAMPLE) {
            request.header("X-Retriova-Workspace", workspace).header("X-Retriova-Run", runId);
            if (delay) request.header("X-Retriova-Delay-Ms", "1200");
        }
        if (!profile.testLabel().isEmpty()) request.header("X-Test-Label", profile.testLabel());
        if (key != null) request.header(profile.keyHeader(), key);
        if (profile.method().equals("POST")) {
            request.header("Content-Type", "application/json").POST(HttpRequest.BodyPublishers.ofString(profile.requestJson()));
        } else {
            request.GET();
        }
        return send(request.build());
    }

    Response verify(ApprovedTarget target, String workspace, String run, String mode) {
        return send(builder(target, "/demo/verification/" + mode).header("X-Retriova-Workspace", workspace)
                .header("X-Retriova-Run", run).GET().build());
    }

    Response reset(ApprovedTarget target, String workspace) {
        return send(builder(target, "/demo/workspace").header("X-Retriova-Workspace", workspace).DELETE().build());
    }

    private HttpRequest.Builder builder(ApprovedTarget target, String path) {
        return HttpRequest.newBuilder(URI.create(target.baseUrl() + path)).timeout(TIMEOUT)
                .header("Accept", "application/json");
    }

    private Response send(HttpRequest request) {
        long start = System.nanoTime();
        var observedStatus = new java.util.concurrent.atomic.AtomicReference<Integer>();
        var pending = client.sendAsync(request, info -> {
            observedStatus.set(info.statusCode());
            return limitedBody();
        });
        try {
            var response = pending.get(TIMEOUT.toMillis(), TimeUnit.MILLISECONDS);
            return new Response(response.statusCode(), response.body(), elapsed(start), null);
        } catch (TimeoutException failure) {
            pending.cancel(true);
            return new Response(observedStatus.get(), new byte[0], elapsed(start), "Request timed out");
        } catch (InterruptedException failure) {
            pending.cancel(true);
            Thread.currentThread().interrupt();
            return new Response(observedStatus.get(), new byte[0], elapsed(start), "Request interrupted");
        } catch (ExecutionException failure) {
            Throwable cause = failure.getCause();
            String message = switch (cause) {
                case ResponseLimit ignored -> "Response exceeded 32 KiB";
                case java.net.http.HttpTimeoutException ignored -> "Request timed out";
                default -> "Target connection failed";
            };
            return new Response(observedStatus.get(), new byte[0], elapsed(start), message);
        }
    }

    private static HttpResponse.BodySubscriber<byte[]> limitedBody() {
        var delegate = HttpResponse.BodySubscribers.ofByteArray();
        return new HttpResponse.BodySubscriber<>() {
            private Flow.Subscription subscription;
            private int received;

            @Override public CompletionStage<byte[]> getBody() { return delegate.getBody(); }
            @Override public void onSubscribe(Flow.Subscription value) {
                subscription = value;
                delegate.onSubscribe(value);
            }
            @Override public void onNext(List<ByteBuffer> buffers) {
                for (var buffer : buffers) {
                    if (buffer.remaining() > MAX_RESPONSE - received) {
                        subscription.cancel();
                        delegate.onError(new ResponseLimit());
                        return;
                    }
                    received += buffer.remaining();
                }
                delegate.onNext(buffers);
            }
            @Override public void onError(Throwable error) { delegate.onError(error); }
            @Override public void onComplete() { delegate.onComplete(); }
        };
    }

    private static long elapsed(long start) { return TimeUnit.NANOSECONDS.toMillis(System.nanoTime() - start); }
    private static final class ResponseLimit extends IOException {}
}
