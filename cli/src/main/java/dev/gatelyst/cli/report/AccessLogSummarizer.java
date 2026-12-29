package dev.gatelyst.cli.report;

import java.io.BufferedReader;
import java.io.IOException;
import java.time.LocalDate;
import java.time.ZoneId;
import java.time.ZonedDateTime;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.TreeMap;

/** Boils access logs down to one summary for each day. It reads line by line, so the size of the log does not matter. */
public final class AccessLogSummarizer {

  private final ZoneId zone;
  private final Map<LocalDate, DayCounter> days = new TreeMap<>();
  private long damagedLines;

  public AccessLogSummarizer(ZoneId zone) {
    this.zone = zone;
  }

  public void read(BufferedReader log) throws IOException {
    for (String line = log.readLine(); line != null; line = log.readLine()) {
      add(line);
    }
  }

  public void add(String line) {
    if (AccessLogEntry.isRequest(line)) {
      count(AccessLogEntry.parse(line));
    }
  }

  private void count(Optional<AccessLogEntry> request) {
    if (request.isEmpty()) {
      damagedLines++;
      return;
    }
    AccessLogEntry entry = request.get();
    ZonedDateTime time = entry.time().atZone(zone);
    days.computeIfAbsent(time.toLocalDate(), day -> new DayCounter()).add(entry, time.getHour());
  }

  public List<DaySummary> summaries() {
    return days.entrySet().stream().map(day -> day.getValue().summary(day.getKey(), zone)).toList();
  }

  public long damagedLines() {
    return damagedLines;
  }
}
