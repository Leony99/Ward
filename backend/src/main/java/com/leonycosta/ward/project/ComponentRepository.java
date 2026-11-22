package com.leonycosta.ward.project;

import com.leonycosta.ward.check.MonitoredComponent;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;

import java.util.List;
import java.util.UUID;

public interface ComponentRepository extends JpaRepository<Component, UUID> {

    // Every component with a url, from every project, in box order: what the ticks go through
    @Query("""
            select new com.leonycosta.ward.check.MonitoredComponent(c.id, c.name, c.url, p.id, p.name, p.ownerId)
            from Component c join c.project p
            where c.url is not null
            order by c.position
            """)
    List<MonitoredComponent> monitoredComponents();
}
