package dev.gatelyst.cli.report;

import java.util.List;
import java.util.Locale;
import java.util.stream.Collectors;
import java.util.stream.Stream;

/** Small pieces of a web page. */
final class Html {

  private Html() {}

  static String table(List<String> titles, Stream<List<String>> rows) {
    return "<div class=\"wide\"><table><tr>" + cells("th", titles) + "</tr>"
        + rows.map(row -> "<tr>" + cells("td", row) + "</tr>").collect(Collectors.joining()) + "</table></div>";
  }

  /** Everything in a table goes through here, so nothing from the log can become part of the page. */
  private static String cells(String tag, List<String> texts) {
    return texts.stream().map(text -> "<" + tag + ">" + escape(text) + "</" + tag + ">").collect(Collectors.joining());
  }

  static String number(long number) {
    return String.format(Locale.ROOT, "%,d", number);
  }

  /** Rounds towards the bad news: 99.996% must not look like 100%, nor a few failures like none. */
  static String share(long part, long whole) {
    if (part == 0 || part == whole) {
      return part == 0 ? "0%" : "100%";
    }
    double percent = 100.0 * part / whole;
    return percent < 0.01 ? "under 0.01%" : percent > 99.99 ? "over 99.99%" : String.format(Locale.ROOT, "%.2f%%", percent);
  }

  static String duration(int milliseconds) {
    if (milliseconds == Integer.MAX_VALUE) {
      return "over 1 min";
    }
    return milliseconds < 1_000 ? milliseconds + " ms"
        : String.format(Locale.ROOT, "%.1f s", milliseconds / 1_000.0);
  }

  static String escape(String text) {
    return text.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;").replace("\"", "&quot;").replace("'", "&#39;");
  }
}
