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
}
