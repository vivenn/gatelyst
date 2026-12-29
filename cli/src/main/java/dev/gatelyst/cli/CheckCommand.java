package dev.gatelyst.cli;

import dev.gatelyst.core.config.ConfigParser;
import dev.gatelyst.core.config.GatewayConfig;
import dev.gatelyst.core.config.InvalidConfigException;
import dev.gatelyst.core.review.Finding;
import dev.gatelyst.core.review.RuleReviewer;
import java.io.IOException;
import java.io.PrintStream;
import java.nio.file.Files;
import java.nio.file.InvalidPathException;
import java.nio.file.NoSuchFileException;
import java.nio.file.Path;
import java.util.List;
import java.util.Optional;
import java.util.function.UnaryOperator;

/** Reads a routes file, prints what is unsafe, and tells scripts through the exit code whether to stop. */
final class CheckCommand {

  static final int OK = 0;
  static final int UNSAFE = 1;
  static final int CANNOT_CHECK = 2;

  private final PrintStream out;
  private final PrintStream err;
  private final UnaryOperator<String> environment;

  CheckCommand(PrintStream out, PrintStream err, UnaryOperator<String> environment) {
    this.out = out;
    this.err = err;
    this.environment = environment;
  }

  int run(String... args) {
    try {
      Arguments arguments = Arguments.parse(args);
      Optional<AiSettings> ai = AiSettings.from(arguments.ai(), arguments.aiUrl(), arguments.aiModel(), environment);
      GatewayConfig config = new ConfigParser().parse(Files.readString(Path.of(arguments.file())));
      List<Finding> findings = RuleReviewer.withStandardRules().review(config);
      new ReportWriter(out).write(arguments.file(), findings);
      ai.ifPresent(settings -> advise(settings, config));
      return findings.stream().anyMatch(arguments.failOn()::includes) ? UNSAFE : OK;
    } catch (UsageException e) {
      err.println(e.getMessage());
      err.println(Arguments.USAGE);
    } catch (InvalidConfigException e) {
      err.println("The gateway would refuse this file: " + ReportWriter.printable(e.getMessage()));
    } catch (NoSuchFileException e) {
      err.println("There is no file " + ReportWriter.printable(e.getFile()));
    } catch (IOException | InvalidPathException e) {
      err.println("Cannot read the file: " + ReportWriter.printable(e.toString()));
    }
    return CANNOT_CHECK;
  }

  /** Advice is an extra: without it, the result of the rules still stands. */
  private void advise(AiSettings settings, GatewayConfig config) {
    err.println("Sending the routes to " + ReportWriter.printable(settings.toString()));
    try {
      new ReportWriter(out).writeAdvice(new AiReviewer(new AiClient(settings)).review(config));
    } catch (AiUnavailableException e) {
      err.println("No advice from the AI: " + ReportWriter.printable(e.getMessage()));
    }
  }
}
