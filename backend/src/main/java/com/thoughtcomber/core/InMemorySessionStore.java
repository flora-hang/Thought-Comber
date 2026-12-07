package com.thoughtcomber.core;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Keeps sessions in memory only. Nothing the user writes is written to disk or a database.
 * Sessions expire after a period of inactivity, and the oldest are evicted if the store is full.
 */
public class InMemorySessionStore {
    private final Map<String, Session> sessions = new ConcurrentHashMap<>();
    private final Clock clock;
    private final Duration ttl;
    private final int maxSessions;

    public InMemorySessionStore(Clock clock, Duration ttl, int maxSessions) {
        if (ttl.isZero() || ttl.isNegative()) {
            throw new IllegalArgumentException("ttl must be positive");
        }
        if (maxSessions < 1) {
            throw new IllegalArgumentException("maxSessions must be at least 1");
        }
        this.clock = clock;
        this.ttl = ttl;
        this.maxSessions = maxSessions;
    }

    synchronized void put(Session session) {
        purgeExpired();
        while (sessions.size() >= maxSessions) {
            evictOldest();
        }
        session.touch(clock.instant());
        sessions.put(session.id(), session);
    }

    Optional<Session> find(String id) {
        if (id == null) {
            return Optional.empty();
        }
        Session s = sessions.get(id);
        if (s == null) {
            return Optional.empty();
        }
        if (isExpired(s)) {
            sessions.remove(id, s);
            return Optional.empty();
        }
        s.touch(clock.instant());
        return Optional.of(s);
    }

    boolean remove(String id) {
        return id != null && sessions.remove(id) != null;
    }

    /** Number of live (non-expired) sessions. */
    public int size() {
        purgeExpired();
        return sessions.size();
    }

    private boolean isExpired(Session s) {
        return !s.lastAccess.plus(ttl).isAfter(clock.instant());
    }

    private void purgeExpired() {
        sessions.values().removeIf(this::isExpired);
    }

    private void evictOldest() {
        sessions.values().stream()
                .min((a, b) -> {
                    Instant x = a.lastAccess;
                    Instant y = b.lastAccess;
                    return x.compareTo(y);
                })
                .ifPresent(oldest -> sessions.remove(oldest.id(), oldest));
    }
}
