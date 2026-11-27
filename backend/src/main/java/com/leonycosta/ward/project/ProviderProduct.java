package com.leonycosta.ward.project;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.FetchType;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.time.Instant;
import java.util.Arrays;
import java.util.List;
import java.util.UUID;

// A product found in a connected provider: a row in its box (e.g. "Google Cloud Run"). Its status lives in memory
// (CurrentState); here are only what it is and the names of its resources.
@Entity
@Table(name = "provider_product")
@Getter
@Setter
@NoArgsConstructor
public class ProviderProduct {

    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    private UUID id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "project_provider_id", nullable = false, updatable = false)
    private ProjectProvider projectProvider;

    // a stable key chosen by the provider ("cloud-run")
    @Column(nullable = false, updatable = false)
    private String product;

    // shown as is ("Google Cloud Run")
    @Column(nullable = false)
    private String name;

    // the names of its resources, one per line ("" = none)
    @Column(nullable = false)
    private String resources = "";

    @Column(nullable = false)
    private int position;

    // the app does not depend on it (never red); see ProductReport.background
    @Column(nullable = false)
    private boolean background;

    @Column(name = "discovered_at", nullable = false, updatable = false)
    private Instant discoveredAt = Instant.now();

    public ProviderProduct(ProjectProvider projectProvider, String product) {
        this.projectProvider = projectProvider;
        this.product = product;
    }

    public List<String> resourceList() {
        return resources.isBlank() ? List.of() : Arrays.stream(resources.split("\n")).toList();
    }
}
