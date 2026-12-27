package io.holbein.ephor.api.exception;

import lombok.Getter;

import java.util.List;

/**
 * Exception thrown when request validation fails.
 * Contains a list of field-level errors.
 */
@Getter
public class ValidationException extends ApiException {

    private final List<ProblemDetail.FieldError> fieldErrors;

    public ValidationException(String detail, List<ProblemDetail.FieldError> fieldErrors) {
        super(ProblemType.VALIDATION_ERROR, detail);
        this.fieldErrors = fieldErrors;
    }

    // Convenience factory methods

    public static ValidationException singleField(String field, String message) {
        return new ValidationException(
                String.format("Validation failed for field '%s'", field),
                List.of(ProblemDetail.FieldError.builder()
                        .field(field)
                        .message(message)
                        .build())
        );
    }

    public static ValidationException singleField(String field, String message, Object rejectedValue) {
        return new ValidationException(
                String.format("Validation failed for field '%s'", field),
                List.of(ProblemDetail.FieldError.builder()
                        .field(field)
                        .message(message)
                        .rejectedValue(rejectedValue)
                        .build())
        );
    }
}
