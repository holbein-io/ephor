package io.holbein.ephor.api.entity;

import io.holbein.ephor.api.model.enums.PolicyEffect;
import jakarta.persistence.*;
import lombok.*;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;

import java.time.Instant;
import java.time.LocalDate;
import java.util.Map;

@Entity
@Table(name = "policies")
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class Policy {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(nullable = false)
    private String name;

    @Column(nullable = false, columnDefinition = "TEXT")
    private String reason;

    @Column(nullable = false, length = 50)
    @Enumerated(EnumType.STRING)
    private PolicyEffect effect;

    @Builder.Default
    @Column(nullable = false)
    private boolean enabled = true;

    @JdbcTypeCode(SqlTypes.ARRAY)
    @Column(name = "cve_ids", columnDefinition = "text[]")
    private String[] cveIds;

    @JdbcTypeCode(SqlTypes.ARRAY)
    @Column(name = "package_names", columnDefinition = "text[]")
    private String[] packageNames;

    @JdbcTypeCode(SqlTypes.ARRAY)
    @Column(columnDefinition = "text[]")
    private String[] severities;

    @JdbcTypeCode(SqlTypes.ARRAY)
    @Column(columnDefinition = "text[]")
    private String[] tiers;

    @Column(name = "fix_available")
    private Boolean fixAvailable;

    @JdbcTypeCode(SqlTypes.ARRAY)
    @Column(columnDefinition = "text[]")
    private String[] namespaces;

    @JdbcTypeCode(SqlTypes.JSON)
    @Column(name = "workload_labels", columnDefinition = "jsonb")
    private Map<String, String> workloadLabels;

    @JdbcTypeCode(SqlTypes.ARRAY)
    @Column(columnDefinition = "text[]")
    private String[] images;

    @Column(name = "wake_kev_listed", nullable = false)
    private boolean wakeKevListed;

    @Column(name = "wake_epss_at_least")
    private Double wakeEpssAtLeast;

    @Column(name = "wake_fix_available", nullable = false)
    private boolean wakeFixAvailable;

    @Column(name = "expires_on")
    private LocalDate expiresOn;

    @Column(name = "created_by")
    private String createdBy;

    @Column(name = "created_at", updatable = false)
    private Instant createdAt;

    @Column(name = "updated_at")
    private Instant updatedAt;

    @PrePersist
    protected void onCreate() {
        createdAt = Instant.now();
        updatedAt = createdAt;
    }

    @PreUpdate
    protected void onUpdate() {
        updatedAt = Instant.now();
    }
}
