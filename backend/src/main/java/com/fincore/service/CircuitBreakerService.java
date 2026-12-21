package com.fincore.service;

import org.springframework.stereotype.Service;

import java.time.Instant;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.Supplier;

/**
 * Lightweight Circuit Breaker (CLOSED -> OPEN -> HALF_OPEN) to isolate
 * downstream notification/analytics calls from failing core transfers.
 */
@Service
public class CircuitBreakerService {
    public enum State { CLOSED, OPEN, HALF_OPEN }

    private static final int FAILURE_THRESHOLD = 3;
    private static final long COOLDOWN_MS = 15_000;

    private final Map<String, BreakerState> breakers = new ConcurrentHashMap<>();

    public <T> T execute(String name, Supplier<T> action, Supplier<T> fallback) {
        BreakerState state = breakers.computeIfAbsent(name, k -> new BreakerState());
        if (state.isOpen()) {
            return fallback.get();
        }
        try {
            T result = action.get();
            state.recordSuccess();
            return result;
        } catch (Exception ex) {
            state.recordFailure();
            return fallback.get();
        }
    }

    public Map<String, String> snapshotStates() {
        Map<String, String> result = new ConcurrentHashMap<>();
        breakers.forEach((k, v) -> result.put(k, v.currentState().name()));
        return result;
    }

    private static class BreakerState {
        private volatile State state = State.CLOSED;
        private final AtomicInteger failures = new AtomicInteger(0);
        private volatile long openedAtMs = 0;

        boolean isOpen() {
            if (state == State.OPEN) {
                if (Instant.now().toEpochMilli() - openedAtMs >= COOLDOWN_MS) {
                    state = State.HALF_OPEN;
                    return false;
                }
                return true;
            }
            return false;
        }

        void recordSuccess() {
            failures.set(0);
            state = State.CLOSED;
        }

        void recordFailure() {
            if (failures.incrementAndGet() >= FAILURE_THRESHOLD) {
                state = State.OPEN;
                openedAtMs = Instant.now().toEpochMilli();
            }
        }

        State currentState() {
            isOpen();
            return state;
        }
    }
}
