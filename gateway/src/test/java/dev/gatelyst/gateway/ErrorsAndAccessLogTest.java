package dev.gatelyst.gateway;

import static org.assertj.core.api.Assertions.assertThat;
import static org.awaitility.Awaitility.await;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;

@ExtendWith(OutputCaptureExtension.class)
class ErrorsAndAccessLogTest extends GatewayTestSupport {

  @ParameterizedTest
  @CsvSource({
      "/open/ok, 200, open", "/private/x, 401, private", "/nowhere, 404, none",
      "/down, 502, down", "/slow, 504, slow", "/open/%2e%2e/x, 400, none"})
  void logsEveryRequestWithItsTrace(String path, int status, String route, CapturedOutput output) {
    assertThat(get(path).statusCode()).isEqualTo(status);

    await().untilAsserted(() -> assertThat(output.getOut().lines()).anySatisfy(line -> assertThat(line)
        .contains("gatelyst.access", "\"path\":\"" + path + "\"", "\"status\":" + status,
            "\"route\":\"" + route + "\"", "\"client\":\"127.0.0.1\"", "traceId")));
  }

  @Test
  void aLongPathOrMethodCannotFillTheLog(CapturedOutput output) throws Exception {
    String path = "/open/" + "a".repeat(3_000) + "/.env";
    var request = HttpRequest.newBuilder(URI.create("http://127.0.0.1:" + port + path))
        .method("M".repeat(500), HttpRequest.BodyPublishers.noBody()).build();
    try (var http = HttpClient.newHttpClient()) {
      http.send(request, HttpResponse.BodyHandlers.discarding());
    }

    // Both ends are kept, so the report still recognises what the client was after.
    await().untilAsserted(() -> assertThat(output.getOut().lines()).anySatisfy(line -> assertThat(line)
        .contains("gatelyst.access", "/open/aaa", "aaa/.env").hasSizeLessThan(1_100)));
  }

  @Test
  void errorsShareOneFormatAndHideInternalDetails() {
    var response = get("/down");

    assertThat(response.headers().firstValue("Content-Type")).hasValue("application/problem+json");
    assertThat(response.body()).contains("\"status\":502", "\"title\":\"Bad Gateway\"")
        .doesNotContain("127.0.0.1", "Exception", "refused");
  }

  @Test
  void neverLogsQueryStringsOrTokens(CapturedOutput output) {
    get("/open/quiet?key=query-secret", "Authorization", "Bearer header-secret");
    get("/private/quiet?key=query-secret", "Authorization", "Bearer header-secret");

    await().until(() -> output.getOut().contains("/private/quiet"));
    assertThat(output.getAll()).doesNotContain("query-secret", "header-secret");
  }
}
