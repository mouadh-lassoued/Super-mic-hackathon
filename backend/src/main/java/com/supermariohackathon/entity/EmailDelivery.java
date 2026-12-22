package com.supermariohackathon.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Id;
import jakarta.persistence.PrePersist;
import jakarta.persistence.PreUpdate;
import jakarta.persistence.Table;
import java.time.Instant;
import java.util.UUID;

@Entity
@Table(name = "email_deliveries")
public class EmailDelivery {

    @Id
    private UUID id;

    @Column(name = "team_id", nullable = false)
    private UUID teamId;

    @Column(name = "team_member_id", nullable = false)
    private UUID teamMemberId;

    @Column(name = "recipient_email", nullable = false, length = 320)
    private String recipientEmail;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 40)
    private EmailDeliveryPurpose purpose;

    @Column(name = "code_generation", nullable = false)
    private int codeGeneration;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 20)
    private EmailDeliveryStatus status;

    @Column(name = "attempt_count", nullable = false)
    private int attemptCount;

    @Column(name = "next_attempt_at", nullable = false)
    private Instant nextAttemptAt;

    @Column(name = "last_attempt_at")
    private Instant lastAttemptAt;

    @Column(name = "sent_at")
    private Instant sentAt;

    @Column(name = "provider_message_id", length = 255)
    private String providerMessageId;

    @Column(name = "last_error")
    private String lastError;

    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;

    @Column(name = "updated_at", nullable = false)
    private Instant updatedAt;

    protected EmailDelivery() {
    }

    public EmailDelivery(UUID teamId, UUID teamMemberId, String recipientEmail, int codeGeneration) {
        this.id = UUID.randomUUID();
        this.teamId = teamId;
        this.teamMemberId = teamMemberId;
        this.recipientEmail = recipientEmail;
        this.purpose = EmailDeliveryPurpose.TEAM_CODE;
        this.codeGeneration = codeGeneration;
        this.status = EmailDeliveryStatus.PENDING;
        this.attemptCount = 0;
        this.nextAttemptAt = Instant.now();
    }

    @PrePersist
    void onCreate() {
        Instant now = Instant.now();
        createdAt = now;
        updatedAt = now;
    }

    @PreUpdate
    void onUpdate() {
        updatedAt = Instant.now();
    }

    public UUID getId() {
        return id;
    }

    public UUID getTeamId() {
        return teamId;
    }

    public UUID getTeamMemberId() {
        return teamMemberId;
    }

    public String getRecipientEmail() {
        return recipientEmail;
    }

    public EmailDeliveryPurpose getPurpose() {
        return purpose;
    }

    public int getCodeGeneration() {
        return codeGeneration;
    }

    public EmailDeliveryStatus getStatus() {
        return status;
    }

    public int getAttemptCount() {
        return attemptCount;
    }

    public Instant getNextAttemptAt() {
        return nextAttemptAt;
    }

    public Instant getLastAttemptAt() {
        return lastAttemptAt;
    }

    public Instant getSentAt() {
        return sentAt;
    }

    public String getProviderMessageId() {
        return providerMessageId;
    }

    public String getLastError() {
        return lastError;
    }

    public void markSent(String providerMessageId, Instant now) {
        this.status = EmailDeliveryStatus.SENT;
        this.attemptCount++;
        this.lastAttemptAt = now;
        this.sentAt = now;
        this.nextAttemptAt = now;
        this.providerMessageId = providerMessageId;
        this.lastError = null;
    }

    public void markRetry(Instant now, Instant nextAttemptAt, String error) {
        this.status = EmailDeliveryStatus.PENDING;
        this.attemptCount++;
        this.lastAttemptAt = now;
        this.nextAttemptAt = nextAttemptAt;
        this.lastError = error;
    }

    public void markFailed(Instant now, String error) {
        this.status = EmailDeliveryStatus.FAILED;
        this.attemptCount++;
        this.lastAttemptAt = now;
        this.nextAttemptAt = now;
        this.lastError = error;
    }

    public void requeue(Instant now) {
        this.status = EmailDeliveryStatus.PENDING;
        this.attemptCount = 0;
        this.nextAttemptAt = now;
        this.lastError = null;
    }
}

