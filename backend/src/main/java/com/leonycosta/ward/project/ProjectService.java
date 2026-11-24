package com.leonycosta.ward.project;

import com.leonycosta.ward.check.BlockedAddressException;
import com.leonycosta.ward.check.CheckService;
import com.leonycosta.ward.check.SsrfGuard;
import com.leonycosta.ward.check.StatusLookup;
import com.leonycosta.ward.config.ConflictException;
import com.leonycosta.ward.config.NotFoundException;
import com.leonycosta.ward.config.RuleViolationException;
import com.leonycosta.ward.project.dto.ComponentRequest;
import com.leonycosta.ward.project.dto.ComponentResponse;
import com.leonycosta.ward.project.dto.DashboardResponse;
import com.leonycosta.ward.project.dto.ProjectRequest;
import com.leonycosta.ward.project.dto.ProjectResponse;
import com.leonycosta.ward.project.dto.ScheduleRequest;
import com.leonycosta.ward.project.dto.ScheduleResponse;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.net.URI;
import java.time.Clock;
import java.time.DateTimeException;
import java.time.Instant;
import java.time.LocalTime;
import java.time.ZoneId;
import java.time.format.DateTimeParseException;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;
import java.util.function.Function;
import java.util.regex.Pattern;
import java.util.stream.Collectors;

// Project rules:
//   - each user only sees and changes their own projects (another person's project answers 404);
//   - up to ward.components.max components per project (projects themselves have no limit);
//   - every url goes through the SsrfGuard before it is saved;
//   - the schedule: an interval from Schedule.INTERVALS, or 1 to 6 different daily times in steps of 5 minutes
//     (the tick comes every 5 minutes), and a known time zone;
//   - updating replaces the list of components: the ones sent with an id stay (same id), the ones without an id are
//     new, the ones not sent are deleted.
// The order of the cards (reorder) does not touch the checks, so it publishes nothing.
// After every change, publishes ProjectChanged so the check cycle updates itself.
// "Check now" runs the project right away, through CheckService.
@Service
public class ProjectService {

    private final ProjectRepository projects;
    private final SsrfGuard ssrfGuard;
    private final ApplicationEventPublisher events;
    private final StatusLookup status;
    private final CheckService checks;
    private final Clock clock;
    private final int maxComponents;

    private static final Pattern HH_MM = Pattern.compile("\\d{2}:\\d{2}");

    public ProjectService(ProjectRepository projects, SsrfGuard ssrfGuard, ApplicationEventPublisher events,
                          StatusLookup status, CheckService checks, Clock clock,
                          @Value("${ward.components.max}") int maxComponents) {
        this.projects = projects;
        this.ssrfGuard = ssrfGuard;
        this.events = events;
        this.status = status;
        this.checks = checks;
        this.clock = clock;
        this.maxComponents = maxComponents;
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
        Project project = new Project(ownerId);
        project.setPosition(projects.lastPosition(ownerId) + 1);
        apply(project, request, schedule);
        projects.save(project);
        events.publishEvent(new ProjectChanged(project.getId(), Set.of(), Set.of()));
        return response(project);
    }

    @Transactional
    public ProjectResponse update(UUID ownerId, UUID projectId, ProjectRequest request) {
        Project project = ownedBy(ownerId, projectId);
        Schedule schedule = validate(request);
        Map<UUID, Component> existing = project.getComponents().stream()
                .collect(Collectors.toMap(Component::getId, Function.identity()));
        Map<UUID, String> urlsBefore = project.getComponents().stream()
                .filter(c -> c.getUrl() != null)
                .collect(Collectors.toMap(Component::getId, Component::getUrl));

        for (ComponentRequest c : request.components()) {
            if (c.id() != null && !existing.containsKey(c.id())) {
                throw new RuleViolationException("error.component.not-in-project", c.name());
            }
        }
        Set<UUID> kept = request.components().stream().map(ComponentRequest::id).filter(Objects::nonNull)
                .collect(Collectors.toSet());
        Set<UUID> removed = new HashSet<>(existing.keySet());
        removed.removeAll(kept);

        apply(project, request, schedule);
        project.setUpdatedAt(Instant.now());
        projects.saveAndFlush(project);

        Set<UUID> withNewUrl = project.getComponents().stream()
                .filter(c -> urlsBefore.containsKey(c.getId()) && !Objects.equals(urlsBefore.get(c.getId()), c.getUrl()))
                .map(Component::getId)
                .collect(Collectors.toSet());
        events.publishEvent(new ProjectChanged(project.getId(), removed, withNewUrl));
        return response(project);
    }

    // The report mode is chosen in the notifications modal, apart from the rest of the project
    @Transactional
    public ProjectResponse setReportMode(UUID ownerId, UUID projectId, ReportMode mode) {
        Project project = ownedBy(ownerId, projectId);
        project.setReportMode(mode);
        project.setUpdatedAt(Instant.now());
        projects.saveAndFlush(project);
        events.publishEvent(new ProjectChanged(project.getId(), Set.of(), Set.of()));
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
        Set<UUID> components = project.getComponents().stream().map(Component::getId).collect(Collectors.toSet());
        projects.delete(project);
        events.publishEvent(new ProjectChanged(projectId, components, Set.of()));
    }

    // Not @Transactional: the checks take up to ~15 s, and a transaction would hold a database connection all that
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
        if (request.components().size() > maxComponents) {
            throw new RuleViolationException("error.components.too-many", String.valueOf(maxComponents));
        }
        for (ComponentRequest c : request.components()) {
            String url = clean(c.url());
            if (url == null) {
                continue;
            }
            try {
                ssrfGuard.check(URI.create(url));
            } catch (BlockedAddressException | IllegalArgumentException e) {
                throw new RuleViolationException("error.component.blocked-url", c.name());
            }
        }
        return schedule(request.schedule());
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

    // Copies the request into the project, in list order. Components that were not sent leave the list and
    // orphanRemoval deletes them from the database.
    private static void apply(Project project, ProjectRequest request, Schedule schedule) {
        project.setName(request.name().trim());
        project.setSchedule(schedule);
        project.setDescription(clean(request.description()));

        Map<UUID, Component> existing = project.getComponents().stream()
                .collect(Collectors.toMap(Component::getId, Function.identity()));
        List<Component> newList = new ArrayList<>();
        for (int i = 0; i < request.components().size(); i++) {
            ComponentRequest c = request.components().get(i);
            Component component = c.id() != null ? existing.get(c.id()) : new Component(project);
            component.setName(c.name().trim());
            component.setProviderLabel(clean(c.providerLabel()));
            component.setUrl(clean(c.url()));
            component.setPosition(i);
            newList.add(component);
        }
        project.getComponents().removeIf(component -> !newList.contains(component));
        newList.stream().filter(component -> !project.getComponents().contains(component)).forEach(project.getComponents()::add);
        project.getComponents().sort(Comparator.comparingInt(Component::getPosition));
    }

    private static String clean(String text) {
        return text == null || text.isBlank() ? null : text.trim();
    }

    // Each component's status comes from the check cycle's memory (StatusLookup), not from the database
    private ProjectResponse response(Project project) {
        List<ComponentResponse> components = project.getComponents().stream()
                .sorted(Comparator.comparingInt(Component::getPosition))
                .map(c -> {
                    StatusLookup.Snapshot s = status.of(c.getId(), c.getUrl());
                    return new ComponentResponse(c.getId(), c.getName(), c.getProviderLabel(), c.getUrl(), c.getPosition(),
                            s.status(), s.httpStatus(), s.latencyMs(), s.error(), s.checkedAt());
                })
                .toList();
        Schedule schedule = project.getSchedule();
        boolean somethingToCheck = project.getComponents().stream().anyMatch(c -> c.getUrl() != null);
        Instant next = somethingToCheck ? schedule.nextAfter(clock.instant()) : null;
        return new ProjectResponse(project.getId(), project.getName(), project.getDescription(), components,
                ScheduleResponse.of(schedule), project.getReportMode(), status.lastRun(project.getId()), next);
    }
}
