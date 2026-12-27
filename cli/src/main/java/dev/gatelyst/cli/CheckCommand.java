package dev.gatelyst.cli;

import dev.gatelyst.core.config.ConfigParser;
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

/** Reads a routes file, prints what is unsafe, and tells scripts through the exit code whether to stop. */
final class CheckCommand {

  static final int OK = 0;
  static final int UNSAFE = 1;
  static final int CANNOT_CHECK = 2;

  private final PrintStream out;
  private final PrintStream err;

  CheckCommand(PrintStream out, PrintStream err) {
    this.out = out;
    this.err = err;
  }

  int run(String... args) {
    try {
      Arguments arguments = Arguments.parse(args);
      List<Finding> findings = review(arguments.file());
      new ReportWriter(out).write(arguments.file(), findings);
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

  private static List<Finding> review(String file) throws IOException {
    return RuleReviewer.withStandardRules().review(new ConfigParser().parse(Files.readString(Path.of(file))));
  }
}
