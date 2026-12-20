package io.holbein.ephor.api.repositories;

import io.holbein.ephor.api.dto.policy.PolicyResponse;

import java.util.List;
import java.util.Map;

public interface PolicyRepositoryCustom {

    /** Reopens instances whose policy no longer covers them; {@code namespace} null means all. */
    int reopenUncovered(String namespace);

    /** Decides open instances by the oldest policy that covers them; {@code namespace} null means all. */
    int applyToOpen(String namespace);

    int reopenDecidedBy(long policyId);

    /**
     * After a mass change the planner still has the statistics from before it, and the next
     * evaluation takes tens of seconds instead of milliseconds.
     */
    void refreshStatistics();

    PolicyResponse.Preview coverageOfOpen(long policyId);

    Map<Long, Long> decidedInstanceCounts();

    List<PolicyResponse.Decision> decisions(long policyId, int limit);
}
