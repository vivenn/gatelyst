package dev.gatelyst.cli;

import java.util.Locale;

/** What the user typed. */
record Arguments(String file, FailOn failOn) {

  static final String USAGE = """
      Usage: gatelyst check <routes file> [--fail-on=high|medium|low|never]

      Exit code: 0 nothing found, 1 something found at or above the --fail-on level (default: high),
      2 the file could not be checked""";
  private static final String FAIL_ON = "--fail-on=";

  static Arguments parse(String... args) {
    if (args.length == 0 || !args[0].equals("check")) {
      throw new UsageException("Unknown command");
    }
    String file = null;
    FailOn failOn = FailOn.HIGH;
    for (int i = 1; i < args.length; i++) {
      if (args[i].startsWith(FAIL_ON)) {
        failOn = failOn(args[i].substring(FAIL_ON.length()));
      } else if (args[i].startsWith("-") || file != null) {
        throw new UsageException("Unknown argument: " + args[i]);
      } else {
        file = args[i];
      }
    }
    if (file == null) {
      throw new UsageException("Which file?");
    }
    return new Arguments(file, failOn);
  }

  private static FailOn failOn(String level) {
    try {
      return FailOn.valueOf(level.toUpperCase(Locale.ROOT));
    } catch (IllegalArgumentException e) {
      throw new UsageException("Unknown level: " + level);
    }
  }
}
