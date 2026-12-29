package dev.gatelyst.cli.report;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.time.LocalDate;
import java.util.Map;
import java.util.Optional;
import java.util.TreeMap;
import java.util.stream.Stream;
import tools.jackson.core.JacksonException;
import tools.jackson.databind.json.JsonMapper;

/** Keeps one small file for each day. The files hold client addresses, so only their owner can read them. */
public final class SummaryFolder {

  private static final String NAME = "\\d{4}-\\d{2}-\\d{2}\\.json";

  private final JsonMapper json = new JsonMapper();
  private final Path folder;

  public SummaryFolder(Path folder) {
    this.folder = folder;
  }

  /**
   * Keeps the fuller summary of a day, because a log that was rotated at noon knows only half of it.
   *
   * @return false when the stored summary has more requests and was kept
   */
  public boolean save(DaySummary summary) throws IOException {
    Optional<DaySummary> stored = read(summary.day());
    if (stored.isPresent() && stored.get().requests() > summary.requests()) {
      return false;
    }
    write(summary.day() + ".json", json.writeValueAsString(summary));
    return true;
  }

  /** @param name for example {@code week-2026-12-28} */
  public Path saveReport(String name, String html) throws IOException {
    return write("report-" + name + ".html", html);
  }

  public Optional<DaySummary> read(LocalDate day) throws IOException {
    Path file = folder.resolve(day + ".json");
    if (Files.notExists(file)) {
      return Optional.empty();
    }
    try {
      return Optional.of(json.readValue(Files.readString(file), DaySummary.class));
    } catch (JacksonException e) {
      throw new IOException(file + " is damaged. Delete it and read the log again", e);
    }
  }

  /** The days up to the last one that have a summary. */
  public Map<LocalDate, DaySummary> read(LocalDate last, int days) throws IOException {
    Map<LocalDate, DaySummary> summaries = new TreeMap<>();
    for (LocalDate day = last.minusDays(days - 1L); !day.isAfter(last); day = day.plusDays(1)) {
      Optional<DaySummary> summary = read(day);
      if (summary.isPresent()) {
        summaries.put(day, summary.get());
      }
    }
    return summaries;
  }

  public Optional<LocalDate> newestDay() throws IOException {
    if (Files.notExists(folder)) {
      return Optional.empty();
    }
    try (Stream<Path> files = Files.list(folder)) {
      return files.map(file -> file.getFileName().toString())
          .filter(name -> name.matches(NAME))
          .map(name -> LocalDate.parse(name.substring(0, name.indexOf('.'))))
          .max(LocalDate::compareTo);
    } catch (UncheckedIOException e) {
      throw e.getCause();
    }
  }

  /** Writes a new file and moves it into place, so nobody ever reads half a file. */
  private Path write(String name, String text) throws IOException {
    Files.createDirectories(folder);
    Path unfinished = Files.createTempFile(folder, name, ".tmp");
    try {
      Files.writeString(unfinished, text);
      return Files.move(unfinished, folder.resolve(name), StandardCopyOption.REPLACE_EXISTING);
    } finally {
      Files.deleteIfExists(unfinished);
    }
  }
}
