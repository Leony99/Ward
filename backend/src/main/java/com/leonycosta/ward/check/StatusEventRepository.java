package com.leonycosta.ward.check;

import org.springframework.data.jpa.repository.JpaRepository;

import java.util.Optional;
import java.util.UUID;

public interface StatusEventRepository extends JpaRepository<StatusEvent, UUID> {

    // the component's last event for its current url: tells whether an outage was already alerted before Ward restarted
    Optional<StatusEvent> findFirstByComponentIdAndUrlOrderByOccurredAtDesc(UUID componentId, String url);
}
