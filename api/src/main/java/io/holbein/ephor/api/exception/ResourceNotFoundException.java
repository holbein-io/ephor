package io.holbein.ephor.api.exception;

import java.util.Map;

/**
 * Exception thrown when a requested resource is not found.
 */
public class ResourceNotFoundException extends ApiException {

    public ResourceNotFoundException(ProblemType problemType, String detail) {
        super(problemType, detail);
    }

    public ResourceNotFoundException(ProblemType problemType, String detail, Map<String, Object> extensions) {
        super(problemType, detail, extensions);
    }

    // Convenience factory methods for common resource types

    public static ResourceNotFoundException vulnerability(long id) {
        return new ResourceNotFoundException(
                ProblemType.VULNERABILITY_NOT_FOUND,
                String.format("Vulnerability with ID %d was not found", id),
                Map.of("vulnerabilityId", id)
        );
    }

    public static ResourceNotFoundException comment(long id) {
        return new ResourceNotFoundException(
                ProblemType.COMMENT_NOT_FOUND,
                String.format("Comment with ID %d was not found", id),
                Map.of("commentId", id)
        );
    }

    public static ResourceNotFoundException comment(long commentId, long vulnerabilityId) {
        return new ResourceNotFoundException(
                ProblemType.COMMENT_NOT_FOUND,
                String.format("Comment with ID %d was not found for vulnerability %d", commentId, vulnerabilityId),
                Map.of("commentId", commentId, "vulnerabilityId", vulnerabilityId)
        );
    }

    public static ResourceNotFoundException policy(long id) {
        return new ResourceNotFoundException(
                ProblemType.POLICY_NOT_FOUND,
                String.format("Policy with ID %d was not found", id),
                Map.of("policyId", id)
        );
    }
}
