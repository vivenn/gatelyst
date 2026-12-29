package dev.gatelyst.cli.report;

import java.time.LocalDate;
import java.util.List;
import java.util.Map;

/**
 * One day of traffic, small enough to keep for months.
 *
 * @param zone the time zone that decides when the day starts
 * @param requestsPerHour one number for each hour of the day
 * @param busiestClients requests by address, busiest first
 * @param clients how many addresses were seen
 * @param moreClients true when there were too many addresses to count them all
 * @param suspicious at most 100, the most important ones first
 * @param moreSuspicious true when there was more than that
 */
public record DaySummary(LocalDate day, String zone, List<Long> requestsPerHour, Map<String, RouteSummary> routes,
    Map<String, Long> busiestClients, int clients, boolean moreClients,
    List<SuspiciousActivity> suspicious, boolean moreSuspicious) {

  public long requests() {
    return requestsPerHour.stream().mapToLong(Long::longValue).sum();
  }
}
