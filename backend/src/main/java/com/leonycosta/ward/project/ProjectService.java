package com.leonycosta.ward.project;

import com.leonycosta.ward.check.BlockedAddressException;
import com.leonycosta.ward.check.SsrfGuard;
import com.leonycosta.ward.check.StatusLookup;
import com.leonycosta.ward.config.NotFoundException;
import com.leonycosta.ward.config.RuleViolationException;
import com.leonycosta.ward.project.dto.ComponentRequest;
import com.leonycosta.ward.project.dto.ComponentResponse;
import com.leonycosta.ward.project.dto.DashboardResponse;
import com.leonycosta.ward.project.dto.ProjectRequest;
import com.leonycosta.ward.project.dto.ProjectResponse;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.net.URI;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;
import java.util.function.Function;
import java.util.stream.Collectors;

// Project rules:
//   - each user only sees and changes their own projects (another person's project answers 404);
//   - up to ward.components.max components per project (projects themselves have no limit);
//   - every url goes through the SsrfGuard before it is saved;
//   - updating replaces the list of components: the ones sent with an id stay (same id), the ones without an id are
//     new, the ones not sent are deleted.
// After every change, publishes ProjectChanged so the check cycle updates itself.
@Service
public class ProjectService {

    private final ProjectRepository projects;
    private final SsrfGuard ssrfGuard;
    private final ApplicationEventPublisher events;
    private final StatusLookup status;
    private final int maxComponents;

    public ProjectService(ProjectRepository projects, SsrfGuard ssrfGuard, ApplicationEventPublisher events,
                          StatusLookup status, @Value("${ward.components.max}") int maxComponents) {
        this.projects = projects;
        this.ssrfGuard = ssrfGuard;
        this.events = events;
        this.status = status;
        this.maxComponents = maxComponents;
    }

    @Transactional(readOnly = true)
    public DashboardResponse dashboard(UUID ownerId) {
        List<ProjectResponse> list = projects.findAllByOwnerIdOrderByCreatedAt(ownerId).stream()
                .map(this::response)
                .toList();
        return new DashboardResponse(status.lastCheckAt(), list);
    }

    @Transactional
    public ProjectResponse create(UUID ownerId, ProjectRequest request) {
        validate(request);
        Project project = new Project(ownerId);
        apply(project, request);
        projects.save(project);
        events.publishEvent(new ProjectChanged(project.getId(), Set.of(), Set.of()));
        return response(project);
    }

    @Transactional
    public ProjectResponse update(UUID ownerId, UUID projectId, ProjectRequest request) {
        Project project = ownedBy(ownerId, projectId);
        validate(request);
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

        apply(project, request);
        project.setUpdatedAt(Instant.now());
        projects.saveAndFlush(project);

        Set<UUID> withNewUrl = project.getComponents().stream()
                .filter(c -> urlsBefore.containsKey(c.getId()) && !Objects.equals(urlsBefore.get(c.getId()), c.getUrl()))
                .map(Component::getId)
                .collect(Collectors.toSet());
        events.publishEvent(new ProjectChanged(project.getId(), removed, withNewUrl));
        return response(project);
    }

    @Transactional
    public void delete(UUID ownerId, UUID projectId) {
        Project project = ownedBy(ownerId, projectId);
        Set<UUID> components = project.getComponents().stream().map(Component::getId).collect(Collectors.toSet());
        projects.delete(project);
        events.publishEvent(new ProjectChanged(projectId, components, Set.of()));
    }

    private Project ownedBy(UUID ownerId, UUID projectId) {
        return projects.findByIdAndOwnerId(projectId, ownerId)
                .orElseThrow(() -> new NotFoundException("error.project.not-found"));
    }

    private void validate(ProjectRequest request) {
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
    }

    // Copies the request into the project, in list order. Components that were not sent leave the list and
    // orphanRemoval deletes them from the database.
    private static void apply(Project project, ProjectRequest request) {
        project.setName(request.name().trim());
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
        return new ProjectResponse(project.getId(), project.getName(), project.getDescription(), components);
    }
}
