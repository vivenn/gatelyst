package dev.gatelyst.gateway;

import static org.assertj.core.api.Assertions.assertThat;
import static org.awaitility.Awaitility.await;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;
import org.springframework.boot.test.web.server.LocalManagementPort;

@ExtendWith(OutputCaptureExtension.class)
class MetricsTest extends GatewayTestSupport {

  @LocalManagementPort
  int managementPort;

  @Test
  void countsRequestsByRouteAndStatus() {
    get("/open/metrics");
    get("/down");
    get("/nowhere");

    awaitMetric("gatelyst_requests_seconds_count{", "route=\"open\"", "status=\"200\"", "method=\"GET\"");
    awaitMetric("gatelyst_requests_seconds_bucket{", "route=\"open\"", "le=\"0.1\"");
    awaitMetric("gatelyst_requests_seconds_count{", "route=\"down\"", "status=\"502\"");
    awaitMetric("gatelyst_requests_seconds_count{", "route=\"none\"", "status=\"404\"");
    assertThat(metrics()).contains("jvm_memory_used_bytes").doesNotContain("http_server_requests",
        "spring_cloud_gateway");
  }

  @Test
  void healthChecksAndMetricsAreNotTraffic(CapturedOutput output) {
    metrics();
    get("/open/after");

    await().until(() -> output.getOut().contains("/open/after"));
    assertThat(output.getOut()).doesNotContain("/actuator/prometheus");
    assertThat(metrics().lines()).noneMatch(line -> line.contains("route=\"none\"") && line.contains("status=\"200\""));
  }

  @Test
  void inventedMethodsShareOneCounter() throws Exception {
    for (String method : new String[] {"FOO", "BAR"}) {
      var request = HttpRequest.newBuilder(URI.create("http://127.0.0.1:" + port + "/open/x"))
          .method(method, HttpRequest.BodyPublishers.noBody()).build();
      HttpClient.newHttpClient().send(request, HttpResponse.BodyHandlers.discarding());
    }

    awaitMetric("gatelyst_requests_seconds_count{", "method=\"OTHER\"");
    assertThat(metrics()).doesNotContain("FOO", "BAR");
  }

  @Test
  void showsWhetherLogLinesWereLost() {
    awaitMetric("gatelyst_log_lines_dropped_total{", "output=\"console\"", " 0.0");
  }

  @Test
  void showsThatTheRoutesFileWasRefused() {
    awaitMetric("gatelyst_config_valid 1.0");

    writeConfig("routes: [{id: broken}]");
    awaitMetric("gatelyst_config_valid 0.0");

    writeConfig(standardRoutes());
    awaitMetric("gatelyst_config_valid 1.0");
  }

  @Test
  void countsHowOftenAnUpstreamWasPaused() {
    for (int i = 0; i < 20; i++) {
      get("/paused");
    }

    await().untilAsserted(() -> assertThat(metrics().lines())
        .anyMatch(line -> line.matches("gatelyst_circuit_breaker_opened_total\\{route=\"paused\"} [1-9].*")));
  }

  private void awaitMetric(String... parts) {
    await().untilAsserted(() -> assertThat(metrics().lines()).anySatisfy(line -> assertThat(line).contains(parts)));
  }

  private String metrics() {
    try (var http = HttpClient.newHttpClient()) {
      var uri = URI.create("http://127.0.0.1:" + managementPort + "/actuator/prometheus");
      return http.send(HttpRequest.newBuilder(uri).build(), HttpResponse.BodyHandlers.ofString()).body();
    } catch (Exception e) {
      throw new IllegalStateException(e);
    }
  }
}
