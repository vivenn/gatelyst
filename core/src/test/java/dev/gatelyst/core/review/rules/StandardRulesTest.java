package dev.gatelyst.core.review.rules;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.tuple;

import dev.gatelyst.core.config.ConfigParser;
import dev.gatelyst.core.review.Finding;
import dev.gatelyst.core.review.RuleReviewer;
import dev.gatelyst.core.review.Severity;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

class StandardRulesTest {

  private static final String LIMIT = "{requests: 100, per: PT1M}";

  /** Each line: the findings expected, then path, upstream, auth, timeout and rate limit of one route. */
  @ParameterizedTest
  @CsvSource(delimiter = '|', textBlock = """
      GL001:HIGH   | /admin              | https://a.example.com      | PUBLIC | PT2S  | {requests: 9, per: PT1S}
      GL001:HIGH   | /api/ADMIN/**       | https://a.example.com      | PUBLIC | PT2S  | {requests: 9, per: PT1S}
      GL001:HIGH   | /{tenant}/actuator  | https://a.example.com      | PUBLIC | PT2S  | {requests: 9, per: PT1S}
      GL001:HIGH   | /admi?              | https://a.example.com      | PUBLIC | PT2S  | {requests: 9, per: PT1S}
      GL001:HIGH   | /adm*/**            | https://a.example.com      | PUBLIC | PT2S  | {requests: 9, per: PT1S}
      GL001:HIGH   | '/{x:admin|shop}'    | https://a.example.com      | PUBLIC | PT2S  | {requests: 9, per: PT1S}
      GL001:HIGH   | '/{x:(?i)ADM[a-z]{2}}' | https://a.example.com      | PUBLIC | PT2S  | {requests: 9, per: PT1S}
                   | /{id}               | https://a.example.com      | PUBLIC | PT2S  | {requests: 9, per: PT1S}
                   | /{x:.+}             | https://a.example.com      | PUBLIC | PT2S  | {requests: 9, per: PT1S}
                   | /shop-*             | https://a.example.com      | PUBLIC | PT2S  | {requests: 9, per: PT1S}
                   | /admin/**           | https://a.example.com      | JWT    | PT2S  |
                   | /administration-fee | https://a.example.com      | PUBLIC | PT2S  | {requests: 9, per: PT1S}
      GL002:HIGH   | /**                 | https://a.example.com      | PUBLIC | PT2S  | {requests: 9, per: PT1S}
      GL002:HIGH   | /{*path}            | https://a.example.com      | PUBLIC | PT2S  | {requests: 9, per: PT1S}
      GL002:HIGH   | /{tenant}/**        | https://a.example.com      | PUBLIC | PT2S  | {requests: 9, per: PT1S}
      GL002:HIGH   | /*/{*rest}          | https://a.example.com      | PUBLIC | PT2S  | {requests: 9, per: PT1S}
      GL002:HIGH   | /{x:.*}/**          | https://a.example.com      | PUBLIC | PT2S  | {requests: 9, per: PT1S}
                   | /shop/**            | https://a.example.com      | PUBLIC | PT2S  | {requests: 9, per: PT1S}
                   | /{x:shop}/**        | https://a.example.com      | PUBLIC | PT2S  | {requests: 9, per: PT1S}
                   | /**                 | https://a.example.com      | JWT    | PT2S  |
                   | /*                  | https://a.example.com      | PUBLIC | PT2S  | {requests: 9, per: PT1S}
      GL004:HIGH   | /a                  | http://a.example.com       | JWT    | PT2S  |
      GL004:MEDIUM | /a                  | http://8.8.8.8:80          | PUBLIC | PT2S  | {requests: 9, per: PT1S}
      GL004:HIGH   | /a                  | http://[2001:db8::1]       | JWT    | PT2S  |
                   | /a                  | http://orders              | JWT    | PT2S  |
                   | /a                  | http://orders.shop.svc.cluster.local:80 | JWT | PT2S |
                   | /a                  | http://10.1.2.3            | JWT    | PT2S  |
                   | /a                  | http://172.16.0.9          | JWT    | PT2S  |
                   | /a                  | http://[fd12::1]           | JWT    | PT2S  |
      GL005:HIGH   | /a                  | http://169.254.169.254     | JWT    | PT2S  |
      GL005:HIGH   | /a                  | http://2852039166          | JWT    | PT2S  |
      GL005:HIGH   | /a                  | http://[::ffff:169.254.169.254] | JWT | PT2S |
      GL005:HIGH   | /a                  | http://[fd00:ec2::254]     | JWT    | PT2S  |
      GL005:HIGH   | /a                  | http://100.100.100.200     | JWT    | PT2S  |
      GL005:HIGH   | /a                  | http://[fd20:ce::254]      | JWT    | PT2S  |
      GL005:HIGH   | /a                  | http://168.63.129.16       | JWT    | PT2S  |
      GL005:HIGH   | /a                  | http://instance-data       | JWT    | PT2S  |
      GL005:HIGH   | /a                  | http://instance-data.ec2.internal | JWT    | PT2S  |
      GL005:HIGH   | /a                  | http://Metadata.google.internal. | JWT | PT2S |
      GL006:HIGH   | /api/login          | https://a.example.com      | PUBLIC | PT2S  |
                   | /api/login          | https://a.example.com      | PUBLIC | PT2S  | {requests: 9, per: PT1M}
      GL007:MEDIUM | /a                  | https://a.example.com      | PUBLIC | PT2S  |
      GL008:LOW    | /a                  | https://a.example.com      | JWT    | PT31S |
                   | /a                  | https://a.example.com      | JWT    | PT30S |
      GL009:LOW    | /a                  | https://a.example.com      | JWT    | PT2S  | {requests: 101, per: PT1S}
                   | /a                  | https://a.example.com      | JWT    | PT2S  | {requests: 6000, per: PT1M}
                   | /a                  | https://a.example.com      | JWT    | PT2S  | {requests: 1, per: PT9999999H}
      GL010:LOW    | /a                  | http://localhost:8081      | JWT    | PT2S  |
      GL010:LOW    | /a                  | http://127.0.0.2           | JWT    | PT2S  |
      GL010:LOW    | /a                  | http://[::1]:81            | JWT    | PT2S  |
      GL010:LOW    | /a                  | http://0.0.0.0             | JWT    | PT2S  |
      """)
  void reportsExactlyWhatIsUnsafe(String expected, String path, String upstream, String auth, String timeout,
      String rateLimit) {
    var findings = review("routes: [{id: r, path: '%s', upstream: '%s', auth: %s, timeout: %s, rateLimit: %s}]"
        .formatted(path, upstream, auth, timeout, rateLimit));

    assertThat(findings).extracting(finding -> finding.ruleId() + ":" + finding.severity())
        .isEqualTo(expected == null ? List.of() : List.of(expected));
  }

  @Test
  void reportsARouteThatSkipsTheLoginOfALaterOne() {
    var findings = review(twoRoutes("/orders/**", "PUBLIC", "/orders/private", "JWT"));

    assertThat(findings).singleElement().satisfies(finding -> {
      assertThat(finding.ruleId()).isEqualTo("GL003");
      assertThat(finding.severity()).isEqualTo(Severity.HIGH);
      assertThat(finding.routeId()).isEqualTo("second");
      assertThat(finding.problem()).contains("first", "without a login");
    });
  }

  @Test
  void reportsARouteThatIsNeverUsed() {
    assertThat(review(twoRoutes("/a/**", "JWT", "/a/{id}", "JWT")))
        .extracting(Finding::ruleId, Finding::severity)
        .containsExactly(tuple("GL003", Severity.MEDIUM));
    assertThat(review(twoRoutes("/a/{id}", "JWT", "/a/**", "JWT"))).isEmpty();
  }

  @Test
  void findsNothingInTheExampleFile() throws IOException {
    assertThat(review(Files.readString(Path.of("../gatelyst.example.yml")))).isEmpty();
  }

  private static String twoRoutes(String path, String auth, String laterPath, String laterAuth) {
    return """
        routes:
          - {id: first, path: '%s', upstream: 'https://a.example.com', auth: %s, timeout: PT1S, rateLimit: %s}
          - {id: second, path: '%s', upstream: 'https://a.example.com', auth: %s, timeout: PT1S, rateLimit: %5$s}
        """.replace("%5$s", LIMIT).formatted(path, auth, LIMIT, laterPath, laterAuth);
  }

  private static List<Finding> review(String config) {
    return RuleReviewer.withStandardRules().review(new ConfigParser().parse(config));
  }
}
