package com.leonycosta.ward.check;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import lombok.Getter;
import lombok.NoArgsConstructor;

import java.time.Instant;
import java.util.UUID;

// A status change of a component (down or recovered). Only changes are recorded: that is what lets Ward's database
// sleep between one outage and the next.
@Entity
@Table(name = "status_event")
@Getter
@NoArgsConstructor
public class StatusEvent {

    private static final int MAX_ERROR = 300;

    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    private UUID id;

    @Column(name = "component_id", nullable = false)
    private UUID componentId;

    // the checked url: after a restart, Ward only considers the events of the component's current url
    @Column(nullable = false)
    private String url;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false)
    private ComponentStatus status;

    // DOWN: when the outage started (the first failure). UP: when it answered.
    @Column(name = "occurred_at", nullable = false)
    private Instant occurredAt;

    @Column(name = "http_status")
    private Integer httpStatus;

    private String error;

    @Column(name = "latency_ms")
    private Long latencyMs;

    public StatusEvent(UUID componentId, String url, ComponentStatus status, Instant occurredAt, Integer httpStatus,
                       String error, Long latencyMs) {
        this.componentId = componentId;
        this.url = url;
        this.status = status;
        this.occurredAt = occurredAt;
        this.httpStatus = httpStatus;
        this.error = error == null || error.length() <= MAX_ERROR ? error : error.substring(0, MAX_ERROR);
        this.latencyMs = latencyMs;
    }
}
