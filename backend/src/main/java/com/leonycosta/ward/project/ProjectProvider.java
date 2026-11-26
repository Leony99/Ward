package com.leonycosta.ward.project;

import jakarta.persistence.CascadeType;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.FetchType;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.OneToMany;
import jakarta.persistence.OrderBy;
import jakarta.persistence.Table;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

// A provider connected to a project: a box on the map (e.g. "Google Cloud" on Pack). Its products are the rows.
@Entity
@Table(name = "project_provider")
@Getter
@Setter
@NoArgsConstructor
public class ProjectProvider {

    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    private UUID id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "project_id", nullable = false, updatable = false)
    private Project project;

    // the provider's key ("google-cloud"); a key with no Provider bean any more still shows, by its key
    @Column(nullable = false, updatable = false)
    private String provider;

    @Column(nullable = false)
    private int position;

    // the key, encrypted (AES-GCM, Encryptor); null for providers that need none
    private byte[] credentials;

    // whose key it is, shown on screen
    private String account;

    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt = Instant.now();

    // orphanRemoval: a product the provider no longer reports is deleted (with its history)
    @OneToMany(mappedBy = "projectProvider", cascade = CascadeType.ALL, orphanRemoval = true)
    @OrderBy("position")
    private List<ProviderProduct> products = new ArrayList<>();

    public ProjectProvider(Project project, String provider) {
        this.project = project;
        this.provider = provider;
    }
}
