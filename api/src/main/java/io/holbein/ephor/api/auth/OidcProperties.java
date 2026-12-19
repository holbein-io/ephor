package io.holbein.ephor.api.auth;

import io.holbein.ephor.api.model.enums.Role;
import lombok.Getter;
import lombok.Setter;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.context.annotation.Configuration;

import java.util.Arrays;
import java.util.Collection;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;

@Getter
@Setter
@Configuration
@ConfigurationProperties(prefix = "auth.oidc")
public class OidcProperties {

    private String issuerUri;
    // Only needed when the keys are not reachable under the issuer URL, e.g. inside a compose network.
    private String jwkSetUri;
    private String audience;
    private String usernameClaim = "preferred_username";
    private String groupsClaim = "groups";
    // Claim values that grant a role. A role without an entry is granted by its own group name.
    private Map<Role, List<String>> roles = new EnumMap<>(Role.class);

    public List<String> groupsFor(Collection<String> claimValues) {
        return Arrays.stream(Role.values())
                .filter(role -> roles.getOrDefault(role, List.of(role.getGroup())).stream().anyMatch(claimValues::contains))
                .map(Role::getGroup)
                .toList();
    }
}
