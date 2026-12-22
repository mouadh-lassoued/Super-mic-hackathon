package com.supermariohackathon.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.PrePersist;
import jakarta.persistence.PreUpdate;
import jakarta.persistence.Table;
import java.time.Instant;
import java.util.UUID;

@Entity
@Table(name = "teams")
public class Team {

    @Id
    private UUID id;

    @Column(nullable = false, length = 120)
    private String name;

    @Column(name = "verification_code_hash", nullable = false, length = 64, unique = true)
    private String verificationCodeHash;

    @Column(name = "verification_code_ciphertext")
    private byte[] verificationCodeCiphertext;

    @Column(name = "verification_code_generation", nullable = false)
    private int verificationCodeGeneration;

    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;

    @Column(name = "updated_at", nullable = false)
    private Instant updatedAt;

    protected Team() {
    }

    public Team(String name, String verificationCodeHash, byte[] verificationCodeCiphertext) {
        this.id = UUID.randomUUID();
        this.name = name;
        this.verificationCodeHash = verificationCodeHash;
        this.verificationCodeCiphertext = verificationCodeCiphertext;
        this.verificationCodeGeneration = 1;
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

    public String getName() {
        return name;
    }

    public String getVerificationCodeHash() {
        return verificationCodeHash;
    }

    public byte[] getVerificationCodeCiphertext() {
        return verificationCodeCiphertext;
    }

    public int getVerificationCodeGeneration() {
        return verificationCodeGeneration;
    }

    public void clearVerificationCodeCiphertext() {
        this.verificationCodeCiphertext = null;
    }

    public void regenerateVerificationCode(String hash, byte[] ciphertext, int generation) {
        this.verificationCodeHash = hash;
        this.verificationCodeCiphertext = ciphertext;
        this.verificationCodeGeneration = generation;
    }

    public void rename(String name) {
        this.name = name;
    }

    public Instant getCreatedAt() {
        return createdAt;
    }

    public Instant getUpdatedAt() {
        return updatedAt;
    }
}
