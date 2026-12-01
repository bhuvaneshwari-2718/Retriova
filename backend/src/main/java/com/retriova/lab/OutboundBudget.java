package com.retriova.lab;

import java.time.Duration;
import java.util.concurrent.Semaphore;
import java.util.function.Supplier;
import org.springframework.stereotype.Component;
import org.springframework.web.server.ResponseStatusException;
import static org.springframework.http.HttpStatus.TOO_MANY_REQUESTS;

@Component
class OutboundBudget {
    private static final int BURST = 20;
    private static final double NANOS_PER_TOKEN = Duration.ofSeconds(3).toNanos();
    private final Semaphore concurrent = new Semaphore(2);
    private double tokens = BURST;
    private long last = System.nanoTime();

    <T> T execute(Supplier<T> action) {
        if (!concurrent.tryAcquire()) throw limited("Two outbound operations are already running");
        try {
            takeToken();
            return action.get();
        } finally {
            concurrent.release();
        }
    }

    private synchronized void takeToken() {
        long now = System.nanoTime();
        tokens = Math.min(BURST, tokens + (now - last) / NANOS_PER_TOKEN);
        last = now;
        if (tokens < 1) throw limited("Outbound rate limit reached. Try again in a few seconds");
        tokens--;
    }

    private ResponseStatusException limited(String message) {
        return new ResponseStatusException(TOO_MANY_REQUESTS, message);
    }
}
