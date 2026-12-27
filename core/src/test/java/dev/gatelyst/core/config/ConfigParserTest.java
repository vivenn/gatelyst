package dev.gatelyst.core.config;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.net.URI;
import java.time.Duration;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

class ConfigParserTest {

  private final ConfigParser parser = new ConfigParser();

  @Test
  void readsAValidRoute() {
    var config = parser.parse("""
        routes:
          - id: orders
            path: /orders/**
            upstream: https://orders.example.com:8443
            auth: JWT
            timeout: PT2S
            rateLimit: {requests: 100, per: PT1M}
        """);

    assertThat(config.routes()).containsExactly(new Route(
        "orders", "/orders/**", URI.create("https://orders.example.com:8443"), Auth.JWT, Duration.ofSeconds(2),
        new RateLimit(100, Duration.ofMinutes(1))));
  }

  @Test
  void listsEveryProblemAtOnce() {
    assertThatThrownBy(() -> parser.parse("""
        routes:
          - {id: a, path: orders, upstream: "https://a.example.com", timeout: PT1S}
          - {id: a, path: /a, upstream: "https://a.example.com", auth: PUBLIC, timeout: PT0S}
          - {path: /b, upstream: "https://b.example.com", auth: PUBLIC, timeout: PT1S}
        """))
        .isInstanceOf(InvalidConfigException.class)
        .hasMessageContaining("a: path must start with /")
        .hasMessageContaining("a: auth is required")
        .hasMessageContaining("a: timeout is required")
        .hasMessageContaining("a: id is used more than once")
        .hasMessageContaining("route #3: id is required");
  }

  @ParameterizedTest
  @ValueSource(strings = {
      "orders.example.com", "ftp://a.example.com", "https://bob:pw@a.example.com",
      "https://a.example.com/api", "https://a.example.com?x=1", "lb://orders", "https://"})
  void refusesUpstreamsThatAreNotAPlainServiceAddress(String upstream) {
    assertRefused(route(upstream));
  }

  @ParameterizedTest
  @ValueSource(strings = {
      "", "# only a comment", ":::", "routes:", "routes: []", "routes: [null]", "[]", "route: []",
      "routes: [{id: a, pathh: /a}]", "routes: [{id: a, auth: NONE}]", "routes: [{id: a, timeout: soon}]"})
  void refusesBrokenFiles(String text) {
    assertRefused(text);
  }

  @ParameterizedTest
  @ValueSource(strings = {
      "{}", "{requests: 10}", "{per: PT1S}", "{requests: 0, per: PT1S}", "{requests: -1, per: PT1S}",
      "{requests: 10, per: PT0S}"})
  void refusesAnUnusableRateLimit(String rateLimit) {
    assertRefused(route("https://a.example.com").replace("}]", ", rateLimit: " + rateLimit + "}]"));
  }

  private static String route(String upstream) {
    return "routes: [{id: a, path: /a, upstream: \"" + upstream + "\", auth: PUBLIC, timeout: PT1S}]";
  }

  private void assertRefused(String text) {
    assertThatThrownBy(() -> parser.parse(text)).isInstanceOf(InvalidConfigException.class);
  }
}
