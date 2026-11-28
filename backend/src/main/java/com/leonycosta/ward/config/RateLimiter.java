package com.leonycosta.ward.config;

import org.springframework.stereotype.Component;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayDeque;
import java.util.Deque;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

// How often one person may ask Ward to reach out to someone else: a provider (checking a key, listing what it
// reaches), a mail or Discord server (a test message), or every provider of a project at once (check now). Without
// it, Ward could be used to try passwords on a database, flood an inbox from Ward's domain, or keep the scheduled
// checks of everyone else waiting behind a stream of "check now".
//
// A sliding window per person and action, kept in memory: a restart forgets it, which only ever lets a person try
// again sooner. Over the limit: 429 (TooManyRequestsException), with the seconds to wait.
@Component
public class RateLimiter {

    public enum Action {
        VALIDATE_KEY(10, Duration.ofMinutes(1)),
        LIST_RESOURCES(20, Duration.ofMinutes(1)),
        SEND_TEST(5, Duration.ofMinutes(10)),
        CHECK_NOW(5, Duration.ofMinutes(1));

        public final int most;
        public final Duration per;

        Action(int most, Duration per) {
            this.most = most;
            this.per = per;
        }
    }

    private record Key(UUID user, Action action) {
    }

    // above this many people × actions, the windows that ended are dropped
    private static final int TIDY_ABOVE = 10_000;

    private final Clock clock;
    private final Map<Key, Deque<Instant>> calls = new ConcurrentHashMap<>();

    public RateLimiter(Clock clock) {
        this.clock = clock;
    }

    // Counts one call; throws when the person already made the most the action allows in its window
    public void check(UUID user, Action action) {
        Instant now = clock.instant();
        Instant from = now.minus(action.per);
        Deque<Instant> times = calls.computeIfAbsent(new Key(user, action), k -> new ArrayDeque<>());
        synchronized (times) {
            while (!times.isEmpty() && !times.peekFirst().isAfter(from)) {
                times.pollFirst();
            }
            if (times.size() >= action.most) {
                long wait = Math.max(1, Duration.between(now, times.peekFirst().plus(action.per)).toSeconds());
                throw new TooManyRequestsException(wait);
            }
            times.addLast(now);
        }
        if (calls.size() > TIDY_ABOVE) {
            calls.entrySet().removeIf(e -> {
                synchronized (e.getValue()) {
                    Instant last = e.getValue().peekLast();
                    return last == null || !last.isAfter(now.minus(e.getKey().action().per));
                }
            });
        }
    }
}
