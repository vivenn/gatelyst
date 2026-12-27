package dev.gatelyst.gateway.observability;

import io.opentelemetry.sdk.trace.samplers.Sampler;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

@Configuration(proxyBeanMethods = false)
class TracingConfiguration {

  /**
   * Decides which requests are traced. By default, OpenTelemetry records every request whose client asks for it,
   * which would let anyone switch on tracing for all of their requests.
   */
  @Bean
  Sampler sampler(@Value("${management.tracing.sampling.probability:0.1}") double probability) {
    Sampler random = new RandomSampler(probability);
    return Sampler.parentBasedBuilder(random).setRemoteParentSampled(random).setRemoteParentNotSampled(random).build();
  }
}
