package dev.gatelyst.cli;

import java.util.HashMap;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

/** What the user typed. The AI options are null when they were left out. */
record Arguments(String file, FailOn failOn, String ai, String aiUrl, String aiModel) {

  static final String USAGE = """
      Usage: gatelyst check <routes file> [--fail-on=high|medium|low|never]
                            [--ai=anthropic|openai [--ai-model=<model>] [--ai-url=<address>]]

      --ai sends your routes to that AI provider and adds its advice. It needs ANTHROPIC_API_KEY or OPENAI_API_KEY.
      Without --ai, nothing leaves your machine.

      Exit code: 0 nothing found, 1 something found at or above the --fail-on level (default: high),
      2 the file could not be checked. Advice from the AI never changes it.

             gatelyst report <folder> [<log file>...] [--period=day|week|month] [--day=2026-12-28]
                              [--zone=Europe/Berlin]
                              [--ai=anthropic|openai [--ai-model=<model>] [--ai-url=<address>]]

      Adds the gateway's logs to the folder and writes a report there: one day, or the 7 or
      30 days up to that day, compared with the time before. Without --day, it uses the newest day.
      Use - to read the log from another program, and redis to read it from the Redis named in
      GATELYST_LOG_REDIS_URI. --ai sends the numbers, but no addresses or route names, to
      that AI provider and adds its summary.""";
  private static final Set<String> OPTIONS = Set.of("--fail-on", "--ai", "--ai-url", "--ai-model");

  static Arguments parse(String... args) {
    if (args.length == 0 || !args[0].equals("check")) {
      throw new UsageException("Unknown command");
    }
    String file = null;
    Map<String, String> options = new HashMap<>();
    for (int i = 1; i < args.length; i++) {
      String[] option = args[i].split("=", 2);
      if (option.length == 2 && OPTIONS.contains(option[0]) && !option[1].isBlank()) {
        options.put(option[0], option[1]);
      } else if (args[i].startsWith("-") || file != null) {
        throw new UsageException("Unknown argument: " + args[i]);
      } else {
        file = args[i];
      }
    }
    if (file == null) {
      throw new UsageException("Which file?");
    }
    return new Arguments(file, failOn(options.getOrDefault("--fail-on", "high")),
        options.get("--ai"), options.get("--ai-url"), options.get("--ai-model"));
  }

  private static FailOn failOn(String level) {
    try {
      return FailOn.valueOf(level.toUpperCase(Locale.ROOT));
    } catch (IllegalArgumentException e) {
      throw new UsageException("Unknown level: " + level);
    }
  }
}
