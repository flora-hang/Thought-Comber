package com.thoughtcomber.core;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneId;
import java.time.ZoneOffset;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

class InMemorySessionStoreTest {

    /** A clock tests can move forward. */
    static final class MutableClock extends Clock {
        private Instant now = Instant.parse("2026-12-07T12:00:00Z");

        void advance(Duration d) {
            now = now.plus(d);
        }

        @Override
        public ZoneId getZone() {
            return ZoneOffset.UTC;
        }

        @Override
        public Clock withZone(ZoneId zone) {
            return this;
        }

        @Override
        public Instant instant() {
            return now;
        }
    }

    private MutableClock clock;
    private InMemorySessionStore store;

    @BeforeEach
    void setUp() {
        clock = new MutableClock();
        store = new InMemorySessionStore(clock, Duration.ofMinutes(60), 2);
    }

    private Session session(String id) {
        return new Session(id, clock.instant());
    }

    @Test
    void findsWhatWasStored() {
        store.put(session("a"));
        assertThat(store.find("a")).isPresent();
        assertThat(store.size()).isEqualTo(1);
    }

    @Test
    void unknownAndNullIdsAreEmpty() {
        assertThat(store.find("missing")).isEmpty();
        assertThat(store.find(null)).isEmpty();
        assertThat(store.remove(null)).isFalse();
        assertThat(store.remove("missing")).isFalse();
    }

    @Test
    void removeDeletes() {
        store.put(session("a"));
        assertThat(store.remove("a")).isTrue();
        assertThat(store.find("a")).isEmpty();
        assertThat(store.remove("a")).isFalse();
    }

    @Test
    void expiresAfterTtlOfInactivity() {
        store.put(session("a"));
        clock.advance(Duration.ofMinutes(59).plusSeconds(59));
        assertThat(store.find("a")).isPresent();
        clock.advance(Duration.ofMinutes(60));
        assertThat(store.find("a")).isEmpty();
    }

    @Test
    void expiryBoundaryIsInclusive() {
        store.put(session("a"));
        clock.advance(Duration.ofMinutes(60));
        assertThat(store.find("a")).isEmpty();
    }

    @Test
    void activityExtendsTheLifetime() {
        store.put(session("a"));
        clock.advance(Duration.ofMinutes(40));
        assertThat(store.find("a")).isPresent();
        clock.advance(Duration.ofMinutes(40));
        assertThat(store.find("a")).isPresent();
    }

    @Test
    void sizeIgnoresExpiredSessions() {
        store.put(session("a"));
        clock.advance(Duration.ofMinutes(61));
        assertThat(store.size()).isZero();
    }

    @Test
    void evictsTheLeastRecentlyUsedWhenFull() {
        store.put(session("a"));
        clock.advance(Duration.ofSeconds(1));
        store.put(session("b"));
        clock.advance(Duration.ofSeconds(1));
        store.find("a"); // "a" is now more recent than "b"
        clock.advance(Duration.ofSeconds(1));
        store.put(session("c"));
        assertThat(store.find("b")).isEmpty();
        assertThat(store.find("a")).isPresent();
        assertThat(store.find("c")).isPresent();
        assertThat(store.size()).isEqualTo(2);
    }

    @Test
    void rejectsBadConfiguration() {
        assertThatThrownBy(() -> new InMemorySessionStore(clock, Duration.ZERO, 5))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> new InMemorySessionStore(clock, Duration.ofMinutes(-1), 5))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> new InMemorySessionStore(clock, Duration.ofMinutes(1), 0))
                .isInstanceOf(IllegalArgumentException.class);
    }
}
