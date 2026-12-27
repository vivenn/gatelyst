package dev.gatelyst.gateway;

import static dev.gatelyst.gateway.TestServices.tokenFor;
import static org.assertj.core.api.Assertions.assertThat;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.boot.SpringApplication;
import org.springframework.context.ConfigurableApplicationContext;

/** Needs a real Redis: set GATELYST_TEST_REDIS to its address, such as redis://localhost:6379. */
@EnabledIfEnvironmentVariable(named = "GATELYST_TEST_REDIS", matches = "redis.*")
class SharedRateLimitTest {

  @Test
  void twoCopiesShareOneLimit(@TempDir Path folder) throws Exception {
    Path routes = Files.writeString(folder.resolve("routes.yml"), GatewayTestSupport.standardRoutes());
    String user = tokenFor("user-" + UUID.randomUUID());

    try (var first = start(routes); var second = start(routes)) {
      for (int i = 0; i < 5; i++) {
        assertThat(call(i % 2 == 0 ? first : second, user)).isEqualTo(200);
      }
      assertThat(call(first, user)).isEqualTo(429);
      assertThat(call(second, user)).isEqualTo(429);
    }
  }

  private static ConfigurableApplicationContext start(Path routes) {
    return SpringApplication.run(GatelystApplication.class,
        "--server.port=0", "--gatelyst.warm-up=0s", "--management.server.port=0", "--gatelyst.config-file=" + routes,
        "--gatelyst.redis-uri=" + System.getenv("GATELYST_TEST_REDIS"),
        "--gatelyst.jwt.jwks-uri=" + TestServices.url() + "/keys", "--gatelyst.jwt.issuer=" + TestServices.ISSUER);
  }

  private static int call(ConfigurableApplicationContext gateway, String user) throws Exception {
    String port = gateway.getEnvironment().getRequiredProperty("local.server.port");
    var request = HttpRequest.newBuilder(URI.create("http://127.0.0.1:" + port + "/limited/orders"))
        .header("Authorization", user).build();
    try (var http = HttpClient.newHttpClient()) {
      return http.send(request, HttpResponse.BodyHandlers.discarding()).statusCode();
    }
  }
}
