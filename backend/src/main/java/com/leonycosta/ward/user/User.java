package com.leonycosta.ward.user;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.time.Instant;
import java.util.UUID;

// A Ward user. There is no password: people sign in with GitHub or Google (see ExternalLogin).
// The table is "users" because "user" is a reserved word in PostgreSQL.
@Entity
@Table(name = "users")
@Getter
@Setter
@NoArgsConstructor
public class User {

    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    private UUID id;

    // always lower-case: it is what links the GitHub sign-in to the Google one
    @Column(nullable = false, unique = true)
    private String email;

    private String name;

    @Column(name = "avatar_url")
    private String avatarUrl;

    // the language chosen on the screen ("en" or "pt-BR"); null = not chosen yet (the browser decides)
    private String locale;

    @Column(name = "created_at", nullable = false)
    private Instant createdAt = Instant.now();

    public User(String email, String name, String avatarUrl) {
        this.email = email;
        this.name = name;
        this.avatarUrl = avatarUrl;
    }
}
