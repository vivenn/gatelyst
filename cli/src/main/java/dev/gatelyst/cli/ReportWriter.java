package dev.gatelyst.cli;

import dev.gatelyst.core.review.Finding;
import dev.gatelyst.core.review.Severity;
import java.io.PrintStream;
import java.util.Arrays;
import java.util.List;
import java.util.Locale;
import java.util.stream.Collectors;

/** Prints findings for people. */
final class ReportWriter {

  private final PrintStream out;

  ReportWriter(PrintStream out) {
    this.out = out;
  }

  void write(String file, List<Finding> findings) {
    for (Finding finding : findings) {
      out.printf("%-6s %s  route \"%s\"%n", finding.severity(), finding.ruleId(), printable(finding.routeId()));
      out.printf("  %s%n", printable(finding.problem()));
      out.printf("  Fix: %s%n%n", printable(finding.fix()));
    }
    out.println(printable(file) + ": " + (findings.isEmpty() ? "nothing unsafe found" : summary(findings)));
  }

  void writeAdvice(List<Advice> advice) {
    out.println();
    out.println(advice.isEmpty() ? "The AI has nothing to add." : "Advice from the AI. It can be wrong, so check it:");
    for (Advice item : advice) {
      out.printf("%nAI  route \"%s\"%n", printable(item.routeId()));
      out.printf("  %s%n", printable(item.problem()));
      out.printf("  Fix: %s%n", printable(item.fix()));
      if (item.opensRoute()) {
        out.println("  CAREFUL: this change could let more people in. Check who may call each route afterwards.");
      }
    }
  }

  private static String summary(List<Finding> findings) {
    return Arrays.stream(Severity.values())
        .map(severity -> findings.stream().filter(finding -> finding.severity() == severity).count()
            + " " + severity.name().toLowerCase(Locale.ROOT))
        .collect(Collectors.joining(", "));
  }

  /** The file may come from a stranger's pull request, and control characters could fake lines or colours. */
  static String printable(String text) {
    return text.replaceAll("[\\p{Cntrl}\\p{Cf}\\u2028\\u2029]", "?");
  }
}
