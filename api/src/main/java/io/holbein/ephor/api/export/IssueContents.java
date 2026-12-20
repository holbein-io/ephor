package io.holbein.ephor.api.export;

import io.holbein.ephor.api.entity.Policy;
import io.holbein.ephor.api.entity.Remediation;
import io.holbein.ephor.api.entity.TriageDecision;
import io.holbein.ephor.api.entity.Vulnerability;
import io.holbein.ephor.api.repositories.PolicyRepository;
import io.holbein.ephor.api.repositories.RemediationRepository;
import io.holbein.ephor.api.repositories.TriageDecisionRepository;
import io.holbein.ephor.api.repositories.VulnerabilityRepository;
import jakarta.persistence.EntityManager;
import jakarta.persistence.PersistenceContext;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Map;
import java.util.Optional;

/** Builds summary and description of an issue from the record as it is now, in Jira wiki markup. */
@Component
@RequiredArgsConstructor
public class IssueContents {

    private static final int MAX_WORKLOADS = 50;

    private final ExportProperties properties;
    private final VulnerabilityRepository vulnerabilityRepository;
    private final TriageDecisionRepository triageDecisionRepository;
    private final RemediationRepository remediationRepository;
    private final PolicyRepository policyRepository;

    @PersistenceContext
    private EntityManager entityManager;

    /** Empty when the record no longer exists. */
    @Transactional(readOnly = true)
    public Optional<IssueContent> of(RecordType recordType, long recordId) {
        return switch (recordType) {
            case TRIAGE_DECISIONS -> vulnerabilityRepository.findById(recordId).map(this::decisions);
            case POLICIES -> policyRepository.findById(recordId).map(this::policy);
            case REMEDIATIONS -> remediationRepository.findById(recordId).map(this::remediation);
        };
    }

    private IssueContent decisions(Vulnerability vulnerability) {
        List<TriageDecision> decisions =
                triageDecisionRepository.findByVulnerabilityIdOrderByCreatedAtAsc(vulnerability.getId());
        StringBuilder text = finding(vulnerability);
        if (!decisions.isEmpty()) {
            TriageDecision latest = decisions.getLast();
            row(text, "Decision", latest.getDecision() + " by " + latest.getDecidedBy() + " on " + day(latest.getCreatedAt()));
        }
        link(text, "/vulnerabilities/" + vulnerability.getId());

        text.append("\nh3. Decisions\n");
        decisions.forEach(decision -> text.append("* ").append(day(decision.getCreatedAt())).append(": ")
                .append(decision.getDecision()).append(" by ").append(escape(decision.getDecidedBy()))
                .append(decision.getNotes() == null ? "" : ". " + escape(decision.getNotes())).append('\n'));

        List<Remediation> remediations =
                remediationRepository.findAllByVulnerabilityIdOrderByCreatedAtDesc(vulnerability.getId());
        if (!remediations.isEmpty()) {
            text.append("\nh3. Remediation\n");
            remediations.forEach(remediation -> text.append("* ").append(status(remediation)).append('\n'));
        }
        workloads(text, vulnerability.getId());
        return new IssueContent(summary(vulnerability), text.toString());
    }

    private IssueContent remediation(Remediation remediation) {
        Vulnerability vulnerability = remediation.getVulnerability();
        StringBuilder text = finding(vulnerability);
        row(text, "Remediation", status(remediation));
        TriageDecision decision = remediation.getTriageDecision();
        if (decision != null) {
            row(text, "Decided by", decision.getDecidedBy() + " on " + day(decision.getCreatedAt()));
        }
        row(text, "Notes", remediation.getNotes());
        link(text, "/vulnerabilities/" + vulnerability.getId());
        workloads(text, vulnerability.getId());
        return new IssueContent("Remediate " + summary(vulnerability), text.toString());
    }

    private IssueContent policy(Policy policy) {
        StringBuilder text = new StringBuilder();
        row(text, "Effect", policy.getEffect().name());
        row(text, "Reason", policy.getReason());
        row(text, "Enabled", policy.isEnabled() ? "yes" : "no");
        row(text, "CVE IDs", join(policy.getCveIds()));
        row(text, "Packages", join(policy.getPackageNames()));
        row(text, "Severities", join(policy.getSeverities()));
        row(text, "Priority tiers", join(policy.getTiers()));
        row(text, "Fix available", policy.getFixAvailable() == null ? null : policy.getFixAvailable() ? "yes" : "no");
        row(text, "Namespaces", join(policy.getNamespaces()));
        row(text, "Images", join(policy.getImages()));
        row(text, "Workload labels", policy.getWorkloadLabels() == null ? null : labels(policy.getWorkloadLabels()));
        row(text, "Ends when KEV-listed", policy.isWakeKevListed() ? "yes" : null);
        row(text, "Ends when EPSS is at least", policy.getWakeEpssAtLeast() == null ? null : policy.getWakeEpssAtLeast().toString());
        row(text, "Ends when a fix exists", policy.isWakeFixAvailable() ? "yes" : null);
        row(text, "Expires on", policy.getExpiresOn() == null ? null : policy.getExpiresOn().toString());
        row(text, "Created by", policy.getCreatedBy());
        link(text, "/policies");
        return new IssueContent("Policy: " + policy.getName() + " (" + policy.getEffect() + ")", text.toString());
    }

    private static String summary(Vulnerability vulnerability) {
        return "%s in %s %s (%s)".formatted(vulnerability.getCveId(), vulnerability.getPackageName(),
                vulnerability.getPackageVersion(), vulnerability.getSeverity());
    }

    private static StringBuilder finding(Vulnerability vulnerability) {
        StringBuilder text = new StringBuilder();
        row(text, "CVE", vulnerability.getCveId());
        row(text, "Package", vulnerability.getPackageName() + " " + vulnerability.getPackageVersion());
        row(text, "Severity", vulnerability.getSeverity().name());
        row(text, "Fixed in", vulnerability.getFixedVersion() == null ? "no fix known" : vulnerability.getFixedVersion());
        row(text, "KEV-listed", vulnerability.isKevListed() ? "yes" : "no");
        row(text, "EPSS", vulnerability.getEpssScore() == null ? null : vulnerability.getEpssScore().toString());
        row(text, "Title", vulnerability.getTitle());
        row(text, "Advisory", vulnerability.getPrimaryUrl());
        return text;
    }

    private static String status(Remediation remediation) {
        return switch (remediation.getStatus()) {
            case open -> "open since " + day(remediation.getCreatedAt());
            case verified -> "verified gone by scan on " + day(remediation.getClosedAt());
            case closed -> "closed by a later decision on " + day(remediation.getClosedAt());
        };
    }

    @SuppressWarnings("unchecked")
    private void workloads(StringBuilder text, long vulnerabilityId) {
        List<Object[]> rows = entityManager.createNativeQuery("""
                        SELECT w.namespace, w.name, c.name AS container, c.image_name, vi.status
                        FROM vulnerability_instances vi
                        JOIN containers c ON c.id = vi.container_id
                        JOIN workloads w ON w.id = c.workload_id
                        WHERE vi.vulnerability_id = :vulnerabilityId
                        ORDER BY w.namespace, w.name, c.name
                        """)
                .setParameter("vulnerabilityId", vulnerabilityId)
                .getResultList();
        text.append("\nh3. Workloads (").append(rows.size()).append(")\n");
        rows.stream().limit(MAX_WORKLOADS).forEach(row -> text.append("* ")
                .append(escape(row[0] + "/" + row[1])).append(", container ").append(escape((String) row[2]))
                .append(" (").append(escape((String) row[3])).append("): ").append(row[4]).append('\n'));
        if (rows.size() > MAX_WORKLOADS) {
            text.append("* and ").append(rows.size() - MAX_WORKLOADS).append(" more\n");
        }
    }

    private void link(StringBuilder text, String path) {
        if (properties.getDashboardUrl() != null) {
            row(text, "Ephor", properties.getDashboardUrl().replaceAll("/+$", "") + path);
        }
    }

    private static void row(StringBuilder text, String label, String value) {
        if (value != null && !value.isBlank()) {
            text.append("||").append(label).append('|').append(escape(value).replace('\n', ' ')).append("|\n");
        }
    }

    private static String join(String[] values) {
        return values == null ? null : String.join(", ", values);
    }

    private static String labels(Map<String, String> labels) {
        return labels.entrySet().stream().map(label -> label.getKey() + "=" + label.getValue())
                .sorted().reduce((a, b) -> a + ", " + b).orElse(null);
    }

    private static String day(Instant instant) {
        return instant == null ? "?" : LocalDate.ofInstant(instant, ZoneOffset.UTC).toString();
    }

    // Keeps user text from being read as a table cell, a macro or a link.
    private static String escape(String value) {
        return value == null ? "" : value.replaceAll("([|{\\[])", "\\\\$1");
    }
}
