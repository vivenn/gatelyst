package dev.gatelyst.core.config;

import java.net.URI;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;

/**
 * Sends requests that match a path to one upstream service.
 *
 * @param rateLimit null when the route has no limit
 */
public record Route(String id, String path, URI upstream, Auth auth, Duration timeout, RateLimit rateLimit) {

  private static final Set<String> SCHEMES = Set.of("http", "https");

  List<String> problems() {
    List<String> problems = new ArrayList<>();
    if (id == null || id.isBlank()) {
      problems.add("id is required");
    }
    if (path == null || !path.startsWith("/")) {
      problems.add("path must start with /");
    }
    if (!isServiceAddress(upstream)) {
      problems.add("upstream must look like https://host or https://host:port");
    }
    if (auth == null) {
      problems.add("auth is required (JWT, or PUBLIC to allow everyone)");
    }
    if (timeout == null || !timeout.isPositive()) {
      problems.add("timeout is required and must be above zero, for example PT2S");
    }
    if (rateLimit != null && !rateLimit.isUsable()) {
      problems.add("rateLimit needs requests above zero and a period, for example {requests: 100, per: PT1M}");
    }
    return problems;
  }

  /** Paths and credentials are refused because the gateway would silently ignore them. */
  private static boolean isServiceAddress(URI uri) {
    return uri != null
        && uri.getScheme() != null
        && SCHEMES.contains(uri.getScheme())
        && uri.getHost() != null
        && uri.getUserInfo() == null
        && (uri.getPath().isEmpty() || uri.getPath().equals("/"))
        && uri.getQuery() == null
        && uri.getFragment() == null;
  }
}
