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

  static String escape(String text) {
    return text.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;").replace("\"", "&quot;").replace("'", "&#39;");
  }
}
