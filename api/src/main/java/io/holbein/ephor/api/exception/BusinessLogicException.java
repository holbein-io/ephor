package io.holbein.ephor.api.exception;

import java.util.Map;

/**
 * Exception thrown when a business rule or state transition is violated.
 */
public class BusinessLogicException extends ApiException {

    public BusinessLogicException(ProblemType problemType, String detail, Map<String, Object> extensions) {
        super(problemType, detail, extensions);
    }

    public static BusinessLogicException cannotReopenVulnerability(long vulnerabilityId, String reason) {
        return new BusinessLogicException(
                ProblemType.CANNOT_REOPEN_VULNERABILITY,
                String.format("Cannot reopen vulnerability with ID %d: %s", vulnerabilityId, reason),
                Map.of("vulnerabilityId", vulnerabilityId, "reason", reason)
        );
    }
}
