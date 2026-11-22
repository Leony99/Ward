package com.leonycosta.ward.check;

import com.leonycosta.ward.project.ComponentRepository;
import com.leonycosta.ward.project.Project;
import com.leonycosta.ward.project.ProjectChanged;
import com.leonycosta.ward.project.ProjectRepository;
import org.springframework.stereotype.Component;
import org.springframework.transaction.event.TransactionPhase;
import org.springframework.transaction.event.TransactionalEventListener;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Function;
import java.util.stream.Collectors;

// The monitored projects (schedule, report mode and components with a url), kept in memory so a tick does not query
// the database every 5 minutes.
//
// It is reloaded when a project changes (ProjectChanged event, after the change is committed) and, as a safety net,
// every 6 h. Ward runs a single instance, so every change goes through here; a frequent reload (e.g. every 10 min)
// would keep Neon awake all the time, because it only sleeps after 5 min without use.
//
// It also remembers which projects were saved (created or edited) since the last tick: those run on the next one.
@Component
public class MonitoredComponentCache {

    static final Duration RELOAD = Duration.ofHours(6);

    private final ComponentRepository components;
    private final ProjectRepository projectRepository;
    private final CurrentState state;
    private final Clock clock;

    private volatile List<MonitoredProject> list = List.of();
    private volatile Instant loadedAt;
    private volatile boolean stale = true;
    private final Set<UUID> saved = ConcurrentHashMap.newKeySet();

    public MonitoredComponentCache(ComponentRepository components, ProjectRepository projectRepository,
                                   CurrentState state, Clock clock) {
        this.components = components;
        this.projectRepository = projectRepository;
        this.state = state;
        this.clock = clock;
    }

    public List<MonitoredProject> projects() {
        Instant now = clock.instant();
        if (stale || loadedAt == null || loadedAt.plus(RELOAD).isBefore(now)) {
            // mark before querying: a change that arrives during the query marks it stale again
            stale = false;
            list = load();
            loadedAt = now;
        }
        return list;
    }

    // The projects saved since the last call (and forgets them)
    public Set<UUID> takeSaved() {
        Set<UUID> taken = new HashSet<>(saved);
        saved.removeAll(taken);
        return taken;
    }

    // Two queries: the components with a url (box order) and their projects' schedules
    private List<MonitoredProject> load() {
        Map<UUID, List<MonitoredComponent>> byProject = new LinkedHashMap<>();
        for (MonitoredComponent c : components.monitoredComponents()) {
            byProject.computeIfAbsent(c.projectId(), id -> new ArrayList<>()).add(c);
        }
        if (byProject.isEmpty()) {
            return List.of();
        }
        Map<UUID, Project> projects = projectRepository.findAllById(byProject.keySet()).stream()
                .collect(Collectors.toMap(Project::getId, Function.identity()));
        List<MonitoredProject> result = new ArrayList<>();
        byProject.forEach((id, list) -> {
            Project p = projects.get(id);
            if (p != null) {
                result.add(new MonitoredProject(id, p.getName(), p.getOwnerId(), p.getSchedule(), p.getReportMode(),
                        list));
            }
        });
        return List.copyOf(result);
    }

    @TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT)
    public void projectChanged(ProjectChanged event) {
        stale = true;
        saved.add(event.projectId());
        Set<UUID> forget = new HashSet<>(event.removedComponents());
        forget.addAll(event.componentsWithNewUrl());
        state.forget(forget);
    }
}
