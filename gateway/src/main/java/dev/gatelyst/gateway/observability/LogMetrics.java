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

  static final String DROPPED = "gatelyst.log.lines.dropped";
  static final String DROPPED_DESCRIPTION = "Log lines lost because the log output was too slow or unreachable";
  static final String OUTPUT = "output";

  @Override
  public void bindTo(MeterRegistry registry) {
    var root = (Logger) LoggerFactory.getLogger(org.slf4j.Logger.ROOT_LOGGER_NAME);
    // Missing when someone runs the gateway with their own logging configuration.
    if (root.getAppender(NonBlockingLog.NAME) instanceof NonBlockingLog log) {
      FunctionCounter.builder(DROPPED, log, NonBlockingLog::droppedLines)
          .description(DROPPED_DESCRIPTION)
          .tag(OUTPUT, "console")
          .register(registry);
    }
  }
}
