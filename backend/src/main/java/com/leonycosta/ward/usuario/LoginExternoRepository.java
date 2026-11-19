package com.leonycosta.ward.usuario;

import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.Optional;
import java.util.UUID;

public interface LoginExternoRepository extends JpaRepository<LoginExterno, UUID> {

    // já traz o usuário junto, porque quem procura um login sempre precisa dele
    @EntityGraph(attributePaths = "usuario")
    Optional<LoginExterno> findByProvedorAndIdExterno(Provedor provedor, String idExterno);
}
