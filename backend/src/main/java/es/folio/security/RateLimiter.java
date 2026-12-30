package es.folio.security;

import com.github.benmanes.caffeine.cache.Cache;
import com.github.benmanes.caffeine.cache.Caffeine;
import java.time.Duration;
import java.util.concurrent.atomic.AtomicInteger;
import org.springframework.stereotype.Component;

/** Ventana fija de un minuto en memoria. Con varias réplicas debe moverse a Redis (ver DECISIONS.md). */
@Component
public class RateLimiter {
    private final Cache<String, AtomicInteger> windows = Caffeine.newBuilder().expireAfterWrite(Duration.ofMinutes(1)).maximumSize(200_000).build();

    public boolean allow(String key, int perMinute) {
        return windows.get(key, k -> new AtomicInteger()).incrementAndGet() <= perMinute;
    }

    public void reset() {
        windows.invalidateAll();
    }
}
