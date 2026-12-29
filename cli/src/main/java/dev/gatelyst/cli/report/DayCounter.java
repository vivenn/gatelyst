package dev.gatelyst.cli.report;

import java.time.LocalDate;
import java.time.ZoneId;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;

/** Adds up the requests of one day. */
final class DayCounter {

  private static final int HOURS = 24;
  private static final int CLIENTS_IN_MEMORY = 50_000;
  private static final int CLIENTS_IN_SUMMARY = 100;

  private final long[] requestsPerHour = new long[HOURS];
  private final Map<String, RouteCounter> routes = new TreeMap<>();
  private final ClientCounter clients = new ClientCounter(CLIENTS_IN_MEMORY);
  private final SuspicionCounter suspicions = new SuspicionCounter();

  void add(AccessLogEntry entry, int hour) {
    suspicions.add(entry, hour);
    requestsPerHour[hour]++;
    clients.add(entry.client());
    routes.computeIfAbsent(entry.route(), route -> new RouteCounter()).add(entry, hour);
  }

  DaySummary summary(LocalDate day, ZoneId zone) {
    Map<String, RouteSummary> summaries = new TreeMap<>();
    routes.forEach((route, counter) -> summaries.put(route, counter.summary()));
    return new DaySummary(day, zone.getId(), list(requestsPerHour), summaries, clients.busiest(CLIENTS_IN_SUMMARY),
        clients.size(), clients.forgotSome(), suspicions.activities(day),
        suspicions.leftSomeOut(day));
  }

  private static List<Long> list(long[] numbers) {
    return Arrays.stream(numbers).boxed().toList();
  }

  private static final class RouteCounter {

    private final Map<Integer, Long> statuses = new TreeMap<>();
    private final long[] failedPerHour = new long[HOURS];
    private final LatencyHistogram latency = new LatencyHistogram();

    void add(AccessLogEntry entry, int hour) {
      statuses.merge(entry.status(), 1L, Long::sum);
      latency.add(entry.milliseconds());
      if (entry.status() >= 500) {
        failedPerHour[hour]++;
      }
    }

    RouteSummary summary() {
      return new RouteSummary(statuses, list(failedPerHour), latency.counts());
    }
  }
}
