package dev.gatelyst.core.review.rules;

import java.net.Inet6Address;
import java.net.InetAddress;
import java.net.URI;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import java.util.Set;

/** Says where an upstream lives, from its address alone. It never asks DNS. */
final class Hosts {

  private static final Set<String> METADATA_NAMES = Set.of("metadata", "metadata.google.internal");
  /** The addresses outside the link-local range that AWS (IPv6) and Alibaba Cloud use. */
  private static final Set<InetAddress> METADATA_ADDRESSES =
      Set.of(InetAddress.ofLiteral("fd00:ec2::254"), InetAddress.ofLiteral("100.100.100.200"));
  private static final List<String> PRIVATE_ENDINGS =
      List.of(".localhost", ".local", ".internal", ".svc", ".lan", ".home.arpa");

  private Hosts() {}

  static boolean isThisMachine(URI upstream) {
    String name = name(upstream);
    return name.equals("localhost") || name.endsWith(".localhost")
        || address(name).filter(ip -> ip.isLoopbackAddress() || ip.isAnyLocalAddress()).isPresent();
  }

  /** The address where cloud servers get their own passwords. */
  static boolean isCloudMetadata(URI upstream) {
    String name = name(upstream);
    return METADATA_NAMES.contains(name)
        || address(name).filter(ip -> ip.isLinkLocalAddress() || METADATA_ADDRESSES.contains(ip)).isPresent();
  }

  /** Names without a dot only work inside a private network, such as Docker or Kubernetes. */
  static boolean isPrivateNetwork(URI upstream) {
    String name = name(upstream);
    return address(name).map(Hosts::isPrivate)
        .orElseGet(() -> !name.contains(".") || PRIVATE_ENDINGS.stream().anyMatch(name::endsWith));
  }

  private static boolean isPrivate(InetAddress ip) {
    boolean uniqueLocal = ip instanceof Inet6Address && (ip.getAddress()[0] & 0xfe) == 0xfc;
    return uniqueLocal || ip.isSiteLocalAddress() || ip.isLoopbackAddress() || ip.isLinkLocalAddress();
  }

  private static Optional<InetAddress> address(String name) {
    try {
      return Optional.of(InetAddress.ofLiteral(name));
    } catch (IllegalArgumentException e) {
      return Optional.empty();
    }
  }

  private static String name(URI upstream) {
    String host = upstream.getHost().toLowerCase(Locale.ROOT);
    return host.endsWith(".") ? host.substring(0, host.length() - 1) : host;
  }
}
