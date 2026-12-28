package dev.gatelyst.cli;

/** The AI gave no usable answer. The message is shown to the user, so it must never contain the key. */
final class AiUnavailableException extends RuntimeException {

  private static final long serialVersionUID = 1L;

  AiUnavailableException(String message) {
    super(message);
  }

  AiUnavailableException(String message, Throwable cause) {
    super(message, cause);
  }
}
