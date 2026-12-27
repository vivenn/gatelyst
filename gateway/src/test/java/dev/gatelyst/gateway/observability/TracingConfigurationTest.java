package dev.gatelyst.gateway.observability;

import static org.assertj.core.api.Assertions.assertThat;

import io.opentelemetry.api.common.Attributes;
import io.opentelemetry.api.trace.Span;
import io.opentelemetry.api.trace.SpanContext;
import io.opentelemetry.api.trace.SpanKind;
import io.opentelemetry.api.trace.TraceFlags;
import io.opentelemetry.api.trace.TraceState;
import io.opentelemetry.context.Context;
import io.opentelemetry.sdk.trace.samplers.SamplingDecision;
import java.util.List;
import java.util.stream.IntStream;
import org.junit.jupiter.api.Test;

class TracingConfigurationTest {

  /** OpenTelemetry's own ratio sampler always records this id. */
  private static final String TRACE_ID = "00000000000000000000000000000001";

  @Test
  void clientsCannotSwitchOnTracing() {
    var client = SpanContext.createFromRemoteParent(TRACE_ID, "1111111111111111", TraceFlags.getSampled(),
        TraceState.getDefault());

    var context = Context.root().with(Span.wrap(client));
    var sampler = new TracingConfiguration().sampler(0.1);

    long traced = IntStream.range(0, 1_000)
        .mapToObj(i -> sampler.shouldSample(context, TRACE_ID, "request", SpanKind.SERVER, Attributes.empty(),
            List.of()))
        .filter(result -> result.getDecision() == SamplingDecision.RECORD_AND_SAMPLE)
        .count();

    assertThat(traced).isBetween(20L, 250L);
  }
}
