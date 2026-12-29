package dev.gatelyst.cli.report;

import java.util.List;
import java.util.Locale;
import java.util.Optional;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** Paths that say something about what a client wants. */
final class KnownPaths {

  /** Without "token" and "session": an app whose login ran out can ask for those again and again. */
  private static final Set<String> LOGIN_WORDS =
      Set.of("login", "signin", "sign-in", "logon", "authenticate", "otp", "mfa");
  /** Files that hold passwords, keys or source code. */
  private static final List<String> SECRETS =
      List.of("/.env", "/.git/", "/.aws/", "/.ssh/", "/.svn/", "/.htpasswd", "/id_rsa");
  /** Asked for by programs that try the same list on every server. */
  private static final List<String> PROBES = List.of("../", "..%2f", "%2e%2e", "..;/", "/etc/passwd", "/wp-login.php",
      "/wp-admin", "/xmlrpc.php", "/phpmyadmin", "/phpunit", "/cgi-bin/", "/boaform", "/hnap1", "/server-status",
      "/geoserver", "/solr/", "/.vscode/", "/.ds_store");

  private static final Pattern ENCODED = Pattern.compile("%([0-9a-fA-F]{2})");

  private KnownPaths() {}

  static boolean isLogin(String path) {
    String plain = decoded(path).replaceAll(";[^/]*", "").replaceAll("/+$", "");
    return LOGIN_WORDS.contains(plain.substring(plain.lastIndexOf('/') + 1));
  }

  static Optional<String> secret(String path) {
    return find(SECRETS, path);
  }

  static Optional<String> probe(String path) {
    return secret(path).or(() -> find(PROBES, path));
  }

  private static Optional<String> find(List<String> known, String path) {
    String asSent = path.toLowerCase(Locale.ROOT);
    String decoded = decoded(path);
    return known.stream().filter(part -> asSent.contains(part) || decoded.contains(part)).findFirst();
  }

  /** In lower case, and as a service would read it: {@code /%65nv} is {@code /env}. */
  private static String decoded(String path) {
    return ENCODED.matcher(path)
        .replaceAll(match -> Matcher.quoteReplacement(String.valueOf((char) Integer.parseInt(match.group(1), 16))))
        .toLowerCase(Locale.ROOT);
  }
}
