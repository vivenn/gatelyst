package dev.gatelyst.gateway;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;

class RoutingTest extends GatewayTestSupport {

  @Test
  void forwardsToTheMatchingUpstream() {
    var response = get("/open/orders/42");

    assertThat(response.statusCode()).isEqualTo(200);
    assertThat(response.body()).contains("path=/open/orders/42");
  }

  @Test
  void unknownPathIsNotFound() {
    assertThat(get("/nowhere").statusCode()).isEqualTo(404);
  }

  @Test
  void slowUpstreamIsCutOff() {
    assertThat(get("/slow").statusCode()).isEqualTo(504);
  }

  /** The review rule GL003 relies on this. */
  @Test
  void theFirstMatchingRouteWins() {
    writeConfig("""
        routes:
          - {id: wide, path: /open/**, upstream: "%1$s", auth: PUBLIC, timeout: PT1S}
          - {id: narrow, path: /open/private, upstream: "%1$s", auth: JWT, timeout: PT1S}
          - {id: loaded, path: /loaded, upstream: "%1$s", auth: PUBLIC, timeout: PT1S}
        """.formatted(TestServices.url()));
    awaitStatus("/loaded", 200);

    assertThat(get("/open/private").statusCode()).isEqualTo(200);
  }
}
