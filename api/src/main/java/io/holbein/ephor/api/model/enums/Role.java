package io.holbein.ephor.api.model.enums;

import java.util.*;
import java.util.function.Function;
import java.util.stream.Collectors;

public enum Role {
    VIEWER("ephor-viewers", Set.of(
            Permission.VIEW_VULNERABILITIES,
            Permission.VIEW_ESCALATIONS,
            Permission.VIEW_TRIAGE,
            Permission.VIEW_REMEDIATIONS
    )),
    ANALYST("ephor-analysts", Set.of(
            Permission.VIEW_VULNERABILITIES,
            Permission.MANAGE_VULNERABILITIES,
            Permission.VIEW_ESCALATIONS,
            Permission.MANAGE_ESCALATIONS,
            Permission.VIEW_TRIAGE,
            Permission.MANAGE_TRIAGE,
            Permission.VIEW_REMEDIATIONS,
            Permission.MANAGE_REMEDIATIONS
    )),
    LEAD("ephor-leads", Set.of(
            Permission.VIEW_VULNERABILITIES,
            Permission.MANAGE_VULNERABILITIES,
            Permission.VIEW_ESCALATIONS,
            Permission.MANAGE_ESCALATIONS,
            Permission.VIEW_TRIAGE,
            Permission.MANAGE_TRIAGE,
            Permission.VIEW_REMEDIATIONS,
            Permission.MANAGE_REMEDIATIONS,
            Permission.VIEW_ADMIN
    )),
    ADMIN("ephor-admins", Set.of(Permission.values())),
    SCANNER("ephor-scanners", Set.of(Permission.INGEST_SCANS));

    private static final Map<String, Role> GROUP_MAPPING = Arrays.stream(values())
            .collect(Collectors.toUnmodifiableMap(Role::getGroup, Function.identity()));

    private final String group;
    private final Set<Permission> permissions;

    Role(String group, Set<Permission> permissions) {
        this.group = group;
        this.permissions = Collections.unmodifiableSet(permissions);
    }

    public String getGroup() {
        return group;
    }

    public Set<Permission> getPermissions() {
        return permissions;
    }

    public static Set<Permission> resolvePermissions(List<String> userGroups) {
        if (userGroups == null || userGroups.isEmpty()) {
            return Collections.emptySet();
        }
        Set<Permission> resolved = EnumSet.noneOf(Permission.class);
        for (String group : userGroups) {
            Role role = GROUP_MAPPING.get(group);
            if (role != null) {
                resolved.addAll(role.permissions);
            }
        }
        return resolved;
    }
}
