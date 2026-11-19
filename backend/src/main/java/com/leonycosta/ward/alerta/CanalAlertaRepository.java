package com.leonycosta.ward.alerta;

import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.UUID;

public interface CanalAlertaRepository extends JpaRepository<CanalAlerta, UUID> {

    List<CanalAlerta> findAllByProjetoId(UUID projetoId);
}
