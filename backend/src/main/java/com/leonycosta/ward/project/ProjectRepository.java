package com.leonycosta.ward.project;

import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface ProjectRepository extends JpaRepository<Project, UUID> {

    // a project is only found by its owner: for anyone else it does not exist (404)
    Optional<Project> findByIdAndOwnerId(UUID id, UUID ownerId);

    // the dashboard shows the connected providers of every project: they come along in the same query
    // in the order of the cards (chosen by dragging); same position = the older one first
    @EntityGraph(attributePaths = "providers")
    List<Project> findAllByOwnerIdOrderByPositionAscCreatedAtAsc(UUID ownerId);

    List<Project> findAllByOwnerId(UUID ownerId);

    // the last card's position, or -1 without projects: a new project goes after it
    @Query("select coalesce(max(p.position), -1) from Project p where p.ownerId = :ownerId")
    int lastPosition(UUID ownerId);
}
