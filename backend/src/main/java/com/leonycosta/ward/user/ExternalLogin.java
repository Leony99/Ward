package com.leonycosta.ward.user;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.FetchType;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;
import lombok.Getter;
import lombok.NoArgsConstructor;

import java.util.UUID;

// One way a user signs in: (GITHUB, the person's GitHub id) or (GOOGLE, the person's Google id).
// The external id never changes, even if the person changes their e-mail or name at the provider.
@Entity
@Table(name = "external_login")
@Getter
@NoArgsConstructor
public class ExternalLogin {

    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    private UUID id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "user_id")
    private User user;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false)
    private Provider provider;

    @Column(name = "external_id", nullable = false)
    private String externalId;

    public ExternalLogin(User user, Provider provider, String externalId) {
        this.user = user;
        this.provider = provider;
        this.externalId = externalId;
    }
}
