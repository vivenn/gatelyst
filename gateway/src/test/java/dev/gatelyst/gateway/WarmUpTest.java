package dev.gatelyst.gateway;

import static org.assertj.core.api.Assertions.assertThat;

import dev.gatelyst.gateway.traffic.WarmUp;
import java.io.IOException;
import java.net.ServerSocket;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.LinkedHashSet;
import java.util.Set;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.boot.SpringApplication;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;
import org.springframework.context.ConfigurableApplicationContext;

@ExtendWith(OutputCaptureExtension.class)
class WarmUpTest {

  @Test
  void isNotReadyUntilThePracticeRequestsAreDone(@TempDir Path folder, CapturedOutput output) throws Exception {
    Path routes = Files.writeString(folder.resolve("routes.yml"), "routes: [{id: open, path: /open, upstream: \""
        + TestServices.url() + "\", auth: PUBLIC, timeout: PT1S}]");
    int managementPort = freePort();
    Set<Integer> answers = new LinkedHashSet<>();

    try (var pool = Executors.newVirtualThreadPerTaskExecutor()) {
      Future<ConfigurableApplicationContext> start = pool.submit(() -> SpringApplication.run(GatelystApplication.class,
          "--gatelyst.config-file=" + routes, "--gatelyst.warm-up=2s", "--server.port=0",
          "--management.server.port=" + managementPort));
      while (!start.isDone()) {
        readiness(managementPort, answers);
        Thread.sleep(50);
      }
      readiness(managementPort, answers);
      start.get().close();
    }

    assertThat(answers).containsExactly(503, 200);
    assertThat(output).contains("Warm-up finished").doesNotContain(WarmUp.PATH, "gatelyst.access");
  }

  private static void readiness(int port, Set<Integer> answers) throws InterruptedException {
    var request = HttpRequest.newBuilder(URI.create("http://127.0.0.1:" + port + "/actuator/health/readiness")).build();
    try (var http = HttpClient.newHttpClient()) {
      answers.add(http.send(request, HttpResponse.BodyHandlers.discarding()).statusCode());
    } catch (IOException e) {
      // Not listening yet.
    }
  }

  private static int freePort() throws IOException {
    try (ServerSocket socket = new ServerSocket(0)) {
      return socket.getLocalPort();
    }
  }
}
