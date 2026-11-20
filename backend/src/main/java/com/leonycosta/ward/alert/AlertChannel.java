package com.leonycosta.ward.alert;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.util.UUID;

// A project's channel. The target (e-mail or webhook) is stored encrypted; a null e-mail target = the account e-mail.
@Entity
@Table(name = "alert_channel")
@Getter
@Setter
@NoArgsConstructor
public class AlertChannel {

    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    private UUID id;

    @Column(name = "project_id", nullable = false, updatable = false)
    private UUID projectId;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, updatable = false)
    private ChannelType type;

    @Column(nullable = false)
    private boolean active;

    @Column(name = "encrypted_target")
    private byte[] encryptedTarget;

    public AlertChannel(UUID projectId, ChannelType type) {
        this.projectId = projectId;
        this.type = type;
    }
}
