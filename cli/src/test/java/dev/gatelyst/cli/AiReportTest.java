package dev.gatelyst.cli;

import static org.assertj.core.api.Assertions.assertThat;

import com.sun.net.httpserver.HttpServer;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.PrintStream;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/** Runs the real report command against a fake AI provider. */
class AiReportTest {

  private static final String KEY = "fake-key-for-tests";
  private static final String ANSWER = """
      {"summary":"SUMMARY","usage":"Usage text.","errors":"Errors text.","health":"Health text.",
       "security":"Security text about client 1.","improvements":["Look at route 1."]}""";

  @TempDir
  Path temp;
  private final JsonMapper json = new JsonMapper();
  private final ByteArrayOutputStream out = new ByteArrayOutputStream();
  private final ByteArrayOutputStream err = new ByteArrayOutputStream();
  private HttpServer server;
  private volatile int status = 200;
  private volatile String answer = ANSWER;
  private volatile String received;

  @BeforeEach
  void startProvider() throws IOException {
    server = HttpServer.create(new InetSocketAddress(InetAddress.getLoopbackAddress(), 0), 0);
    server.createContext("/", exchange -> {
      received = new String(exchange.getRequestBody().readAllBytes(), StandardCharsets.UTF_8);
      byte[] body = json.writeValueAsBytes(Map.of("choices",
          List.of(Map.of("finish_reason", "stop", "message", Map.of("content", answer)))));
      exchange.sendResponseHeaders(status, body.length);
      try (exchange) {
        exchange.getResponseBody().write(body);
      }
    });
    server.start();
  }

  @AfterEach
  void stopProvider() {
    server.stop(0);
  }

  @Test
  void addsTheSummaryWithTheRealNames() throws IOException {
    assertThat(report()).isEqualTo(0);

    assertThat(page()).contains("Written by an AI (test-model)", "SUMMARY", "Security text about 203.0.113.9.",
        "Look at payments.").doesNotContain("Check this part");
  }

  @Test
  void sendsOnlyNumbers() throws IOException {
    report();

    JsonNode facts = json.readTree(json.readTree(received).path("messages").path(1).path("content").asString());
    assertThat(facts.path("total").path("requests").asString()).isEqualTo("1,004");
    assertThat(facts.path("routes").path(0).path("route").asString()).isEqualTo("route 1");
    assertThat(facts.path("routes").path(0).path("failedShare").asString()).isEqualTo("0.10%");
    assertThat(facts.path("suspicious").path(0).path("who").asString()).isEqualTo("client 1");
    assertThat(received).doesNotContain("payments", "203.0.113.9", "198.51.100.1", KEY, "/secret-path");
    assertThat(out.toString() + err + page()).doesNotContain(KEY);
  }

  @Test
  void sendsNothingUnlessAsked() throws IOException {
    assertThat(run("report", folder(), log(), "--zone=UTC")).isEqualTo(0);

    assertThat(received).isNull();
    assertThat(page()).doesNotContain("Written by an AI");
  }

  @ParameterizedTest
  @CsvSource(delimiter = '|', value = {"There were 1,004 requests. | ", "About 0.1% failed at 10:00 on route 1. | ",
      "Failures rose by 18%. | 18%", "There were 1,040 requests with status 502. | 1040",
      "It took 18 tries. | 18", "Busy at 10:30. | 10:30", "About 0.2 percent failed. | 0.2%"})
  void pointsOutNumbersThatTheAiWasNotGiven(String text, String unknown) throws IOException {
    answer = ANSWER.replace("SUMMARY", text);

    report();

    if (unknown == null) {
      assertThat(page()).doesNotContain("Check this part");
    } else {
      assertThat(page()).contains("Check this part: the AI was not given " + unknown + "<");
    }
  }

  @Test
  void theAiCannotInventAnAttack() throws IOException {
    answer = ANSWER.replace("Security text about client 1.", "You are under attack.");

    assertThat(run(withAi("report", folder(), harmlessLog(), "--zone=UTC"))).isEqualTo(0);

    assertThat(page()).contains("SUMMARY", "Nothing stood out").doesNotContain("under attack");
  }

  @Test
  void theAnswerCannotBecomePartOfThePage() throws IOException {
    answer = ANSWER.replace("SUMMARY", "<script>x</script>").replace("Look at", "<img src=x>");

    report();

    assertThat(page()).contains("&lt;script&gt;", "&lt;img").doesNotContain("<script", "<img");
  }

  @ParameterizedTest
  @ValueSource(strings = {"", "null", "{}", "I like turtles", "{\"summary\":\"x\"}"})
  void withoutAUsableAnswerThereIsStillAReport(String text) throws IOException {
    answer = text;

    assertThat(report()).isEqualTo(0);

    assertThat(err.toString()).contains("No comments from the AI");
    assertThat(page()).contains("1,004").doesNotContain("Written by an AI");
  }

  @Test
  void aBusyProviderDoesNotStopTheReport() throws IOException {
    status = 503;

    assertThat(report()).isEqualTo(0);

    assertThat(err.toString()).contains("too busy");
    assertThat(page()).contains("1,004");
  }

  private int report() throws IOException {
    return run(withAi("report", folder(), log(), "--zone=UTC"));
  }

  private String[] withAi(String... args) {
    List<String> all = new ArrayList<>(List.of(args));
    all.addAll(List.of("--ai=openai", "--ai-model=test-model",
        "--ai-url=http://127.0.0.1:" + server.getAddress().getPort()));
    return all.toArray(String[]::new);
  }

  private int run(String... args) {
    return new ReportCommand(InputStream.nullInputStream(), new PrintStream(out), new PrintStream(err), name -> KEY)
        .run(args);
  }

  private String folder() {
    return temp.resolve("reports").toString();
  }

  private String page() throws IOException {
    return Files.readString(temp.resolve("reports/report-2026-12-28.html"));
  }

  private String log() throws IOException {
    List<String> lines = new ArrayList<>(harmlessLines());
    for (String path : List.of("/.env", "/wp-login.php", "/.git/config")) {
      lines.add(line("203.0.113.9", path, "none", 404));
    }
    return Files.write(temp.resolve("a.log"), lines).toString();
  }

  private String harmlessLog() throws IOException {
    return Files.write(temp.resolve("b.log"), harmlessLines()).toString();
  }

  private static List<String> harmlessLines() {
    List<String> lines = new ArrayList<>(List.of(line("198.51.100.1", "/secret-path", "payments", 502)));
    for (int i = 0; i < 1_000; i++) {
      lines.add(line("198.51.100.1", "/secret-path", "payments", 200));
    }
    return lines;
  }

  private static String line(String client, String path, String route, int status) {
    return """
        {"@timestamp":"2026-12-28T10:00:00Z","log":{"logger":"gatelyst.access"},"client":"%s","method":"GET",\
        "path":"%s","route":"%s","status":%d,"ms":4}""".formatted(client, path, route, status);
  }
}
