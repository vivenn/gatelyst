package dev.gatelyst.gateway.observability;

import dev.gatelyst.gateway.traffic.WarmUp;
import io.micrometer.common.KeyValue;
import io.micrometer.observation.ObservationFilter;
import io.micrometer.tracing.exporter.SpanExportingPredicate;
import io.opentelemetry.sdk.trace.samplers.Sampler;
import java.util.stream.Stream;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

@Configuration(proxyBeanMethods = false)
class TracingConfiguration {

  private static final String UPSTREAM_URL = "http.uri";
  private static final String REQUEST_PATH = "http.url";

  /**
   * Decides which requests are traced. By default, OpenTelemetry records every request whose client asks for it,
   * which would let anyone switch on tracing for all of their requests.
   */
  @Bean
  Sampler sampler(@Value("${management.tracing.sampling.probability:0.1}") double probability) {
    Sampler random = new RandomSampler(probability);
    return Sampler.parentBasedBuilder(random).setRemoteParentSampled(random).setRemoteParentNotSampled(random).build();
  }

  /** Query strings can hold secrets, so traces leave them out, like the access log does. */
  @Bean
  ObservationFilter queryStringRemover() {
    return context -> {
      KeyValue url = context.getHighCardinalityKeyValue(UPSTREAM_URL);
      return url == null ? context
          : context.addHighCardinalityKeyValue(KeyValue.of(UPSTREAM_URL, withoutQuery(url.getValue())));
    };
  }

  /** The practice requests at startup would only hide the real ones. */
  @Bean
  SpanExportingPredicate warmUpRemover() {
    return span -> Stream.of(REQUEST_PATH, UPSTREAM_URL)
        .map(tag -> span.getTags().getOrDefault(tag, ""))
        .noneMatch(url -> withoutQuery(url).contains("/" + WarmUp.ROUTE_ID + "-"));
  }

  private static String withoutQuery(String url) {
    int query = url.indexOf('?');
    return query < 0 ? url : url.substring(0, query);
  }
}
