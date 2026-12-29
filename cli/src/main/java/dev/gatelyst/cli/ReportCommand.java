package dev.gatelyst.cli;

import dev.gatelyst.cli.report.AccessLogSummarizer;
import dev.gatelyst.cli.report.DaySummary;
import dev.gatelyst.cli.report.HtmlReport;
import dev.gatelyst.cli.report.SummaryFolder;
import dev.gatelyst.cli.report.Traffic;
import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.io.PrintStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.InvalidPathException;
import java.nio.file.NoSuchFileException;
import java.nio.file.Path;
import java.time.DateTimeException;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;

/** Adds access logs to a folder of daily summaries and writes a report about one day, a week or a month as a web page. */
final class ReportCommand {

  static final int OK = 0;
  static final int FAILED = 2;
  private static final String DAY = "--day=";
  private static final String ZONE = "--zone=";
  private static final String PERIOD = "--period=";
  private static final Map<String, Integer> PERIODS = Map.of("day", 1, "week", 7, "month", 30);

  private final InputStream in;
  private final PrintStream out;
  private final PrintStream err;

  ReportCommand(InputStream in, PrintStream out, PrintStream err) {
    this.in = in;
    this.out = out;
    this.err = err;
  }

  int run(String... args) {
    try {
      report(Options.parse(args));
      return OK;
    } catch (UsageException e) {
      err.println(ReportWriter.printable(e.getMessage()));
      err.println(Arguments.USAGE);
    } catch (NoSuchFileException e) {
      err.println("There is no file " + ReportWriter.printable(e.getFile()));
    } catch (IOException | InvalidPathException e) {
      err.println("No report: " + ReportWriter.printable(e.toString()));
    }
    return FAILED;
  }

  private void report(Options options) throws IOException {
    SummaryFolder folder = new SummaryFolder(Path.of(options.folder()));
    if (!options.logs().isEmpty()) {
      addLogs(options, folder);
    }
    LocalDate day = options.day() != null ? options.day()
        : folder.newestDay().orElseThrow(() -> new UsageException("There is no traffic in this folder yet. Which log?"));
    int days = PERIODS.get(options.period());
    Traffic traffic = traffic(folder, day, days)
        .orElseThrow(() -> new UsageException("There is no traffic for the " + options.period() + " up to " + day));
    Optional<Traffic> before = traffic(folder, day.minusDays(days), days);
    String name = days == 1 ? day.toString() : options.period() + "-" + day;
    Path report = folder.saveReport(name, new HtmlReport().render(traffic, before));
    out.println("Report: " + ReportWriter.printable(report.toString()));
  }

  private static Optional<Traffic> traffic(SummaryFolder folder, LocalDate last, int days) throws IOException {
    Map<LocalDate, DaySummary> summaries = folder.read(last, days);
    return summaries.isEmpty() ? Optional.empty() : Optional.of(Traffic.of(last, days, summaries));
  }

  private void addLogs(Options options, SummaryFolder folder) throws IOException {
    AccessLogSummarizer summarizer = new AccessLogSummarizer(options.zone());
    for (String log : options.logs()) {
      try (BufferedReader reader = open(log)) {
        summarizer.read(reader);
      }
    }
    if (summarizer.damagedLines() > 0) {
      err.println("Skipped " + summarizer.damagedLines() + " damaged lines");
    }
    List<DaySummary> summaries = summarizer.summaries();
    if (summaries.isEmpty()) {
      err.println("There are no requests in this log");
    }
    for (DaySummary summary : summaries) {
      if (!folder.save(summary)) {
        err.println("Kept the earlier summary of " + summary.day() + ", because it has more requests");
      }
    }
  }

  /** Damaged characters are replaced instead of stopping the report. */
  private BufferedReader open(String log) throws IOException {
    InputStream stream = log.equals("-") ? in : Files.newInputStream(Path.of(log));
    return new BufferedReader(new InputStreamReader(stream, StandardCharsets.UTF_8));
  }

  /** @param day the last day of the report, or null for the newest one */
  private record Options(String folder, List<String> logs, LocalDate day, ZoneId zone, String period) {

    static Options parse(String... args) {
      List<String> files = new ArrayList<>();
      LocalDate day = null;
      ZoneId zone = ZoneId.systemDefault();
      String period = "day";
      try {
        for (int i = 1; i < args.length; i++) {
          if (args[i].startsWith(DAY)) {
            day = LocalDate.parse(args[i].substring(DAY.length()));
          } else if (args[i].startsWith(ZONE)) {
            zone = ZoneId.of(args[i].substring(ZONE.length()));
          } else if (args[i].startsWith(PERIOD)) {
            period = args[i].substring(PERIOD.length());
          } else if (args[i].startsWith("-") && !args[i].equals("-")) {
            throw new UsageException("Unknown argument: " + args[i]);
          } else {
            files.add(args[i]);
          }
        }
      } catch (DateTimeException e) {
        throw new UsageException("Use a day like 2026-12-28 and a zone like Europe/Berlin");
      }
      if (!PERIODS.containsKey(period)) {
        throw new UsageException("The period must be day, week or month");
      }
      if (files.isEmpty()) {
        throw new UsageException("Which folder?");
      }
      return new Options(files.getFirst(), files.subList(1, files.size()), day, zone, period);
    }
  }
}
