package dev.gatelyst.gateway;

import static org.assertj.core.api.Assertions.assertThat;
import static org.awaitility.Awaitility.await;

import java.io.IOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.time.Duration;
import org.junit.jupiter.api.BeforeEach;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;

/** Starts the whole gateway with a routes file that each test may change. */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT,
    properties = {"gatelyst.reload-interval=50ms", "management.server.port=0", "gatelyst.warm-up=0s",
        "gatelyst.circuit-breaker-pause=500ms"})
abstract class GatewayTestSupport {

  private static final HttpClient HTTP = HttpClient.newHttpClient();
  private static final Path CONFIG_FILE = newConfigFile();

  @LocalServerPort
  int port;

  @DynamicPropertySource
  static void settings(DynamicPropertyRegistry registry) {
    registry.add("gatelyst.config-file", CONFIG_FILE::toString);
    registry.add("gatelyst.jwt.jwks-uri", () -> TestServices.url() + "/keys");
    registry.add("gatelyst.jwt.issuer", () -> TestServices.ISSUER);
    registry.add("gatelyst.jwt.audience", () -> TestServices.AUDIENCE);
  }

  @BeforeEach
  void startFromTheStandardRoutes() {
    writeConfig(standardRoutes());
    awaitStatus("/open", 200);
  }

  static String standardRoutes() {
    return """
        routes:
          - {id: open, path: /open/**, upstream: "%1$s", auth: PUBLIC, timeout: PT1S}
          - {id: slow, path: /slow, upstream: "%1$s", auth: PUBLIC, timeout: PT0.3S}
          - {id: private, path: /private/**, upstream: "%1$s", auth: JWT, timeout: PT1S}
          - {id: down, path: /down, upstream: "http://127.0.0.1:1", auth: PUBLIC, timeout: PT1S}
          - {id: paused, path: /paused, upstream: "http://127.0.0.1:1", auth: PUBLIC, timeout: PT1S}
          - {id: status, path: /status, upstream: "%1$s", auth: PUBLIC, timeout: PT1S}
          - {id: upload, path: /upload, upstream: "%1$s", auth: PUBLIC, timeout: PT1S}
          - {id: impatient, path: /impatient, upstream: "%1$s", auth: PUBLIC, timeout: PT1S}
          - {id: big, path: /big, upstream: "%1$s", auth: PUBLIC, timeout: PT5S}
          - {id: limited, path: /limited/**, upstream: "%1$s", auth: JWT, timeout: PT1S, rateLimit: {requests: 5, per: PT1H}}
          - {id: limited-open, path: /limited-open, upstream: "%1$s", auth: PUBLIC, timeout: PT1S, rateLimit: {requests: 2, per: PT1H}}
        """.formatted(TestServices.url());
  }

  /** Replaces the file in one step, the way a careful deployment does. */
  static void writeConfig(String text) {
    try {
      Path next = Files.writeString(CONFIG_FILE.resolveSibling("next.yml"), text);
      Files.move(next, CONFIG_FILE, StandardCopyOption.ATOMIC_MOVE);
    } catch (IOException e) {
      throw new IllegalStateException(e);
    }
  }

  HttpResponse<String> get(String path, String... headers) {
    var request = HttpRequest.newBuilder(URI.create("http://127.0.0.1:" + port + path));
    if (headers.length > 0) {
      request.headers(headers);
    }
    try {
      return HTTP.send(request.build(), HttpResponse.BodyHandlers.ofString());
    } catch (IOException e) {
      throw new IllegalStateException(e);
    } catch (InterruptedException e) {
      Thread.currentThread().interrupt();
      throw new IllegalStateException(e);
    }
  }

  void awaitStatus(String path, int status) {
    await().atMost(Duration.ofSeconds(5)).pollInterval(Duration.ofMillis(20))
        .untilAsserted(() -> assertThat(get(path).statusCode()).isEqualTo(status));
  }

  private static Path newConfigFile() {
    try {
      return Files.writeString(Files.createTempDirectory("gatelyst").resolve("gatelyst.yml"), standardRoutes());
    } catch (IOException e) {
      throw new IllegalStateException(e);
    }
  }
}
