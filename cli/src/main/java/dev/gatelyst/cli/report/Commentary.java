package dev.gatelyst.cli.report;

import java.util.List;

/** What an AI wrote about the numbers. */
public record Commentary(String model, List<Paragraph> paragraphs, List<String> improvements) {

  /** @param unknownNumbers numbers in the text that the AI was never given, so it may have made them up */
  public record Paragraph(String title, String text, List<String> unknownNumbers) {}
}
