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

import java.util.UUID;

// A box of the architecture map (e.g. "Pack API" on "Google Cloud Run"). Without a url it is "unmonitored".
@Entity
@Table(name = "component")
@Getter
@Setter
@NoArgsConstructor
public class Component {

    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    private UUID id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "project_id")
    private Project project;

    @Column(nullable = false)
    private String name;

    // free text for the screen only (e.g. "Cloudflare Workers"); it does not change how the component is checked
    @Column(name = "provider_label")
    private String providerLabel;

    private String url;

    // 0, 1, 2...: the order of the boxes and, therefore, of the arrows
    @Column(nullable = false)
    private int position;

    public Component(Project project) {
        this.project = project;
    }
}
