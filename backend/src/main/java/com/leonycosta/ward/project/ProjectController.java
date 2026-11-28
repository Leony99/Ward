package com.leonycosta.ward.project;

import com.leonycosta.ward.auth.CurrentUser;
import com.leonycosta.ward.project.dto.DashboardResponse;
import com.leonycosta.ward.project.dto.OrderRequest;
import com.leonycosta.ward.project.dto.ProjectRequest;
import com.leonycosta.ward.project.dto.ProjectResponse;
import com.leonycosta.ward.project.dto.ReportModeRequest;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

import com.leonycosta.ward.config.RateLimiter;

import java.util.UUID;

@RestController
@RequestMapping("/api/projects")
public class ProjectController {

    private final ProjectService service;
    private final RateLimiter limits;

    public ProjectController(ProjectService service, RateLimiter limits) {
        this.service = service;
        this.limits = limits;
    }

    @GetMapping
    public DashboardResponse dashboard(Authentication auth) {
        return service.dashboard(CurrentUser.id(auth));
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    public ProjectResponse create(Authentication auth, @Valid @RequestBody ProjectRequest request) {
        return service.create(CurrentUser.id(auth), request);
    }

    // the order of the cards, after a drag (a fixed path wins over /{id})
    @PutMapping("/order")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void reorder(Authentication auth, @Valid @RequestBody OrderRequest request) {
        service.reorder(CurrentUser.id(auth), request.ids());
    }

    @PutMapping("/{id}")
    public ProjectResponse update(Authentication auth, @PathVariable UUID id, @Valid @RequestBody ProjectRequest request) {
        return service.update(CurrentUser.id(auth), id, request);
    }

    @PutMapping("/{id}/report-mode")
    public ProjectResponse reportMode(Authentication auth, @PathVariable UUID id,
                                      @Valid @RequestBody ReportModeRequest request) {
        return service.setReportMode(CurrentUser.id(auth), id, request.reportMode());
    }

    // "Check now": runs the project's checks right away (with the usual retry) and answers when they are done
    @PostMapping("/{id}/check")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void checkNow(Authentication auth, @PathVariable UUID id) {
        limits.check(CurrentUser.id(auth), RateLimiter.Action.CHECK_NOW);
        service.checkNow(CurrentUser.id(auth), id);
    }

    // The resources the project's stored key reaches, to tick when editing (providers that choose resources)
    @GetMapping("/{id}/providers/{provider}/resources")
    public java.util.Map<String, java.util.List<String>> resources(Authentication auth, @PathVariable UUID id,
                                                                  @PathVariable String provider) {
        limits.check(CurrentUser.id(auth), RateLimiter.Action.LIST_RESOURCES);
        return service.resources(CurrentUser.id(auth), id, provider);
    }

    @DeleteMapping("/{id}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void delete(Authentication auth, @PathVariable UUID id) {
        service.delete(CurrentUser.id(auth), id);
    }
}
