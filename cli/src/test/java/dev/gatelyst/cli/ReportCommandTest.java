package dev.gatelyst.cli;

import static org.assertj.core.api.Assertions.assertThat;

import dev.gatelyst.cli.report.DaySummary;
import dev.gatelyst.cli.report.SummaryFolder;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.PrintStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.attribute.PosixFilePermissions;
import java.time.LocalDate;
import java.util.List;
import java.util.stream.Stream;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class ReportCommandTest {

  private static final LocalDate MONDAY = LocalDate.of(2026, 12, 28);

  @TempDir
  Path temp;
  private final ByteArrayOutputStream out = new ByteArrayOutputStream();
  private final ByteArrayOutputStream err = new ByteArrayOutputStream();
  private InputStream in = InputStream.nullInputStream();

  @Test
  void countsWhatHappened() throws IOException {
    String log = log("a.log",
        line("2026-12-28T10:00:00Z", "198.51.100.1", "shop", 200, 4),
        "{\"message\":\"Started\",\"log\":{\"logger\":\"dev.gatelyst.Other\"}}",
        line("2026-12-28T10:59:59Z", "198.51.100.1", "shop", 502, 900),
        line("2026-12-28T23:00:00Z", "198.51.100.2", "none", 404, 0));

    assertThat(report(log)).isEqualTo(0);

    DaySummary day = summary(MONDAY);
    assertThat(day.requests()).isEqualTo(3);
    assertThat(day.failed()).isEqualTo(1);
    assertThat(day.requestsPerHour().get(10)).isEqualTo(2);
    assertThat(day.requestsPerHour().get(23)).isEqualTo(1);
    assertThat(day.routes().get("shop").statuses()).containsEntry(200, 1L).containsEntry(502, 1L);
    assertThat(day.busiestClients().keySet()).containsExactly("198.51.100.1", "198.51.100.2");
    assertThat(page(MONDAY)).contains("shop", "1 (50.00%)", "(no route matched)", "198.51.100.1", "10:00");
    assertThat(err.toString()).isEmpty();
  }

  @Test
  void theTimeZoneDecidesTheDay() throws IOException {
    String log = log("a.log", line("2026-12-28T23:30:00Z", "198.51.100.1", "shop", 200, 1));

    assertThat(report(log, "--zone=Europe/Berlin")).isEqualTo(0);

    assertThat(summary(MONDAY.plusDays(1)).requestsPerHour().getFirst()).isEqualTo(1);
  }

  @Test
  void addsUpSeveralLogsAndReportsTheNewestDayUnlessAsked() throws IOException {
    String first = log("a.log", line("2026-12-27T10:00:00Z", "198.51.100.1", "shop", 200, 1),
        line("2026-12-28T10:00:00Z", "198.51.100.1", "shop", 200, 1));
    String second = log("b.log", line("2026-12-28T10:00:00Z", "198.51.100.1", "shop", 200, 1));

    assertThat(report(first, second)).isEqualTo(0);
    assertThat(summary(MONDAY).requests()).isEqualTo(2);
    assertThat(out.toString()).contains("report-2026-12-28.html");

    assertThat(report("--day=2026-12-27")).isEqualTo(0);
    assertThat(out.toString()).contains("report-2026-12-27.html");
  }

  @Test
  void aShorterLogDoesNotReplaceAFullerDay() throws IOException {
    String request = line("2026-12-28T10:00:00Z", "198.51.100.1", "shop", 200, 1);
    report(log("full.log", request, request));

    assertThat(report(log("half.log", request))).isEqualTo(0);

    assertThat(summary(MONDAY).requests()).isEqualTo(2);
    assertThat(err.toString()).contains("Kept the earlier summary of 2026-12-28");
  }

  @Test
  void readsFromAnotherProgramAndSkipsDamagedLines() throws IOException {
    String request = line("2026-12-28T10:00:00Z", "198.51.100.1", "shop", 200, 1);
    in = new ByteArrayInputStream((request + "\n" + request.substring(0, request.length() - 20) + "\n"
        + request.replace("\"ms\":1", "\"ms\":\"x\"")).getBytes(StandardCharsets.UTF_8));

    assertThat(report("-")).isEqualTo(0);

    assertThat(summary(MONDAY).requests()).isEqualTo(1);
    assertThat(err.toString()).contains("Skipped 2 damaged lines");
  }

  @Test
  void nothingFromTheLogBecomesPartOfThePage() throws IOException {
    assertThat(report(log("a.log", line("2026-12-28T10:00:00Z", "<script>x</script>", "<b>r</b>", 200, 1)))).isEqualTo(0);

    assertThat(page(MONDAY)).contains("&lt;script&gt;", "&lt;b&gt;r&lt;/b&gt;").doesNotContain("<script", "<b>r");
  }

  @Test
  void onlyTheOwnerCanReadTheFiles() throws IOException {
    report(log("a.log", line("2026-12-28T10:00:00Z", "198.51.100.1", "shop", 200, 1)));

    try (Stream<Path> files = Files.list(temp.resolve("reports"))) {
      List<Path> written = files.toList();
      assertThat(written).hasSize(2);
      for (Path file : written) {
        assertThat(PosixFilePermissions.toString(Files.getPosixFilePermissions(file))).isEqualTo("rw-------");
      }
    }
  }

  @Test
  void saysWhatIsWrong() throws IOException {
    assertThat(run("report")).isEqualTo(2);
    assertThat(report()).isEqualTo(2);
    assertThat(report("--day=yesterday")).isEqualTo(2);
    assertThat(report("--zone=Moon")).isEqualTo(2);
    assertThat(report("--dya=2026-12-28")).isEqualTo(2);
    assertThat(report(temp.resolve("missing.log").toString())).isEqualTo(2);
    assertThat(report(log("empty.log", "hello"))).isEqualTo(2);
    assertThat(err.toString()).contains("Which folder?", "There is no traffic in this folder yet", "Use a day like",
        "Unknown argument: --dya", "There is no file", "There are no requests in this log");
  }

  @Test
  void aDamagedSummaryIsNamed() throws IOException {
    Files.createDirectories(temp.resolve("reports"));
    Files.writeString(temp.resolve("reports/2026-12-28.json"), "{");

    assertThat(report()).isEqualTo(2);
    assertThat(err.toString()).contains("2026-12-28.json is damaged");
  }

  private int report(String... args) {
    return run(Stream.concat(Stream.of("report", temp.resolve("reports").toString()), Stream.of(args)).toArray(String[]::new));
  }

  private int run(String... args) {
    String[] withZone = Stream.concat(Stream.of(args).limit(1),
        Stream.concat(Stream.of("--zone=UTC"), Stream.of(args).skip(1))).toArray(String[]::new);
    return new ReportCommand(in, new PrintStream(out), new PrintStream(err)).run(withZone);
  }

  private String log(String name, String... lines) throws IOException {
    return Files.write(temp.resolve(name), List.of(lines)).toString();
  }

  private DaySummary summary(LocalDate day) throws IOException {
    return new SummaryFolder(temp.resolve("reports")).read(day).orElseThrow();
  }

  private String page(LocalDate day) throws IOException {
    return Files.readString(temp.resolve("reports/report-" + day + ".html"));
  }

  private static String line(String time, String client, String route, int status, long milliseconds) {
    return """
        {"@timestamp":"%s","log":{"level":"INFO","logger":"gatelyst.access"},"message":"request","client":"%s",\
        "method":"GET","path":"/x","route":"%s","status":%d,"ms":%d}""".formatted(time, client, route, status, milliseconds);
  }
}
