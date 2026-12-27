package dev.gatelyst.core.config;

import java.util.List;

/** The configuration cannot be used. The message lists every problem found. */
public class InvalidConfigException extends RuntimeException {

  private static final long serialVersionUID = 1L;

  public InvalidConfigException(List<String> problems) {
    super(String.join("; ", problems));
  }

  public InvalidConfigException(String problem, Throwable cause) {
    super(problem, cause);
  }
}
