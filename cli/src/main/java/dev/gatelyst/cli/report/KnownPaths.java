package dev.gatelyst.cli.report;

import java.util.List;
import java.util.Locale;
import java.util.Optional;
import java.util.Set;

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

  private KnownPaths() {}

  static boolean isLogin(String path) {
    return LOGIN_WORDS.contains(path.substring(path.lastIndexOf('/') + 1).toLowerCase(Locale.ROOT));
  }

  static Optional<String> secret(String path) {
    return find(SECRETS, path);
  }

  static Optional<String> probe(String path) {
    return secret(path).or(() -> find(PROBES, path));
  }

  private static Optional<String> find(List<String> known, String path) {
    String lowerCase = path.toLowerCase(Locale.ROOT);
    return known.stream().filter(lowerCase::contains).findFirst();
  }
}
