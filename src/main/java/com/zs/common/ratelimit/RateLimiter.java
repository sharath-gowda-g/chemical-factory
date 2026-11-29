package com.zs.common.ratelimit;

import org.springframework.stereotype.Component;

import java.time.Clock;
import java.time.Duration;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Fixed-window request counter per key (e.g. "login:203.0.113.7").
 * <p>
 * Kept in memory, so limits apply per application instance. When running several instances behind a
 * load balancer, replace this class's storage with a shared store (e.g. Redis INCR + EXPIRE); callers
 * do not change.
 */
@Component
public class RateLimiter {

    private static final int MAX_KEYS = 50_000;

    private final Map<String, Window> windows = new ConcurrentHashMap<>();
    private final Clock clock;

    public RateLimiter(Clock clock) {
        this.clock = clock;
    }

    /** Outcome of a check: allowed, or blocked with seconds until the window resets. */
    public record Decision(boolean allowed, long retryAfterSeconds) {
    }

    /** Counts one hit for {@code key} and says whether it is within {@code limit} per {@code window}. */
    public Decision hit(String key, int limit, Duration window) {
        long now = clock.millis();
        evictIfLarge(now);
        Window w = windows.compute(key, (k, existing) ->
                existing == null || existing.expiresAt <= now ? new Window(now + window.toMillis(), 1) : existing.increment());
        return w.count <= limit ? new Decision(true, 0) : new Decision(false, retryAfter(w, now));
    }

    /** True when {@code key} has already reached {@code limit} in its current window (does not count a hit). */
    public Decision peek(String key, int limit) {
        long now = clock.millis();
        Window w = windows.get(key);
        if (w == null || w.expiresAt <= now || w.count < limit) {
            return new Decision(true, 0);
        }
        return new Decision(false, retryAfter(w, now));
    }

    public void reset(String key) {
        windows.remove(key);
    }

    private static long retryAfter(Window w, long now) {
        return Math.max(1, (w.expiresAt - now + 999) / 1000);
    }

    private void evictIfLarge(long now) {
        if (windows.size() > MAX_KEYS) {
            windows.values().removeIf(w -> w.expiresAt <= now);
        }
    }

    private static final class Window {
        private final long expiresAt;
        private final int count;

        private Window(long expiresAt, int count) {
            this.expiresAt = expiresAt;
            this.count = count;
        }

        private Window increment() {
            return new Window(expiresAt, count + 1);
        }
    }
}
