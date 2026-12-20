package io.holbein.ephor.api.export;

import jakarta.annotation.PostConstruct;
import lombok.Getter;
import lombok.Setter;
import lombok.extern.slf4j.Slf4j;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.context.annotation.Configuration;

import java.util.ArrayList;
import java.util.EnumSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

@Slf4j
@Getter
@Setter
@Configuration
@ConfigurationProperties(prefix = "ephor.export")
public class ExportProperties {

    /** Public address of the dashboard, for links from an issue back to Ephor. */
    private String dashboardUrl;

    private Jira jira = new Jira();

    @PostConstruct
    void validate() {
        jira.getTargets().forEach((name, target) -> {
            String path = "ephor.export.jira.targets." + name;
            require(!target.getRecords().isEmpty(), path + ".records");
            require(target.getApiUrl(), path + ".api-url");
            require(target.getProject(), path + ".project");
            require(target.getIssueType(), path + ".issue-type");
            Auth auth = target.getAuth();
            switch (auth.getMode()) {
                case BEARER -> require(auth.getToken(), path + ".auth.token");
                case BASIC -> {
                    require(auth.getUsername(), path + ".auth.username");
                    require(auth.getPassword(), path + ".auth.password");
                }
                case OAUTH2_CLIENT_CREDENTIALS -> {
                    require(auth.getTokenUrl(), path + ".auth.token-url");
                    require(auth.getClientId(), path + ".auth.client-id");
                    require(auth.getClientSecret(), path + ".auth.client-secret");
                }
            }
            log.info("Export target {}: {} to project {} at {}", name, target.getRecords(), target.getProject(),
                    target.getApiUrl());
        });
    }

    private static void require(String value, String property) {
        require(value != null && !value.isBlank(), property);
    }

    private static void require(boolean present, String property) {
        if (!present) {
            throw new IllegalStateException(property + " must be set");
        }
    }

    public List<String> targetsFor(RecordType recordType) {
        return jira.getTargets().entrySet().stream()
                .filter(target -> target.getValue().getRecords().contains(recordType))
                .map(Map.Entry::getKey)
                .toList();
    }

    @Getter
    @Setter
    public static class Jira {
        // Keyed by name, so one target's values can come from several property sources.
        private Map<String, Target> targets = new LinkedHashMap<>();
    }

    @Getter
    @Setter
    public static class Target {
        private Set<RecordType> records = EnumSet.noneOf(RecordType.class);
        /** The REST root: {@code <jira>/rest/api/2}, or the path a gateway serves it under. */
        private String apiUrl;
        /** Where people open an issue, e.g. {@code https://jira.example.com/browse}. */
        private String browseUrl;
        private Auth auth = new Auth();
        private Map<String, String> headers = new LinkedHashMap<>();
        private String project;
        private String issueType;
        private List<String> labels = new ArrayList<>();
        /** Constant values for fields the project requires, in the shape the Jira API takes. */
        private Map<String, Object> fields = new LinkedHashMap<>();
    }

    @Getter
    @Setter
    public static class Auth {
        private Mode mode = Mode.BEARER;
        private String token;
        private String username;
        private String password;
        private String tokenUrl;
        private String clientId;
        private String clientSecret;
        private String scope;
    }

    public enum Mode {
        BEARER,
        BASIC,
        OAUTH2_CLIENT_CREDENTIALS
    }
}
