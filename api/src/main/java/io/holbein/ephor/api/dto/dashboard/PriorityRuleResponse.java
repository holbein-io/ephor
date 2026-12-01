package io.holbein.ephor.api.dto.dashboard;

public record PriorityRuleResponse(
        String tier,
        String condition
) {}
