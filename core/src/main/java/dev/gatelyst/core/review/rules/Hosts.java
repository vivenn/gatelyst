package dev.gatelyst.core.review.rules;

import java.net.Inet6Address;
import java.net.InetAddress;
import java.net.URI;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import java.util.Set;
import java.util.stream.Collectors;
import java.util.stream.Stream;

/** Says where an upstream lives, from its address alone. It never asks DNS. */
public final class Hosts {

  private static final Set<String> METADATA_NAMES = Set.of("metadata", "metadata.google.internal",
      "instance-data", "instance-data.ec2.internal");
  /** Outside the link-local range: AWS and Google Cloud with IPv6, Alibaba Cloud, Azure. */
  private static final Set<InetAddress> METADATA_ADDRESSES =
      Stream.of("fd00:ec2::254", "fd20:ce::254", "100.100.100.200", "168.63.129.16")
          .map(InetAddress::ofLiteral).collect(Collectors.toUnmodifiableSet());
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
  public static boolean isPrivateNetwork(URI upstream) {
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
