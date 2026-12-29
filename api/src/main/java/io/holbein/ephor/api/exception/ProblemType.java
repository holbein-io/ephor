package io.holbein.ephor.api.exception;

import org.springframework.http.HttpStatus;

/**
 * RFC 7807 Problem Types for the Ephor API.
 * Each type represents a specific error condition with a unique URI, title, and default HTTP status.
 *
 * @see <a href="https://datatracker.ietf.org/doc/html/rfc7807">RFC 7807 - Problem Details for HTTP APIs</a>
 */
public enum ProblemType {

    // Resource Not Found (404)
    VULNERABILITY_NOT_FOUND("/problems/vulnerability-not-found", "Vulnerability Not Found", HttpStatus.NOT_FOUND),
    COMMENT_NOT_FOUND("/problems/comment-not-found", "Comment Not Found", HttpStatus.NOT_FOUND),
    POLICY_NOT_FOUND("/problems/policy-not-found", "Policy Not Found", HttpStatus.NOT_FOUND),
    RESOURCE_NOT_FOUND("/problems/resource-not-found", "Resource Not Found", HttpStatus.NOT_FOUND),

    // Validation Errors (400)
    VALIDATION_ERROR("/problems/validation-error", "Validation Error", HttpStatus.BAD_REQUEST),
    MISSING_REQUIRED_FIELD("/problems/missing-required-field", "Missing Required Field", HttpStatus.BAD_REQUEST),
    INVALID_FORMAT("/problems/invalid-format", "Invalid Format", HttpStatus.BAD_REQUEST),

    // Payload Too Large (413)
    PAYLOAD_TOO_LARGE("/problems/payload-too-large", "Payload Too Large", HttpStatus.CONTENT_TOO_LARGE),

    // Business Logic Errors (422)
    CANNOT_REOPEN_VULNERABILITY("/problems/cannot-reopen-vulnerability", "Cannot Reopen Vulnerability", HttpStatus.UNPROCESSABLE_ENTITY),

    // Authentication & Authorization (401/403)
    UNAUTHORIZED("/problems/unauthorized", "Unauthorized", HttpStatus.UNAUTHORIZED),
    FORBIDDEN("/problems/forbidden", "Forbidden", HttpStatus.FORBIDDEN),

    // Server Errors (5xx)
    INTERNAL_ERROR("/problems/internal-error", "Internal Server Error", HttpStatus.INTERNAL_SERVER_ERROR);

    private final String type;
    private final String title;
    private final HttpStatus status;

    ProblemType(String type, String title, HttpStatus status) {
        this.type = type;
        this.title = title;
        this.status = status;
    }

    public String getType() {
        return type;
    }

    public String getTitle() {
        return title;
    }

    public HttpStatus getStatus() {
        return status;
    }

    public int getStatusCode() {
        return status.value();
    }
}
