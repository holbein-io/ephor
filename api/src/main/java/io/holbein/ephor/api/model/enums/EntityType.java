package io.holbein.ephor.api.model.enums;

public enum EntityType {
    VULNERABILITY,
    // Escalations were removed in 1.0; the audit log and old comments still name them.
    ESCALATION,
    REMEDIATION,
    TRIAGE_SESSION,
    POLICY
}
