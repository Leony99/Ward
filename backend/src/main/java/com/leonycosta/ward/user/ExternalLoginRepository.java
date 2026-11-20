package com.leonycosta.ward.user;

import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.Optional;
import java.util.UUID;

public interface ExternalLoginRepository extends JpaRepository<ExternalLogin, UUID> {

    // fetches the user along with it, because whoever looks up a login always needs the user
    @EntityGraph(attributePaths = "user")
    Optional<ExternalLogin> findByProviderAndExternalId(Provider provider, String externalId);
}
