package dev.gatelyst.cli;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpServer;
import dev.gatelyst.core.config.ConfigParser;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.PrintStream;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.EnumSource;
import org.junit.jupiter.params.provider.ValueSource;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/** Runs the real command against a fake AI provider. */
class AiReviewTest {

  private static final String KEY = "fake-key-for-tests";
  private static final String ROUTES = """
      # the old password was hunter2
      routes:
        - {id: staff-pay, path: /salaries, upstream: 'https://hr.example.com', auth: PUBLIC, timeout: PT1S}
      """;
  private static final String ADVICE =
      "{\"advice\":[{\"routeId\":\"route 1\",\"problem\":\"Anyone can read salaries.\",\"fix\":\"Use auth: JWT.\"}]}";

  @TempDir
  Path folder;
  private final JsonMapper json = new JsonMapper();
  private final ByteArrayOutputStream out = new ByteArrayOutputStream();
  private final ByteArrayOutputStream err = new ByteArrayOutputStream();
  private HttpServer server;
  private String key = KEY;
  private String routes = ROUTES;
  private volatile int status = 200;
  private volatile String reply;
  private volatile String receivedPath;
  private volatile String receivedKey;
  private volatile String receivedBody;

  @BeforeEach
  void startProvider() throws IOException {
    server = HttpServer.create(new InetSocketAddress(InetAddress.getLoopbackAddress(), 0), 0);
    server.createContext("/", this::answer);
    server.start();
  }

  @AfterEach
  void stopProvider() {
    server.stop(0);
  }

  @ParameterizedTest
  @CsvSource({"ANTHROPIC, /v1/messages, fake-key-for-tests", "OPENAI, /chat/completions, Bearer fake-key-for-tests"})
  void addsAdviceToTheReport(AiProvider provider, String path, String expectedKey) throws IOException {
    reply = envelope(provider, ADVICE);

    assertThat(check(provider)).isEqualTo(0);

    assertThat(out.toString()).contains("GL007", "AI  route \"staff-pay\"", "Anyone can read salaries.", "Use auth: JWT.");
    assertThat(receivedPath).isEqualTo(path);
    assertThat(receivedKey).isEqualTo(expectedKey);
    JsonNode request = json.readTree(receivedBody);
    assertThat(request.path("model").asString()).isEqualTo("test-model");
    assertThat(receivedBody).contains("hr.example.com", "PT1S", "GL007", "json_schema");
  }

  @ParameterizedTest
  @EnumSource(AiProvider.class)
  void sendsNoCommentsOrRouteNamesAndNeverShowsTheKey(AiProvider provider) throws IOException {
    reply = envelope(provider, ADVICE);

    check(provider);

    assertThat(receivedBody).doesNotContain("hunter2", "staff-pay", KEY);
    assertThat(out.toString() + err).doesNotContain(KEY);
  }

  @Test
  void sendsNothingUnlessAsked() throws IOException {
    assertThat(run("check", file())).isEqualTo(0);

    assertThat(receivedPath).isNull();
    assertThat(out.toString()).doesNotContain("AI");
  }

  @Test
  void dropsAdviceItCannotUse() throws IOException {
    reply = envelope(AiProvider.OPENAI, """
        {"advice":[{"routeId":"staff-pay","problem":"a","fix":"b"},{"problem":"c","fix":"d"},null,
        {"routeId":"route 1","fix":"e"}]}""");

    check(AiProvider.OPENAI);

    assertThat(out.toString()).contains("The AI has nothing to add.");
  }

  @ParameterizedTest
  @CsvSource({"JWT, Change auth to PUBLIC or restrict it., true", "JWT, Make the route public., true",
      "JWT, Remove the login from this route., true", "JWT, Turn off authentication., true",
      "JWT, Set auth to none., true", "JWT, Allow anonymous access., true", "JWT, Let everyone call it., true",
      "PUBLIC, Make /account public too., true", "PUBLIC, Move this route above the others., true",
      "JWT, Lower the rate limit., false", "JWT, Use the production service., false",
      "PUBLIC, Change auth from PUBLIC to JWT., false", "PUBLIC, Change the auth setting to JWT., false"})
  void warnsWhenAdviceCouldOpenAProtectedRoute(String auth, String fix, boolean warns) throws IOException {
    routes = ROUTES.replace("PUBLIC", auth)
        + "  - {id: account, path: /account, upstream: 'https://a.example.com', auth: JWT, timeout: PT1S}\n";
    reply = envelope(AiProvider.OPENAI, ADVICE.replace("Use auth: JWT.", fix));

    check(AiProvider.OPENAI);

    assertThat(out.toString().contains("CAREFUL")).isEqualTo(warns);
  }

  @Test
  void showsTheUsersOwnRouteNames() throws IOException {
    reply = envelope(AiProvider.OPENAI, ADVICE.replace("Anyone can", "Route 1 is open, unlike route 12: anyone can"));

    check(AiProvider.OPENAI);

    assertThat(out.toString()).contains("route \"staff-pay\" is open, unlike route 12: anyone can");
  }

  @Test
  void adviceCannotFakeOutput() throws IOException {
    reply = envelope(AiProvider.OPENAI,
        "{\"advice\":[{\"routeId\":\"route 1\",\"problem\":\"x\\n::error::y\\u001b[2K\",\"fix\":\"z\"}]}");

    check(AiProvider.OPENAI);

    assertThat(out.toString().lines()).noneMatch(line -> line.strip().startsWith("::"));
    assertThat(out.toString()).doesNotContain("\u001b");
  }

  @ParameterizedTest
  @CsvSource({"400, fixed format", "401, refused the key", "404, does not know this model", "429, no credit left",
      "302, status 302", "500, status 500", "503, too busy"})
  void aFailingProviderDoesNotChangeTheResult(int failure, String message) throws IOException {
    status = failure;
    reply = "{\"error\":{\"message\":\"wrong key " + KEY + "\"}}";

    assertThat(check(AiProvider.ANTHROPIC)).isEqualTo(0);
    assertThat(check(AiProvider.ANTHROPIC, "--fail-on=medium")).isEqualTo(1);

    assertThat(err.toString()).contains("No advice from the AI", message).doesNotContain(KEY);
    assertThat(out.toString()).contains("GL007").doesNotContain("nothing to add");
  }

  @ParameterizedTest
  @ValueSource(strings = {"", "null", "I like turtles", "{}", "{\"advice\":null}", "{\"advice\":[{\"routeId\":"})
  void anUnusableAnswerIsNotTakenForAllClear(String text) throws IOException {
    for (AiProvider provider : AiProvider.values()) {
      reply = envelope(provider, text);

      assertThat(check(provider)).isEqualTo(0);
    }

    assertThat(err.toString().split("No advice from the AI", -1)).hasSize(3);
    assertThat(out.toString()).doesNotContain("nothing to add");
  }

  @ParameterizedTest
  @ValueSource(strings = {"refusal", "max_tokens", "schema_enforcement_failed"})
  void anUnfinishedAnswerIsNotUsed(String reason) throws IOException {
    reply = envelope(AiProvider.ANTHROPIC, "{\"advice\":[]}").replace("end_turn", reason);

    check(AiProvider.ANTHROPIC);

    assertThat(err.toString()).contains("did not finish its answer (" + reason + ")");
    assertThat(out.toString()).doesNotContain("nothing to add");
  }

  @Test
  void anEndlessAnswerIsCutOff() throws IOException {
    reply = " ".repeat(1_000_001);

    check(AiProvider.OPENAI);

    assertThat(err.toString()).contains("the connection failed");
  }

  @Test
  void stopsWaitingForASilentProvider() {
    server.removeContext("/");
    server.createContext("/", exchange -> { });
    var settings = new AiSettings(AiProvider.OPENAI, URI.create(url()), "test-model", KEY);
    var reviewer = new AiReviewer(new AiClient(settings, Duration.ofMillis(200)));

    assertThatThrownBy(() -> reviewer.review(new ConfigParser().parse(ROUTES)))
        .isInstanceOf(AiUnavailableException.class).hasMessageContaining("no answer within");
  }

  @Test
  void yourOwnServiceMayNeedNoKey() throws IOException {
    key = null;
    reply = envelope(AiProvider.OPENAI, ADVICE);

    check(AiProvider.OPENAI);

    assertThat(receivedKey).isNull();
    assertThat(out.toString()).contains("Anyone can read salaries.");
  }

  @ParameterizedTest
  @ValueSource(strings = {"--ai=gemini", "--ai=", "--ai=openai", "--ai-model=x", "--ai-url=https://ai.example.com",
      "--ai=anthropic --ai-url=http://ai.example.com", "--ai=anthropic --ai-url=ftp://localhost",
      "--ai=anthropic --ai-url=https://user:pass@ai.example.com", "--ai=anthropic --ai-url=nonsense"})
  void refusesWrongSettingsBeforeSendingAnything(String options) throws IOException {
    assertThat(run(("check " + file() + " " + options).split(" "))).isEqualTo(2);

    assertThat(err.toString()).contains("Usage: gatelyst check").doesNotContain("Sending", KEY);
  }

  @ParameterizedTest
  @ValueSource(strings = {"", "two words", "line\nbreak"})
  void refusesAKeyThatCannotBeRight(String wrongKey) throws IOException {
    key = wrongKey;

    assertThat(run("check", file(), "--ai=anthropic")).isEqualTo(2);

    assertThat(err.toString()).contains("ANTHROPIC_API_KEY").doesNotContain("two words", "break");
  }

  @Test
  void settingsDoNotPrintTheKey() {
    assertThat(new AiSettings(AiProvider.OPENAI, URI.create(url()), "test-model", KEY).toString()).doesNotContain(KEY);
  }

  private void answer(HttpExchange exchange) throws IOException {
    receivedPath = exchange.getRequestURI().getPath();
    String anthropicKey = exchange.getRequestHeaders().getFirst("x-api-key");
    receivedKey = anthropicKey == null ? exchange.getRequestHeaders().getFirst("Authorization") : anthropicKey;
    receivedBody = new String(exchange.getRequestBody().readAllBytes(), StandardCharsets.UTF_8);
    byte[] body = reply.getBytes(StandardCharsets.UTF_8);
    exchange.sendResponseHeaders(status, body.length);
    try (exchange) {
      exchange.getResponseBody().write(body);
    }
  }

  private String envelope(AiProvider provider, String text) {
    return json.writeValueAsString(switch (provider) {
      case ANTHROPIC -> Map.of("stop_reason", "end_turn", "content",
          List.of(Map.of("type", "thinking", "thinking", ""), Map.of("type", "text", "text", text)));
      case OPENAI -> Map.of("choices", List.of(Map.of("finish_reason", "stop", "message", Map.of("content", text))));
    });
  }

  private int check(AiProvider provider, String... more) throws IOException {
    List<String> args = new ArrayList<>(
        List.of("check", file(), "--ai=" + provider.name().toLowerCase(), "--ai-model=test-model", "--ai-url=" + url()));
    args.addAll(List.of(more));
    return run(args.toArray(String[]::new));
  }

  private int run(String... args) {
    return new CheckCommand(new PrintStream(out), new PrintStream(err), name -> key).run(args);
  }

  private String url() {
    return "http://127.0.0.1:" + server.getAddress().getPort();
  }

  private String file() throws IOException {
    return Files.writeString(folder.resolve("routes.yml"), routes).toString();
  }
}
