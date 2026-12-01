package io.holbein.ephor.api.prioritization;

import io.holbein.ephor.api.model.enums.SeverityLevel;
import lombok.Getter;
import lombok.Setter;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.context.annotation.Configuration;

import java.util.ArrayList;
import java.util.List;

@Getter
@Setter
@Configuration
@ConfigurationProperties(prefix = "ephor.prioritization")
public class PrioritizationProperties {

    private EpssMissing epssMissing = EpssMissing.TREAT_AS_ZERO;

    // Empty means the ADR-004 defaults (see PriorityTiers).
    private List<TierRule> tiers = new ArrayList<>();

    public enum EpssMissing {
        TREAT_AS_ZERO,
        IGNORE_CONDITION
    }

    public enum Tier {
        P0,
        P1,
        P2
    }

    @Getter
    @Setter
    public static class TierRule {
        private Tier tier;
        private Condition when;
    }

    // Exactly one field is set per node; PriorityTiers rejects anything else at startup.
    @Getter
    @Setter
    public static class Condition {
        private List<Condition> all;
        private List<Condition> any;
        private Boolean fixable;
        private Boolean kev;
        private Double epssMin;
        private Double epssPercentileMin;
        private SeverityLevel severityMin;
        private Double cvssMin;
    }
}
