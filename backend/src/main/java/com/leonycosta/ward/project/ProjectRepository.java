package com.leonycosta.ward.project;

import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface ProjectRepository extends JpaRepository<Project, UUID> {

    // a project is only found by its owner: for anyone else it does not exist (404)
    Optional<Project> findByIdAndOwnerId(UUID id, UUID ownerId);

    // the dashboard shows the components of every project: they come along, in a single query
    @EntityGraph(attributePaths = "components")
    List<Project> findAllByOwnerIdOrderByCreatedAt(UUID ownerId);
}
