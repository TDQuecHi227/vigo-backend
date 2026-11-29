package com.vigo_be.infrastructure.integration.maps;

import java.util.ArrayDeque;
import java.util.Deque;
import java.util.function.LongSupplier;

import org.springframework.stereotype.Component;

/** Shared by all Goong API calls in this application instance (~5 req/s). */
@Component
public class GoongRateLimiter {
    private final Deque<Long> requests = new ArrayDeque<>();
    private final LongSupplier clock;

    public GoongRateLimiter() {
        this(System::nanoTime);
    }

    GoongRateLimiter(LongSupplier clock) {
        this.clock = clock;
    }

    public synchronized boolean tryAcquire() {
        long now = clock.getAsLong();
        while (!requests.isEmpty() && now - requests.peekFirst() >= 1_000_000_000L) {
            requests.removeFirst();
        }
        if (requests.size() >= 5) {
            return false;
        }
        requests.addLast(now);
        return true;
    }
}
