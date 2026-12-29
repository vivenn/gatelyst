package dev.gatelyst.cli.report;

import java.util.Comparator;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.Map;

/**
 * Counts requests by client address without running out of memory, even when an attack comes from millions of
 * addresses. When there are too many, it forgets the quietest ones, so the busiest stay right or very close to it.
 */
final class ClientCounter {

  private final int limit;
  private final Map<String, Long> requests = new HashMap<>();
  private boolean forgotSome;

  /** @param limit how many addresses to keep. For a short time, it holds twice as many */
  ClientCounter(int limit) {
    this.limit = limit;
  }

  void add(String client) {
    requests.merge(client, 1L, Long::sum);
    if (requests.size() >= 2 * limit) {
      Map<String, Long> busiest = busiest(limit);
      requests.clear();
      requests.putAll(busiest);
      forgotSome = true;
    }
  }

  Map<String, Long> busiest(int count) {
    Map<String, Long> busiest = new LinkedHashMap<>();
    requests.entrySet().stream()
        .sorted(Map.Entry.<String, Long>comparingByValue(Comparator.reverseOrder()).thenComparing(Map.Entry.comparingByKey()))
        .limit(count)
        .forEach(entry -> busiest.put(entry.getKey(), entry.getValue()));
    return busiest;
  }

  /** With {@link #forgotSome()}, there were more. */
  int size() {
    return requests.size();
  }

  boolean forgotSome() {
    return forgotSome;
  }
}
