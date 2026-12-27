package dev.gatelyst.gateway;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

class RequestFirewallTest extends GatewayTestSupport {

  @ParameterizedTest
  @ValueSource(strings = {
      "/open/../private/orders", "/open/%2e%2e/private/orders", "/open/..%2fprivate/orders",
      "/open/..;/private/orders", "/open//private", "/open/%5c..%5cprivate", "/open/%00", "/open/%252e%252e/private"})
  void refusesPathsThatCouldReachAProtectedRoute(String path) {
    assertThat(get(path).statusCode()).isEqualTo(400);
  }

  @ParameterizedTest
  @ValueSource(strings = {"/open/a.b", "/open/caf%C3%A9", "/open/a%20b", "/open/a-b_c~d", "/open/x@y"})
  void allowsOrdinaryPaths(String path) {
    var response = get(path);

    assertThat(response.statusCode()).isEqualTo(200);
    assertThat(response.body()).contains("path=" + path + " ");
  }
}
