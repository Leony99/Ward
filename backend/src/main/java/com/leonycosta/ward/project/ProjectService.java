package com.leonycosta.ward.project;

import com.leonycosta.ward.check.CheckService;
import com.leonycosta.ward.check.StatusLookup;
import com.leonycosta.ward.config.ConflictException;
import com.leonycosta.ward.config.NotFoundException;
import com.leonycosta.ward.config.RuleViolationException;
import com.leonycosta.ward.crypto.Contexts;
import com.leonycosta.ward.crypto.Encryptor;
import com.leonycosta.ward.project.dto.DashboardResponse;
import com.leonycosta.ward.project.dto.DetailResponse;
import com.leonycosta.ward.project.dto.ProductResponse;
import com.leonycosta.ward.project.dto.ProjectRequest;
import com.leonycosta.ward.project.dto.ProjectResponse;
import com.leonycosta.ward.project.dto.ProviderRequest;
import com.leonycosta.ward.project.dto.ProviderResponse;
import com.leonycosta.ward.project.dto.ScheduleRequest;
import com.leonycosta.ward.project.dto.ScheduleResponse;
import com.leonycosta.ward.provider.Provider;
import com.leonycosta.ward.provider.ProviderRegistry;
import com.leonycosta.ward.provider.Validation;
import org.springframework.context.support.DefaultMessageSourceResolvable;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Clock;
import java.time.DateTimeException;
import java.time.Instant;
import java.time.LocalTime;
import java.time.ZoneId;
import java.time.format.DateTimeParseException;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.function.Function;
import java.util.regex.Pattern;
import java.util.stream.Collectors;

// Project rules:
//   - each user only sees and changes their own projects (another person's project answers 404);
//   - the schedule: an interval from Schedule.INTERVALS, or 1 to 6 different daily times in steps of 5 minutes
//     (the tick comes every 5 minutes), and a known time zone;
//   - providers: each key must belong to a Provider bean and appear once; the list order is the box order;
//     updating keeps the connections (and products) of the keys that stay and deletes the others, with their
//     products and history;
//   - a provider that needs a key gets one when it is connected (validated by the provider, never trusted from the
//     screen) and keeps it while the request sends none; the key is stored encrypted and never returned.
// The order of the cards (reorder) does not touch the checks, so it publishes nothing.
// After every other change, publishes ProjectChanged so the check cycle updates itself.
// "Check now" runs the project right away, through CheckService.
@Service
public class ProjectService {

    private final ProjectRepository projects;
    private final ApplicationEventPublisher events;
    private final StatusLookup status;
    private final CheckService checks;
    private final ProviderRegistry registry;
    private final Encryptor encryptor;
    private final Clock clock;

    private static final Pattern HH_MM = Pattern.compile("\\d{2}:\\d{2}");

    public ProjectService(ProjectRepository projects, ApplicationEventPublisher events, StatusLookup status,
                          CheckService checks, ProviderRegistry registry, Encryptor encryptor, Clock clock) {
        this.projects = projects;
        this.events = events;
        this.status = status;
        this.checks = checks;
        this.registry = registry;
        this.encryptor = encryptor;
        this.clock = clock;
    }

    @Transactional(readOnly = true)
    public DashboardResponse dashboard(UUID ownerId) {
        List<ProjectResponse> list = projects.findAllByOwnerIdOrderByPositionAscCreatedAtAsc(ownerId).stream()
                .map(this::response)
                .toList();
        return new DashboardResponse(list);
    }

    @Transactional
    public ProjectResponse create(UUID ownerId, ProjectRequest request) {
        Schedule schedule = validate(request);
        Map<String, Validation> keys = validateKeys(request, Map.of());
        validateResources(request, Map.of());
        Project project = new Project(ownerId);
        project.setPosition(projects.lastPosition(ownerId) + 1);
        apply(project, request, schedule, keys);
        projects.save(project);
        events.publishEvent(new ProjectChanged(project.getId(), Set.of()));
        return response(project);
    }

    @Transactional
    public ProjectResponse update(UUID ownerId, UUID projectId, ProjectRequest request) {
        Project project = ownedBy(ownerId, projectId);
        Schedule schedule = validate(request);
        Map<String, ProjectProvider> current = project.getProviders().stream()
                .collect(Collectors.toMap(ProjectProvider::getProvider, Function.identity()));
        Map<String, Validation> keys = validateKeys(request, current);
        validateResources(request, current);
        // the products of the providers that leave, so the check cycle forgets them
        List<String> requested = keysOf(request);
        Set<UUID> removed = project.getProviders().stream()
                .filter(p -> !requested.contains(p.getProvider()))
                .flatMap(p -> p.getProducts().stream().map(ProviderProduct::getId))
                .collect(Collectors.toSet());

        apply(project, request, schedule, keys);
        project.setUpdatedAt(Instant.now());
        projects.saveAndFlush(project);
        events.publishEvent(new ProjectChanged(project.getId(), removed));
        return response(project);
    }

    // The report mode is chosen in the notifications modal, apart from the rest of the project
    @Transactional
    public ProjectResponse setReportMode(UUID ownerId, UUID projectId, ReportMode mode) {
        Project project = ownedBy(ownerId, projectId);
        project.setReportMode(mode);
        project.setUpdatedAt(Instant.now());
        projects.saveAndFlush(project);
        events.publishEvent(new ProjectChanged(project.getId(), Set.of()));
        return response(project);
    }

    // The order of the cards after a drag: the list must have each of the user's projects exactly once
    @Transactional
    public void reorder(UUID ownerId, List<UUID> ids) {
        Map<UUID, Project> mine = projects.findAllByOwnerId(ownerId).stream()
                .collect(Collectors.toMap(Project::getId, Function.identity()));
        if (ids.size() != mine.size() || !mine.keySet().equals(new HashSet<>(ids))) {
            throw new RuleViolationException("error.project.order-mismatch");
        }
        for (int i = 0; i < ids.size(); i++) {
            mine.get(ids.get(i)).setPosition(i);
        }
    }

    @Transactional
    public void delete(UUID ownerId, UUID projectId) {
        Project project = ownedBy(ownerId, projectId);
        Set<UUID> products = project.getProviders().stream()
                .flatMap(p -> p.getProducts().stream().map(ProviderProduct::getId))
                .collect(Collectors.toSet());
        projects.delete(project);
        events.publishEvent(new ProjectChanged(projectId, products));
    }

    // Not @Transactional: the checks take up to ~45 s, and a transaction would hold a database connection all that
    // time. The new status is in memory; the screen fetches the dashboard again afterwards.
    public void checkNow(UUID ownerId, UUID projectId) {
        ownedBy(ownerId, projectId);
        switch (checks.checkNow(projectId)) {
            case RAN -> { }
            case NOTHING_TO_CHECK -> throw new RuleViolationException("error.check.nothing-to-check");
            case BUSY -> throw new ConflictException("error.check.busy");
        }
    }

    private Project ownedBy(UUID ownerId, UUID projectId) {
        return projects.findByIdAndOwnerId(projectId, ownerId)
                .orElseThrow(() -> new NotFoundException("error.project.not-found"));
    }

    // Checks the request and returns its schedule, already parsed
    private Schedule validate(ProjectRequest request) {
        validateProviders(keysOf(request));
        return schedule(request.schedule());
    }

    // Every key belongs to a provider Ward has, and none repeats
    private void validateProviders(List<String> keys) {
        Set<String> seen = new HashSet<>();
        for (String key : keys) {
            Provider provider = registry.find(key)
                    .orElseThrow(() -> new RuleViolationException("error.provider.unknown", key));
            if (!seen.add(key)) {
                throw new RuleViolationException("error.provider.duplicate", provider.name());
            }
        }
    }

    private static List<String> keysOf(ProjectRequest request) {
        return request.providers().stream().map(ProviderRequest::provider).toList();
    }

    // The keys sent in the request, checked by their provider. A provider that needs a key must get a valid one,
    // unless it is already connected with one (then null keeps it). Returns the accepted keys' validations, by
    // provider key (only for the keys that were sent).
    private Map<String, Validation> validateKeys(ProjectRequest request, Map<String, ProjectProvider> current) {
        Map<String, Validation> accepted = new HashMap<>();
        for (ProviderRequest r : request.providers()) {
            Provider provider = registry.find(r.provider()).orElseThrow();
            if (!provider.needsCredentials()) {
                continue;
            }
            if (r.credentials() == null || r.credentials().isBlank()) {
                ProjectProvider existing = current.get(r.provider());
                if (existing == null || existing.getCredentials() == null) {
                    throw new RuleViolationException("error.provider.key-needed", provider.name());
                }
                continue;
            }
            Validation validation = provider.validate(r.credentials());
            if (!validation.valid()) {
                var problem = validation.problems().getFirst();
                // the problem is a message key: resolved in the request's language, with its arguments
                throw new RuleViolationException("error.provider.key-problem", provider.name(),
                        new DefaultMessageSourceResolvable(new String[]{problem.code()}, problem.args().toArray(),
                                problem.code()));
            }
            accepted.put(r.provider(), validation);
        }
        return accepted;
    }

    // A provider that chooses resources must have at least one ticked: sent now, or stored from before (null keeps it)
    private void validateResources(ProjectRequest request, Map<String, ProjectProvider> current) {
        for (ProviderRequest r : request.providers()) {
            Provider provider = registry.find(r.provider()).orElseThrow();
            if (!provider.choosesResources()) {
                continue;
            }
            Map<String, List<String>> chosen = r.resources() != null
                    ? ticked(r.resources())
                    : current.containsKey(r.provider()) ? current.get(r.provider()).chosenResources() : null;
            if (chosen == null || chosen.isEmpty()) {
                throw new RuleViolationException("error.provider.choose-resources", provider.name());
            }
        }
    }

    // the ticked resources without blanks and empty products, in the order sent
    private static Map<String, List<String>> ticked(Map<String, List<String>> sent) {
        Map<String, List<String>> ticked = new java.util.LinkedHashMap<>();
        sent.forEach((product, names) -> {
            List<String> kept = names == null ? List.of()
                    : names.stream().filter(n -> n != null && !n.isBlank()).map(String::strip).distinct().toList();
            if (product != null && !product.isBlank() && !kept.isEmpty()) {
                ticked.put(product.strip(), kept);
            }
        });
        return ticked;
    }

    // The resources the stored key reaches now, to tick when editing (only the owner; a provider not connected: 404)
    @Transactional(readOnly = true)
    public Map<String, List<String>> resources(UUID ownerId, UUID projectId, String providerKey) {
        Project project = ownedBy(ownerId, projectId);
        ProjectProvider connection = project.getProviders().stream()
                .filter(p -> p.getProvider().equals(providerKey)).findFirst()
                .orElseThrow(() -> new NotFoundException("error.provider.not-found"));
        Provider provider = registry.find(providerKey).orElseThrow(() -> new NotFoundException("error.provider.not-found"));
        if (!provider.choosesResources() || connection.getCredentials() == null) {
            return Map.of();
        }
        return provider.resources(encryptor.decrypt(connection.getCredentials(), Contexts.providerKey(ownerId, providerKey)));
    }

    private static Schedule schedule(ScheduleRequest request) {
        ZoneId zone;
        try {
            zone = ZoneId.of(request.timeZone().trim());
        } catch (DateTimeException e) {
            throw new RuleViolationException("error.schedule.time-zone");
        }
        if (request.type() == ScheduleType.INTERVAL) {
            if (request.intervalMinutes() == null || !Schedule.INTERVALS.contains(request.intervalMinutes())) {
                throw new RuleViolationException("error.schedule.interval");
            }
            return new Schedule(ScheduleType.INTERVAL, request.intervalMinutes(), List.of(), zone);
        }
        List<String> texts = request.dailyTimes() == null ? List.of() : request.dailyTimes();
        if (texts.isEmpty() || texts.size() > Schedule.MAX_DAILY_TIMES) {
            throw new RuleViolationException("error.schedule.times");
        }
        Set<LocalTime> times = new HashSet<>();
        for (String text : texts) {
            if (text == null || !HH_MM.matcher(text).matches()) {
                throw new RuleViolationException("error.schedule.times");
            }
            LocalTime time;
            try {
                time = LocalTime.parse(text);
            } catch (DateTimeParseException e) {
                throw new RuleViolationException("error.schedule.times");
            }
            if (time.getMinute() % 5 != 0 || !times.add(time)) {
                throw new RuleViolationException("error.schedule.times");
            }
        }
        return new Schedule(ScheduleType.DAILY, null, times.stream().sorted().toList(), zone);
    }

    // Copies the request into the project. The connections of the keys that stay keep their id (and products); the
    // others leave the list and orphanRemoval deletes them, with their products and history.
    private void apply(Project project, ProjectRequest request, Schedule schedule, Map<String, Validation> validated) {
        project.setName(request.name().trim());
        project.setSchedule(schedule);
        project.setDescription(clean(request.description()));

        List<String> keys = keysOf(request);
        Map<String, ProjectProvider> connected = project.getProviders().stream()
                .collect(Collectors.toMap(ProjectProvider::getProvider, Function.identity()));
        project.getProviders().removeIf(p -> !keys.contains(p.getProvider()));
        for (int i = 0; i < keys.size(); i++) {
            ProjectProvider connection = connected.get(keys.get(i));
            if (connection == null) {
                connection = new ProjectProvider(project, keys.get(i));
                project.getProviders().add(connection);
            }
            connection.setPosition(i);
            // a new or replaced key: stored encrypted, with whose it is
            ProviderRequest sent = request.providers().get(i);
            Validation validation = validated.get(sent.provider());
            if (validation != null) {
                connection.setCredentials(encryptor.encrypt(sent.credentials(), Contexts.providerKey(project.getOwnerId(), sent.provider())));
                connection.setAccount(validation.account());
            }
            // the ticked resources: new ones replace the stored choice; none sent keeps it
            if (sent.resources() != null && registry.find(sent.provider()).map(Provider::choosesResources).orElse(false)) {
                connection.chooseResources(ticked(sent.resources()));
            }
        }
        project.getProviders().sort(Comparator.comparingInt(ProjectProvider::getPosition));
    }

    private static String clean(String text) {
        return text == null || text.isBlank() ? null : text.trim();
    }

    // The boxes and rows come from the database; each product's status from the check cycle's memory (StatusLookup)
    private ProjectResponse response(Project project) {
        List<ProviderResponse> providers = project.getProviders().stream()
                .map(p -> new ProviderResponse(p.getId(), p.getProvider(),
                        registry.find(p.getProvider()).map(Provider::name).orElse(p.getProvider()),
                        p.getAccount(), status.unreachable(p.getId()) != null, DetailResponse.of(status.unreachable(p.getId())),
                        status.inspectedAt(p.getId()),
                        p.getProducts().stream().map(this::product).toList(), p.chosenResources()))
                .toList();
        Schedule schedule = project.getSchedule();
        Instant next = providers.isEmpty() ? null : schedule.nextAfter(clock.instant());
        return new ProjectResponse(project.getId(), project.getName(), project.getDescription(), providers,
                ScheduleResponse.of(schedule), project.getReportMode(), status.lastRun(project.getId()), next);
    }

    private ProductResponse product(ProviderProduct product) {
        StatusLookup.Snapshot s = status.product(product.getId());
        return new ProductResponse(product.getId(), product.getProduct(), product.getName(), product.resourceList(),
                s.status(), DetailResponse.of(s.detail()), s.checkedAt(), product.isBackground());
    }
}
