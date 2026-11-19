package com.leonycosta.ward.verificacao;

import org.springframework.data.jpa.repository.JpaRepository;

import java.util.Optional;
import java.util.UUID;

public interface EventoStatusRepository extends JpaRepository<EventoStatus, UUID> {

    // o último evento da parte no endereço atual: diz se uma queda já tinha sido avisada antes de o Ward religar
    Optional<EventoStatus> findFirstByParteIdAndUrlOrderByOcorridoEmDesc(UUID parteId, String url);
}
