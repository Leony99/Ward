package com.leonycosta.ward.check;

import com.leonycosta.ward.check.MonitoredConnection.KnownProduct;
import com.leonycosta.ward.project.Project;
import com.leonycosta.ward.project.ProjectChanged;
import com.leonycosta.ward.project.ProjectProvider;
import com.leonycosta.ward.project.ProjectProviderRepository;
import com.leonycosta.ward.project.ProviderProduct;
import com.leonycosta.ward.provider.Provider;
import com.leonycosta.ward.provider.ProviderRegistry;
import org.springframework.stereotype.Component;
import org.springframework.transaction.event.TransactionPhase;
import org.springframework.transaction.event.TransactionalEventListener;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

// The monitored projects (schedule, report mode, connected providers and the products already known in each), kept
// in memory so a tick does not query the database every 5 minutes.
//
// It is reloaded when a project changes (ProjectChanged event, after the change is committed), when a run changed
// the stored products (markStale) and, as a safety net, every 6 h. Ward runs a single instance, so every change goes
// through here; a frequent reload (e.g. every 10 min) would keep Neon awake all the time, because it only sleeps
// after 5 min without use.
//
// A connection whose provider Ward no longer has (no Provider bean with its key) is left out: the tick skips it.
// It also remembers which projects were saved (created or edited) since the last tick: those run on the next one.
@Component
public class MonitoredProjectCache {

    static final Duration RELOAD = Duration.ofHours(6);

    private final ProjectProviderRepository connections;
    private final ProviderRegistry registry;
    private final CurrentState state;
    private final Clock clock;

    private volatile List<MonitoredProject> list = List.of();
    private volatile Instant loadedAt;
    private volatile boolean stale = true;
    private final Set<UUID> saved = ConcurrentHashMap.newKeySet();

    public MonitoredProjectCache(ProjectProviderRepository connections, ProviderRegistry registry,
                                 CurrentState state, Clock clock) {
        this.connections = connections;
        this.registry = registry;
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

    // A run changed the stored products: the next call reloads
    public void markStale() {
        stale = true;
    }

    // The projects saved since the last call (and forgets them)
    public Set<UUID> takeSaved() {
        Set<UUID> taken = new HashSet<>(saved);
        saved.removeAll(taken);
        return taken;
    }

    // One query: every connection with its project and its products
    private List<MonitoredProject> load() {
        Map<UUID, Project> projects = new LinkedHashMap<>();
        Map<UUID, List<ProjectProvider>> byProject = new LinkedHashMap<>();
        for (ProjectProvider c : connections.findAllWithProjectAndProducts()) {
            projects.putIfAbsent(c.getProject().getId(), c.getProject());
            byProject.computeIfAbsent(c.getProject().getId(), id -> new ArrayList<>()).add(c);
        }
        List<MonitoredProject> result = new ArrayList<>();
        byProject.forEach((id, list) -> {
            List<MonitoredConnection> monitored = list.stream()
                    .sorted(Comparator.comparingInt(ProjectProvider::getPosition))
                    .map(this::monitored)
                    .flatMap(Optional::stream)
                    .toList();
            if (!monitored.isEmpty()) {
                Project p = projects.get(id);
                result.add(new MonitoredProject(id, p.getName(), p.getOwnerId(), p.getSchedule(), p.getReportMode(),
                        monitored));
            }
        });
        return List.copyOf(result);
    }

    private Optional<MonitoredConnection> monitored(ProjectProvider c) {
        return registry.find(c.getProvider()).map(Provider::name).map(name -> new MonitoredConnection(
                c.getId(), c.getProvider(), name, c.getCredentials(),
                c.getProducts().stream()
                        .sorted(Comparator.comparingInt(ProviderProduct::getPosition))
                        .map(p -> new KnownProduct(p.getId(), p.getProduct(), p.getName(), p.resourceList(),
                                p.getPosition(), p.isBackground()))
                        .toList(), c.chosenResources()));
    }

    @TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT)
    public void projectChanged(ProjectChanged event) {
        stale = true;
        saved.add(event.projectId());
        state.forget(event.removedProducts());
    }
}
