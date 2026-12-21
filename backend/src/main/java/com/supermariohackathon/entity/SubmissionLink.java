package com.supermariohackathon.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Id;
import jakarta.persistence.PrePersist;
import jakarta.persistence.Table;
import java.time.Instant;
import java.util.UUID;

@Entity
@Table(name = "submission_links")
public class SubmissionLink {

    @Id
    private UUID id;

    @Column(name = "submission_id", nullable = false)
    private UUID submissionId;

    @Enumerated(EnumType.STRING)
    @Column(name = "link_type", nullable = false, length = 40)
    private LinkType linkType;

    @Enumerated(EnumType.STRING)
    @Column(name = "implementation_kind", length = 20)
    private ImplementationKind implementationKind;

    @Column(nullable = false, columnDefinition = "text")
    private String url;

    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;

    protected SubmissionLink() {
    }

    public SubmissionLink(UUID submissionId, LinkType linkType, ImplementationKind implementationKind, String url) {
        this.id = UUID.randomUUID();
        this.submissionId = submissionId;
        this.linkType = linkType;
        this.implementationKind = implementationKind;
        this.url = url;
    }

    @PrePersist
    void onCreate() {
        createdAt = Instant.now();
    }

    public UUID getId() {
        return id;
    }

    public UUID getSubmissionId() {
        return submissionId;
    }

    public LinkType getLinkType() {
        return linkType;
    }

    public ImplementationKind getImplementationKind() {
        return implementationKind;
    }

    public String getUrl() {
        return url;
    }

    public Instant getCreatedAt() {
        return createdAt;
    }
}
