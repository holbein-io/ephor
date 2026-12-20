package io.holbein.ephor.api.prioritization;

import io.holbein.ephor.api.dto.dashboard.PriorityRuleResponse;
import io.holbein.ephor.api.enrichment.EnrichmentProperties;
import io.holbein.ephor.api.model.enums.SeverityLevel;
import io.holbein.ephor.api.prioritization.PrioritizationProperties.Condition;
import io.holbein.ephor.api.prioritization.PrioritizationProperties.EpssMissing;
import io.holbein.ephor.api.prioritization.PrioritizationProperties.Tier;
import io.holbein.ephor.api.prioritization.PrioritizationProperties.TierRule;
import jakarta.persistence.Query;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;

import java.math.BigDecimal;
import java.util.*;
import java.util.stream.Stream;

/**
 * Compiles the configured tier rules (ADR-008) into a SQL {@code CASE} evaluated per
 * vulnerability inside a {@code GROUP BY v.id} over its instances.
 */
@Slf4j
@Component
public class PriorityTiers {

    private static final double DEFAULT_EPSS_THRESHOLD = 0.10;

    private final Map<String, Object> parameters = new LinkedHashMap<>();
    private final List<PriorityRuleResponse> rules = new ArrayList<>();
    private final EpssMissing epssMissing;
    private final String caseSql;
    private final String instanceCaseSql;

    public PriorityTiers(PrioritizationProperties properties, EnrichmentProperties enrichment) {
        this.epssMissing = properties.getEpssMissing();

        List<TierRule> tiers = properties.getTiers();
        if (tiers.isEmpty()) {
            tiers = defaultRules(enrichment.getEpssThreshold());
        } else if (enrichment.getEpssThreshold() != DEFAULT_EPSS_THRESHOLD) {
            log.warn("ephor.enrichment.epss-threshold is ignored because ephor.prioritization.tiers is set");
        }

        StringBuilder sql = new StringBuilder();
        Tier previous = null;
        for (int i = 0; i < tiers.size(); i++) {
            String path = "ephor.prioritization.tiers[" + i + "]";
            Tier tier = tiers.get(i).getTier();
            if (tier == null) {
                throw invalid(path + ".tier", "must be one of P0, P1, P2");
            }
            if (previous != null && tier.ordinal() <= previous.ordinal()) {
                throw invalid(path + ".tier", "tiers must appear at most once, in order P0, P1, P2");
            }
            previous = tier;

            Fragment when = compile(tiers.get(i).getWhen(), path + ".when");
            sql.append("    WHEN ").append(when.sql()).append(" THEN ").append(tier.ordinal()).append('\n');
            rules.add(new PriorityRuleResponse(tier.name(), when.text()));
        }
        sql.append("    ELSE 3\nEND");
        this.caseSql = """
                CASE
                    WHEN NOT COALESCE(BOOL_OR(vi.status IN ('open', 'triaged')), false) THEN 3
                """ + sql;
        this.instanceCaseSql = "CASE\n" + sql;

        rules.forEach(rule -> log.info("Priority tier {}: deployed AND {}", rule.tier(), rule.condition()));
    }

    public String caseSql() {
        return caseSql;
    }

    /** The tier a vulnerability has while deployed, usable per row without {@code GROUP BY}. */
    public String instanceCaseSql() {
        return instanceCaseSql;
    }

    public void bind(Query query) {
        parameters.forEach(query::setParameter);
    }

    public List<PriorityRuleResponse> rules() {
        return rules;
    }

    private Fragment compile(Condition condition, String path) {
        long set = condition == null ? 0 : Stream.of(
                        condition.getAll(), condition.getAny(), condition.getFixable(), condition.getKev(),
                        condition.getEpssMin(), condition.getEpssPercentileMin(), condition.getSeverityMin(),
                        condition.getCvssMin())
                .filter(Objects::nonNull)
                .count();
        if (set != 1) {
            throw invalid(path, "must set exactly one of all, any, fixable, kev, epss-min, "
                    + "epss-percentile-min, severity-min, cvss-min");
        }

        if (condition.getAll() != null) {
            return combine(condition.getAll(), "AND", path + ".all");
        }
        if (condition.getAny() != null) {
            return combine(condition.getAny(), "OR", path + ".any");
        }
        if (condition.getFixable() != null) {
            return condition.getFixable()
                    ? Fragment.of("v.fixed_version IS NOT NULL", "fixable")
                    : Fragment.of("v.fixed_version IS NULL", "no fix");
        }
        if (condition.getKev() != null) {
            return condition.getKev()
                    ? Fragment.of("v.kev_listed", "KEV")
                    : Fragment.of("NOT v.kev_listed", "not KEV");
        }
        if (condition.getEpssMin() != null) {
            return epss("v.epss_score", "EPSS", condition.getEpssMin(), path + ".epss-min");
        }
        if (condition.getEpssPercentileMin() != null) {
            return epss("v.epss_percentile", "EPSS percentile", condition.getEpssPercentileMin(),
                    path + ".epss-percentile-min");
        }
        if (condition.getSeverityMin() != null) {
            SeverityLevel min = condition.getSeverityMin();
            List<String> atOrAbove = Arrays.stream(SeverityLevel.values())
                    .filter(level -> level.ordinal() <= min.ordinal())
                    .map(Enum::name)
                    .toList();
            return Fragment.of("v.severity IN :" + parameter(atOrAbove), "severity >= " + min);
        }
        double cvss = condition.getCvssMin();
        requireRange(cvss, 10, path + ".cvss-min");
        return Fragment.of("v.cvss_v3_score >= :" + parameter(cvss), "CVSS >= " + format(cvss));
    }

    private Fragment combine(List<Condition> conditions, String operator, String path) {
        if (conditions.isEmpty()) {
            throw invalid(path, "must not be empty");
        }
        List<Fragment> parts = new ArrayList<>();
        for (int i = 0; i < conditions.size(); i++) {
            parts.add(compile(conditions.get(i), path + "[" + i + "]"));
        }
        if (parts.size() == 1) {
            return parts.getFirst();
        }
        return new Fragment(
                "(" + String.join(" " + operator + " ", parts.stream().map(Fragment::sql).toList()) + ")",
                String.join(" " + operator + " ", parts.stream().map(Fragment::nestedText).toList()),
                true);
    }

    private Fragment epss(String column, String label, double min, String path) {
        requireRange(min, 1, path);
        String name = parameter(min);
        String sql = switch (epssMissing) {
            case TREAT_AS_ZERO -> "COALESCE(" + column + ", 0) >= :" + name;
            case IGNORE_CONDITION -> "(" + column + " IS NULL OR " + column + " >= :" + name + ")";
        };
        return Fragment.of(sql, label + " >= " + format(min));
    }

    private String parameter(Object value) {
        String name = "tier_" + parameters.size();
        parameters.put(name, value);
        return name;
    }

    private static void requireRange(double value, double max, String path) {
        if (value < 0 || value > max) {
            throw invalid(path, "must be between 0 and " + format(max));
        }
    }

    private static String format(double value) {
        return BigDecimal.valueOf(value).stripTrailingZeros().toPlainString();
    }

    private static IllegalStateException invalid(String path, String message) {
        return new IllegalStateException(path + " " + message);
    }

    private static List<TierRule> defaultRules(double epssThreshold) {
        Condition exploitable = any(kev(), epssMin(epssThreshold));
        return List.of(
                rule(Tier.P0, all(fixable(), kev())),
                rule(Tier.P1, all(fixable(), exploitable)),
                rule(Tier.P2, exploitable));
    }

    private static TierRule rule(Tier tier, Condition when) {
        TierRule rule = new TierRule();
        rule.setTier(tier);
        rule.setWhen(when);
        return rule;
    }

    private static Condition all(Condition... conditions) {
        Condition condition = new Condition();
        condition.setAll(List.of(conditions));
        return condition;
    }

    private static Condition any(Condition... conditions) {
        Condition condition = new Condition();
        condition.setAny(List.of(conditions));
        return condition;
    }

    private static Condition fixable() {
        Condition condition = new Condition();
        condition.setFixable(true);
        return condition;
    }

    private static Condition kev() {
        Condition condition = new Condition();
        condition.setKev(true);
        return condition;
    }

    private static Condition epssMin(double min) {
        Condition condition = new Condition();
        condition.setEpssMin(min);
        return condition;
    }

    private record Fragment(String sql, String text, boolean composite) {

        static Fragment of(String sql, String text) {
            return new Fragment(sql, text, false);
        }

        String nestedText() {
            return composite ? "(" + text + ")" : text;
        }
    }
}
