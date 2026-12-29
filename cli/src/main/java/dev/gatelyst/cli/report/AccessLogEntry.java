package dev.gatelyst.cli.report;

import java.time.DateTimeException;
import java.time.Instant;
import java.util.Optional;
import tools.jackson.core.JacksonException;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/** One request, as the gateway logged it. */
record AccessLogEntry(Instant time, String client, String method, String path, String route, int status, long milliseconds) {

  private static final JsonMapper JSON = new JsonMapper();
  private static final String LOGGER = "gatelyst.access";

  /** The same log also holds other messages. They are not requests, and not broken either. */
  static boolean isRequest(String line) {
    return line.contains("\"" + LOGGER + "\"");
  }

  /** Empty when the line is damaged, for example cut off by a crash. */
  static Optional<AccessLogEntry> parse(String line) {
    try {
      JsonNode json = JSON.readTree(line);
      return Optional.of(new AccessLogEntry(Instant.parse(json.required("@timestamp").stringValue()),
          json.required("client").stringValue(), json.required("method").stringValue(),
          json.required("path").stringValue(), json.required("route").stringValue(),
          json.required("status").intValue(), json.required("ms").longValue()));
    } catch (JacksonException | DateTimeException e) {
      return Optional.empty();
    }
  }
}
