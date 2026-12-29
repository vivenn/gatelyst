package dev.gatelyst.gateway.observability;

import ch.qos.logback.classic.Logger;
import io.micrometer.core.instrument.FunctionCounter;
import io.micrometer.core.instrument.MeterRegistry;
import io.micrometer.core.instrument.binder.MeterBinder;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;

/** Shows when the log is incomplete. */
@Component
class LogMetrics implements MeterBinder {

  @Override
  public void bindTo(MeterRegistry registry) {
    var root = (Logger) LoggerFactory.getLogger(org.slf4j.Logger.ROOT_LOGGER_NAME);
    // Missing when someone runs the gateway with their own logging configuration.
    if (root.getAppender(NonBlockingLog.NAME) instanceof NonBlockingLog log) {
      FunctionCounter.builder("gatelyst.log.lines.dropped", log, NonBlockingLog::droppedLines)
          .description("Log lines lost because the log output was too slow")
          .register(registry);
    }
  }
}
