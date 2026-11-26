package com.leonycosta.ward.project;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;

import java.util.List;
import java.util.UUID;

public interface ProjectProviderRepository extends JpaRepository<ProjectProvider, UUID> {

    // the check cycle's cache: every connection, with its project and its products, in one query
    @Query("select distinct c from ProjectProvider c join fetch c.project left join fetch c.products")
    List<ProjectProvider> findAllWithProjectAndProducts();
}
