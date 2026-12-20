package io.holbein.ephor.api.export;

import java.time.Duration;

public class JiraException extends RuntimeException {

    private final int status;
    private final Duration retryAfter;

    public JiraException(int status, Duration retryAfter, String message) {
        super(message);
        this.status = status;
        this.retryAfter = retryAfter;
    }

    public boolean quotaExceeded() {
        return status == 429;
    }

    /** A request Jira will refuse again until the configuration or the issue changes. */
    public boolean permanent() {
        return status >= 400 && status < 500 && status != 401 && status != 408 && status != 429;
    }

    public Duration retryAfter() {
        return retryAfter;
    }
}
