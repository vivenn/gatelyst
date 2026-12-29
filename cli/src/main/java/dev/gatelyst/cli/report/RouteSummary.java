package dev.gatelyst.cli.report;

import java.util.List;
import java.util.Map;

/**
 * What happened on one route.
 *
 * @param statuses requests by HTTP status
 * @param failures requests that ended in a status of 500 or above, for each hour of a day or each day of a longer time
 * @param latency counts for a {@link LatencyHistogram}
 */
public record RouteSummary(Map<Integer, Long> statuses, List<Long> failures, List<Long> latency) {

  public long requests() {
    return statuses.values().stream().mapToLong(Long::longValue).sum();
  }

  public long failed() {
    return failures.stream().mapToLong(Long::longValue).sum();
  }
}
