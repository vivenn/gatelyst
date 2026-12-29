package dev.gatelyst.cli.report;

import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.TreeMap;
import java.util.TreeSet;
import java.util.stream.Collectors;
import java.util.stream.IntStream;

/**
 * The traffic of one day, hour by hour, or of several days, day by day.
 *
 * @param days how many days it covers
 * @param daysWithData fewer than {@code days} when some have no summary
 * @param columns names of the hours or days
 * @param requestsPerColumn one number for each column
 * @param busiestClients for several days, addresses outside the daily top 100 are missing
 * @param clients for several days, the highest number on one day, because one address can come back every day
 */
public record Traffic(String dates, String zone, int days, int daysWithData, List<String> columns,
    List<Long> requestsPerColumn, Map<String, RouteSummary> routes, Map<String, Long> busiestClients, int clients,
    boolean moreClients, List<SuspiciousActivity> suspicious, boolean moreSuspicious) {

  private static final DateTimeFormatter DAY_NAME = DateTimeFormatter.ofPattern("EEE d MMM", Locale.ENGLISH);

  /** @param summaries the days that have data, at least one */
  public static Traffic of(LocalDate last, int days, Map<LocalDate, DaySummary> summaries) {
    return days == 1 ? ofDay(summaries.get(last)) : ofDays(last.minusDays(days - 1L), last, summaries);
  }

  private static Traffic ofDay(DaySummary day) {
    List<String> hours = IntStream.range(0, day.requestsPerHour().size())
        .mapToObj(hour -> String.format(Locale.ROOT, "%02d:00", hour)).toList();
    return new Traffic(day.day().toString(), day.zone(), 1, 1, hours, day.requestsPerHour(), day.routes(),
        day.busiestClients(), day.clients(), day.moreClients(), day.suspicious(), day.moreSuspicious());
  }

  private static Traffic ofDays(LocalDate first, LocalDate last, Map<LocalDate, DaySummary> summaries) {
    List<LocalDate> dates = first.datesUntil(last.plusDays(1)).toList();
    Collection<DaySummary> days = summaries.values();
    return new Traffic(first + " to " + last,
        days.stream().map(DaySummary::zone).distinct().collect(Collectors.joining(", ")), dates.size(), days.size(),
        dates.stream().map(DAY_NAME::format).toList(),
        dates.stream().map(date -> summaries.containsKey(date) ? summaries.get(date).requests() : 0L).toList(),
        routes(dates, summaries), clients(days), days.stream().mapToInt(DaySummary::clients).max().orElse(0),
        days.stream().anyMatch(DaySummary::moreClients),
        days.stream().flatMap(day -> day.suspicious().stream()).sorted(SuspiciousActivity.MOST_IMPORTANT_FIRST).toList(),
        days.stream().anyMatch(DaySummary::moreSuspicious));
  }

  private static Map<String, RouteSummary> routes(List<LocalDate> dates, Map<LocalDate, DaySummary> summaries) {
    Map<String, RouteSummary> routes = new TreeMap<>();
    for (String route : new TreeSet<>(summaries.values().stream().flatMap(day -> day.routes().keySet().stream()).toList())) {
      Map<Integer, Long> statuses = new TreeMap<>();
      List<Long> failures = new ArrayList<>();
      LatencyHistogram latency = new LatencyHistogram();
      for (LocalDate date : dates) {
        RouteSummary day = summaries.containsKey(date) ? summaries.get(date).routes().get(route) : null;
        failures.add(day == null ? 0L : day.failed());
        if (day != null) {
          day.statuses().forEach((status, requests) -> statuses.merge(status, requests, Long::sum));
          latency.add(day.latency());
        }
      }
      routes.put(route, new RouteSummary(statuses, failures, latency.counts()));
    }
    return routes;
  }

  private static Map<String, Long> clients(Collection<DaySummary> days) {
    Map<String, Long> requests = new TreeMap<>();
    days.forEach(day -> day.busiestClients().forEach((client, count) -> requests.merge(client, count, Long::sum)));
    return requests;
  }

  public long requests() {
    return requestsPerColumn.stream().mapToLong(Long::longValue).sum();
  }

  /** Failed requests, one number for each column. */
  List<Long> failures() {
    return IntStream.range(0, columns.size())
        .mapToObj(column -> routes.values().stream().mapToLong(route -> route.failures().get(column)).sum())
        .toList();
  }

  public long failed() {
    return routes.values().stream().mapToLong(RouteSummary::failed).sum();
  }
}
