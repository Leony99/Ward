package com.leonycosta.ward.projeto;

import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface ProjetoRepository extends JpaRepository<Projeto, UUID> {

    // o projeto só é encontrado pelo dono: para os outros, é como se não existisse (404)
    Optional<Projeto> findByIdAndUsuarioId(UUID id, UUID usuarioId);

    // o painel mostra as partes de todos os projetos: vêm junto, numa consulta só
    @EntityGraph(attributePaths = "partes")
    List<Projeto> findAllByUsuarioIdOrderByCriadoEm(UUID usuarioId);
}
