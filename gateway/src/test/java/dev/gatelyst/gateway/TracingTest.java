package dev.gatelyst.gateway;

import static org.assertj.core.api.Assertions.assertThat;
import static org.awaitility.Awaitility.await;

import dev.gatelyst.gateway.traffic.WarmUp;
import io.opentelemetry.sdk.common.CompletableResultCode;
import io.opentelemetry.sdk.trace.data.SpanData;
import io.opentelemetry.sdk.trace.export.SpanExporter;
import java.time.Duration;
import java.util.Collection;
import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;
import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.test.context.TestPropertySource;

@TestPropertySource(properties = {"management.tracing.sampling.probability=1.0", "gatelyst.warm-up=500ms"})
class TracingTest extends GatewayTestSupport {

  private static final List<SpanData> SPANS = new CopyOnWriteArrayList<>();

  @TestConfiguration
  static class Exporter {

    @Bean
    SpanExporter spanExporter() {
      return new SpanExporter() {
        @Override
        public CompletableResultCode export(Collection<SpanData> spans) {
          SPANS.addAll(spans);
          return CompletableResultCode.ofSuccess();
        }

        @Override
        public CompletableResultCode flush() {
          return CompletableResultCode.ofSuccess();
        }

        @Override
        public CompletableResultCode shutdown() {
          return CompletableResultCode.ofSuccess();
        }
      };
    }
  }

  @Test
  void tracesRequestsWithoutSecretsOrNoise() {
    get("/open/traced?key=query-secret", "Authorization", "Bearer header-secret");

    get("/open/gatelyst-warm-up-fake");

    // One span for the request and one for the call to the upstream.
    await().atMost(Duration.ofSeconds(15)).until(() -> spansWith("/open/traced") == 2);
    await().untilAsserted(() -> assertThat(spansWith("/open/gatelyst-warm-up-fake")).isEqualTo(2));
    assertThat(SPANS.toString()).doesNotContain("query-secret", "header-secret", WarmUp.PATH, "configFileLoader");
  }

  private static long spansWith(String text) {
    return SPANS.stream().filter(span -> span.toString().contains(text)).count();
  }
}
