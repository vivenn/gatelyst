package dev.gatelyst.core.log;

/** The names that the gateway writes the request log under, and that the report looks for. */
public final class RequestLog {

  public static final String LOGGER = "gatelyst.access";
  /** A Redis stream. Several copies of the gateway write to the same one. */
  public static final String REDIS_STREAM = "gatelyst:requests";
  public static final String REDIS_FIELD = "line";

  private RequestLog() {}
}
