package dev.gatelyst.cli.report;

import java.util.stream.Collectors;

/** The part of the report that an AI wrote. It always says so. */
final class CommentarySection {

  private CommentarySection() {}

  static String render(Commentary commentary) {
    String improvements = commentary.improvements().isEmpty() ? ""
        : "<h3>Possible improvements</h3><p class=\"scale\">Check each one before you change anything.</p><ul>"
            + commentary.improvements().stream().map(text -> "<li>" + Html.escape(text) + "</li>")
                .collect(Collectors.joining()) + "</ul>";
    return """
        <section><h2>In short</h2><p class="scale">Written by an AI (%s) from the numbers below. It can be wrong.</p>
        %s%s</section>""".formatted(Html.escape(commentary.model()),
        commentary.paragraphs().stream().map(CommentarySection::paragraph).collect(Collectors.joining()), improvements);
  }

  private static String paragraph(Commentary.Paragraph paragraph) {
    String warning = paragraph.unknownNumbers().isEmpty() ? ""
        : "<p class=\"likely\">&#9650; Check this part: the AI was not given " + Html.escape(
            String.join(", ", paragraph.unknownNumbers())) + "</p>";
    return "<h3>" + Html.escape(paragraph.title()) + "</h3><p>" + Html.escape(paragraph.text()) + "</p>" + warning;
  }
}
