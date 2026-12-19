package io.holbein.ephor.api.unit;

import io.holbein.ephor.api.auth.OidcProperties;
import org.junit.jupiter.api.Test;
import org.springframework.boot.context.properties.bind.Binder;
import org.springframework.boot.context.properties.source.ConfigurationPropertySources;
import org.springframework.boot.context.properties.source.MapConfigurationPropertySource;
import org.springframework.core.env.SystemEnvironmentPropertySource;

import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;

class OidcPropertiesTest {

    @Test
    void groupsFor_withoutMapping_usesGroupNames() {
        OidcProperties properties = new OidcProperties();

        assertThat(properties.groupsFor(List.of("ephor-admins", "unrelated"))).containsExactly("ephor-admins");
    }

    @Test
    void groupsFor_withMapping_replacesTheGroupNameOfThatRoleOnly() {
        OidcProperties properties = bind(Map.of(
                "auth.oidc.roles.admin", "Ephor.Admins,00000000-0000-0000-0000-000000000001",
                "auth.oidc.roles.scanner", "Ephor.Scanners"));

        assertThat(properties.groupsFor(List.of("Ephor.Admins"))).containsExactly("ephor-admins");
        assertThat(properties.groupsFor(List.of("00000000-0000-0000-0000-000000000001"))).containsExactly("ephor-admins");
        assertThat(properties.groupsFor(List.of("Ephor.Scanners"))).containsExactly("ephor-scanners");
        assertThat(properties.groupsFor(List.of("ephor-admins"))).isEmpty();
        assertThat(properties.groupsFor(List.of("ephor-viewers"))).containsExactly("ephor-viewers");
    }

    // The claim setting must not share the env prefix of the roles map (AUTH_OIDC_ROLES_).
    @Test
    void bindsFromEnvironmentVariables() {
        var environment = new SystemEnvironmentPropertySource("systemEnvironment", Map.of(
                "AUTH_OIDC_GROUPS_CLAIM", "roles",
                "AUTH_OIDC_ROLES_ADMIN", "Ephor.Admins"));

        OidcProperties properties = new Binder(ConfigurationPropertySources.from(environment))
                .bind("auth.oidc", OidcProperties.class).get();

        assertThat(properties.getGroupsClaim()).isEqualTo("roles");
        assertThat(properties.groupsFor(List.of("Ephor.Admins"))).containsExactly("ephor-admins");
    }

    private static OidcProperties bind(Map<String, String> values) {
        return new Binder(new MapConfigurationPropertySource(values)).bind("auth.oidc", OidcProperties.class).get();
    }
}
