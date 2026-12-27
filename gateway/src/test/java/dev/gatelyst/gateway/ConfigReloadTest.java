package dev.gatelyst.gateway;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.awaitility.Awaitility.await;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Queue;
import java.util.concurrent.ConcurrentLinkedQueue;
import java.util.concurrent.Executors;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.boot.SpringApplication;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;

@ExtendWith(OutputCaptureExtension.class)
class ConfigReloadTest extends GatewayTestSupport {

  @Test
  void picksUpANewRouteWithoutARestart() {
    assertThat(get("/added").statusCode()).isEqualTo(404);

    writeConfig(standardRoutes() + route("added", "/added"));

    awaitStatus("/added", 200);
  }

  @ParameterizedTest
  @ValueSource(strings = {"routes: []", "not yaml: [", "routes: [{id: x, path: /x}]"})
  void keepsTheOldRoutesWhenTheNewFileIsBad(String badConfig, CapturedOutput output) {
    writeConfig(badConfig);

    await().until(() -> output.getOut().contains("New routes refused"));
    assertThat(get("/open").statusCode()).isEqualTo(200);
  }

  @Test
  void refusesAPathPatternTheRouterCannotUse(CapturedOutput output) {
    writeConfig(standardRoutes() + route("broken", "/a/{b"));

    await().until(() -> output.getOut().contains("broken: path is not valid"));
    assertThat(get("/open").statusCode()).isEqualTo(200);
  }

  @Test
  void losesNoRequestWhileReloading() throws InterruptedException {
    Queue<Integer> failures = new ConcurrentLinkedQueue<>();
    AtomicInteger sent = new AtomicInteger();
    AtomicBoolean stop = new AtomicBoolean();
    try (var pool = Executors.newVirtualThreadPerTaskExecutor()) {
      for (int client = 0; client < 16; client++) {
        pool.submit(() -> {
          while (!stop.get()) {
            sent.incrementAndGet();
            int status = get("/open").statusCode();
            if (status != 200) {
              failures.add(status);
            }
          }
        });
      }
      for (int change = 0; change < 20; change++) {
        writeConfig(standardRoutes() + route("extra" + change, "/extra" + change));
        awaitStatus("/extra" + change, 200);
      }
      stop.set(true);
    }

    assertThat(sent.get()).isGreaterThan(100);
    assertThat(failures).isEmpty();
  }

  @Test
  void refusesToStartWithABadFile(@TempDir Path folder) throws Exception {
    Path file = Files.writeString(folder.resolve("bad.yml"), "routes: []");

    assertThatThrownBy(() -> start(file)).hasStackTraceContaining("no routes defined");
  }

  @Test
  void refusesToStartWhenARouteNeedsLoginButLoginIsNotSetUp(@TempDir Path folder) throws Exception {
    Path file = Files.writeString(folder.resolve("routes.yml"), standardRoutes());

    assertThatThrownBy(() -> start(file)).hasStackTraceContaining("private: auth JWT needs gatelyst.jwt.jwks-uri");
  }

  private static void start(Path file) {
    SpringApplication.run(GatelystApplication.class,
        "--gatelyst.config-file=" + file, "--server.port=0", "--management.server.port=0").close();
  }

  private static String route(String id, String path) {
    return "  - {id: %s, path: \"%s\", upstream: \"%s\", auth: PUBLIC, timeout: PT1S}%n"
        .formatted(id, path, TestServices.url());
  }
}
