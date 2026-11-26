package com.leonycosta.ward.check;

import org.springframework.data.jpa.repository.JpaRepository;

import java.util.Optional;
import java.util.UUID;

public interface StatusEventRepository extends JpaRepository<StatusEvent, UUID> {

    // the product's last event: tells whether an outage was already reported before Ward restarted
    Optional<StatusEvent> findFirstByProductIdOrderByOccurredAtDesc(UUID productId);
}
