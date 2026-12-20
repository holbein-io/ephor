package io.holbein.ephor.api.export;

import io.holbein.ephor.api.export.ExportProperties.Auth;
import io.holbein.ephor.api.export.ExportProperties.Target;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.client.ClientHttpRequestFactory;
import org.springframework.http.client.ClientHttpResponse;
import org.springframework.util.LinkedMultiValueMap;
import org.springframework.util.MultiValueMap;
import org.springframework.util.StreamUtils;
import org.springframework.web.client.RestClient;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.time.Instant;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.stream.IntStream;

/** The few calls of the Jira Server REST API v2 an export needs, for one target. */
public class JiraClient {

    private static final String PROPERTY = "ephor";
    private static final int MAX_ERROR_LENGTH = 500;

    private final Target target;
    private final RestClient jira;
    private final RestClient tokens;

    private String accessToken;
    private Instant accessTokenExpires = Instant.MIN;

    public JiraClient(Target target, ClientHttpRequestFactory requestFactory) {
        this.target = target;
        this.tokens = RestClient.builder().requestFactory(requestFactory).build();
        this.jira = RestClient.builder()
                .requestFactory(requestFactory)
                .baseUrl(target.getApiUrl().replaceAll("/+$", ""))
                .defaultHeaders(headers -> target.getHeaders().forEach(headers::set))
                .defaultHeader(HttpHeaders.ACCEPT, MediaType.APPLICATION_JSON_VALUE)
                .requestInterceptor((request, body, execution) -> {
                    authorize(request.getHeaders());
                    return execution.execute(request, body);
                })
                .defaultStatusHandler(status -> status.isError(), (request, response) -> {
                    throw failure(response);
                })
                .build();
    }

    public String create(IssueContent content) {
        Map<String, Object> fields = new LinkedHashMap<>();
        target.getFields().forEach((name, value) -> fields.put(name, withLists(value)));
        fields.put("project", Map.of("key", target.getProject()));
        fields.put("issuetype", Map.of("name", target.getIssueType()));
        fields.put("summary", content.summary());
        fields.put("description", content.description());
        if (!target.getLabels().isEmpty()) {
            fields.put("labels", target.getLabels());
        }
        Map<?, ?> created = jira.post().uri("/issue")
                .contentType(MediaType.APPLICATION_JSON)
                .body(Map.of("fields", fields))
                .retrieve().body(Map.class);
        if (created == null || !(created.get("key") instanceof String key)) {
            throw new JiraException(502, null, "Jira returned no issue key");
        }
        return key;
    }

    /** Lets the Ephor record be found from the issue. */
    public void link(String issueKey, RecordType recordType, long recordId) {
        jira.put().uri("/issue/{key}/properties/{property}", issueKey, PROPERTY)
                .contentType(MediaType.APPLICATION_JSON)
                .body(Map.of("record", recordType.name(), "id", recordId))
                .retrieve().toBodilessEntity();
    }

    public void update(String issueKey, IssueContent content) {
        jira.put().uri("/issue/{key}", issueKey)
                .contentType(MediaType.APPLICATION_JSON)
                .body(Map.of("fields", Map.of("summary", content.summary(), "description", content.description())))
                .retrieve().toBodilessEntity();
    }

    public void comment(String issueKey, String body) {
        jira.post().uri("/issue/{key}/comment", issueKey)
                .contentType(MediaType.APPLICATION_JSON)
                .body(Map.of("body", body))
                .retrieve().toBodilessEntity();
    }

    // Property binding turns a list inside the fields map into a map keyed "0", "1", ...
    private static Object withLists(Object value) {
        if (!(value instanceof Map<?, ?> map)) {
            return value;
        }
        Map<Object, Object> converted = new LinkedHashMap<>();
        map.forEach((key, element) -> converted.put(key, withLists(element)));
        boolean indexed = !map.isEmpty() && IntStream.range(0, map.size())
                .allMatch(index -> map.containsKey(String.valueOf(index)));
        return indexed
                ? IntStream.range(0, map.size()).mapToObj(index -> converted.get(String.valueOf(index))).toList()
                : converted;
    }

    private void authorize(HttpHeaders headers) {
        Auth auth = target.getAuth();
        switch (auth.getMode()) {
            case BEARER -> headers.setBearerAuth(auth.getToken());
            case BASIC -> headers.setBasicAuth(auth.getUsername(), auth.getPassword(), StandardCharsets.UTF_8);
            case OAUTH2_CLIENT_CREDENTIALS -> headers.setBearerAuth(accessToken(auth));
        }
    }

    private synchronized String accessToken(Auth auth) {
        if (Instant.now().isAfter(accessTokenExpires)) {
            MultiValueMap<String, String> form = new LinkedMultiValueMap<>();
            form.add("grant_type", "client_credentials");
            if (auth.getScope() != null) {
                form.add("scope", auth.getScope());
            }
            Map<?, ?> token = tokens.post().uri(auth.getTokenUrl())
                    .headers(headers -> headers.setBasicAuth(auth.getClientId(), auth.getClientSecret(), StandardCharsets.UTF_8))
                    .contentType(MediaType.APPLICATION_FORM_URLENCODED)
                    .body(form)
                    .retrieve().body(Map.class);
            if (token == null || !(token.get("access_token") instanceof String value)) {
                throw new JiraException(502, null, "The token endpoint returned no access token");
            }
            long lifetime = token.get("expires_in") instanceof Number seconds ? seconds.longValue() : 300;
            accessToken = value;
            accessTokenExpires = Instant.now().plusSeconds(Math.max(lifetime - 30, 0));
        }
        return accessToken;
    }

    private JiraException failure(ClientHttpResponse response) throws IOException {
        int status = response.getStatusCode().value();
        if (status == 401) {
            synchronized (this) {
                accessTokenExpires = Instant.MIN;
            }
        }
        String body = StreamUtils.copyToString(response.getBody(), StandardCharsets.UTF_8);
        if (body.length() > MAX_ERROR_LENGTH) {
            body = body.substring(0, MAX_ERROR_LENGTH);
        }
        return new JiraException(status, retryAfter(response.getHeaders()), "Jira answered " + status + ": " + body);
    }

    private static Duration retryAfter(HttpHeaders headers) {
        try {
            String seconds = headers.getFirst(HttpHeaders.RETRY_AFTER);
            return seconds == null ? null : Duration.ofSeconds(Long.parseLong(seconds.trim()));
        } catch (NumberFormatException e) {
            return null;
        }
    }
}
