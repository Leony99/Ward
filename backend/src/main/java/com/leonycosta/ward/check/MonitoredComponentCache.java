package com.leonycosta.ward.check;

import com.leonycosta.ward.project.ComponentRepository;
import com.leonycosta.ward.project.ProjectChanged;
import org.springframework.stereotype.Component;
import org.springframework.transaction.event.TransactionPhase;
import org.springframework.transaction.event.TransactionalEventListener;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;

// The list of monitored components, kept in memory so the cycle does not query the database every minute.
//
// It is reloaded when a project changes (ProjectChanged event, after the change is committed) and, as a safety net,
// every 6 h. Ward runs a single instance, so every change goes through here; a frequent reload (e.g. every 10 min)
// would keep Neon awake all the time, because it only sleeps after 5 min without use.
@Component
public class MonitoredComponentCache {

    static final Duration RELOAD = Duration.ofHours(6);

    private final ComponentRepository components;
    private final CurrentState state;
    private final Clock clock;

    private volatile List<MonitoredComponent> list = List.of();
    private volatile Instant loadedAt;
    private volatile boolean stale = true;

    public MonitoredComponentCache(ComponentRepository components, CurrentState state, Clock clock) {
        this.components = components;
        this.state = state;
        this.clock = clock;
    }

    public List<MonitoredComponent> components() {
        Instant now = clock.instant();
        if (stale || loadedAt == null || loadedAt.plus(RELOAD).isBefore(now)) {
            // mark before querying: a change that arrives during the query marks it stale again
            stale = false;
            list = List.copyOf(components.monitoredComponents());
            loadedAt = now;
        }
        return list;
    }

    @TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT)
    public void projectChanged(ProjectChanged event) {
        stale = true;
        Set<UUID> forget = new HashSet<>(event.removedComponents());
        forget.addAll(event.componentsWithNewUrl());
        state.forget(forget);
    }
}
