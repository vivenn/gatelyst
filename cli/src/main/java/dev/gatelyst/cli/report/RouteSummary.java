package dev.gatelyst.cli.report;

import java.util.List;
import java.util.Map;

/**
 * What happened on one route in one day.
 *
 * @param statuses requests by HTTP status
 * @param failedPerHour requests that ended in a status of 500 or above, for each hour of the day
 * @param latency counts for a {@link LatencyHistogram}
 */
public record RouteSummary(Map<Integer, Long> statuses, List<Long> failedPerHour, List<Long> latency) {

  public long requests() {
    return statuses.values().stream().mapToLong(Long::longValue).sum();
  }

  public long failed() {
    return failedPerHour.stream().mapToLong(Long::longValue).sum();
  }
}
