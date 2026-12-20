package io.holbein.ephor.api.entity;

import io.holbein.ephor.api.model.enums.RemediationStatus;
import jakarta.persistence.*;
import lombok.*;

import java.time.Instant;

@Entity
@Table(name = "remediations", indexes = {
    @Index(name = "idx_remediations_vuln", columnList = "vulnerability_id"),
    @Index(name = "idx_remediations_status", columnList = "status"),
    @Index(name = "idx_remediations_triage_decision", columnList = "triage_decision_id")
})
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class Remediation {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "vulnerability_id", nullable = false)
    private Vulnerability vulnerability;

    @OneToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "triage_decision_id")
    private TriageDecision triageDecision;

    @Builder.Default
    @Column(length = 50)
    @Enumerated(EnumType.STRING)
    private RemediationStatus status = RemediationStatus.open;

    @Column(name = "closed_at")
    private Instant closedAt;

    @Column(columnDefinition = "TEXT")
    private String notes;

    @Column(name = "created_at")
    private Instant createdAt;

    @Column(name = "updated_at")
    private Instant updatedAt;

    @PrePersist
    protected void onCreate() {
        createdAt = Instant.now();
        updatedAt = Instant.now();
    }

    @PreUpdate
    protected void onUpdate() {
        updatedAt = Instant.now();
    }

    public void end(RemediationStatus status) {
        this.status = status;
        this.closedAt = Instant.now();
    }
}
