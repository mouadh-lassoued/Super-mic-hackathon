package com.supermariohackathon.security;

import java.time.Duration;
import java.util.concurrent.ConcurrentHashMap;
import org.springframework.stereotype.Component;

@Component
public class RateLimitService {

    private final ConcurrentHashMap<String, Window> windows = new ConcurrentHashMap<>();

    public boolean isAllowed(String key, int maxAttempts, Duration window) {
        Window current = windows.get(key);
        if (current == null) {
            return true;
        }
        long now = System.currentTimeMillis();
        if (now - current.startMillis() >= Math.max(1, window.toMillis())) {
            windows.remove(key, current);
            return true;
        }
        return current.count() < Math.max(1, maxAttempts);
    }

    public void recordFailure(String key, Duration window) {
        long now = System.currentTimeMillis();
        long windowMillis = Math.max(1, window.toMillis());
        windows.compute(key, (ignored, existing) -> {
            if (existing == null || now - existing.startMillis() >= windowMillis) {
                return new Window(now, 1);
            }
            return new Window(existing.startMillis(), existing.count() + 1);
        });
    }

    public void clear() {
        windows.clear();
    }

    private record Window(long startMillis, int count) {
    }
}
