package com.leonycosta.ward.alert;

import com.leonycosta.ward.alert.dto.ChannelRequest;
import com.leonycosta.ward.alert.dto.ChannelResponse;
import com.leonycosta.ward.auth.CurrentUser;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

import com.leonycosta.ward.config.RateLimiter;

import java.util.List;
import java.util.UUID;

@RestController
@RequestMapping("/api/projects/{projectId}/channels")
public class ChannelController {

    private final ChannelService service;
    private final RateLimiter limits;

    public ChannelController(ChannelService service, RateLimiter limits) {
        this.service = service;
        this.limits = limits;
    }

    @GetMapping
    public List<ChannelResponse> list(Authentication auth, @PathVariable UUID projectId) {
        return service.list(CurrentUser.id(auth), projectId);
    }

    @PutMapping
    public List<ChannelResponse> save(Authentication auth, @PathVariable UUID projectId,
                                      @RequestBody List<@Valid ChannelRequest> channels) {
        return service.save(CurrentUser.id(auth), projectId, channels);
    }

    @PostMapping("/{type}/test")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void test(Authentication auth, @PathVariable UUID projectId, @PathVariable ChannelType type) {
        limits.check(CurrentUser.id(auth), RateLimiter.Action.SEND_TEST);
        service.sendTest(CurrentUser.id(auth), projectId, type);
    }
}
