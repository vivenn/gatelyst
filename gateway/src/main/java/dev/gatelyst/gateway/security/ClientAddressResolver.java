package dev.gatelyst.gateway.security;

import dev.gatelyst.gateway.config.GatelystProperties;
import io.netty.handler.ipfilter.IpFilterRuleType;
import io.netty.handler.ipfilter.IpSubnetFilterRule;
import io.netty.util.NetUtil;
import java.net.Inet6Address;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import org.springframework.http.server.reactive.ServerHttpRequest;
import org.springframework.stereotype.Component;

/** Works out who really sent a request, even behind load balancers. */
@Component
public class ClientAddressResolver {

  static final String FORWARDED_FOR = "X-Forwarded-For";
  private static final int IPV6_BYTES = 16;
  private static final int IPV6_NETWORK_BYTES = 8;

  private final List<IpSubnetFilterRule> trustedProxies;

  ClientAddressResolver(GatelystProperties properties) {
    this.trustedProxies = properties.trustedProxies().stream().map(ClientAddressResolver::subnet).toList();
  }

  public String clientAddress(ServerHttpRequest request) {
    return addressChain(request).getFirst();
  }

  /**
   * The address to count a client by. One IPv6 customer usually gets a whole /64 network, and could otherwise
   * use a new address for every request.
   */
  public String clientNetwork(ServerHttpRequest request) {
    String address = clientAddress(request);
    if (NetUtil.createInetAddressFromIpAddressString(address) instanceof Inet6Address ipv6) {
      byte[] network = Arrays.copyOf(Arrays.copyOf(ipv6.getAddress(), IPV6_NETWORK_BYTES), IPV6_BYTES);
      return NetUtil.bytesToIpAddress(network) + "/64";
    }
    return address;
  }

  /**
   * The client first, then each trusted proxy. Only trusted proxies are believed, so the header is read
   * from the right and everything left of the first unknown address is dropped.
   */
  List<String> addressChain(ServerHttpRequest request) {
    InetSocketAddress peer = request.getRemoteAddress();
    if (peer == null || peer.getAddress() == null) {
      return List.of("unknown");
    }
    List<String> chain = new ArrayList<>();
    chain.addFirst(peer.getAddress().getHostAddress());
    InetAddress current = peer.getAddress();
    for (String claimed : claimedAddresses(request).reversed()) {
      if (!isTrusted(current)) {
        break;
      }
      current = NetUtil.createInetAddressFromIpAddressString(claimed);
      if (current == null) {
        break;
      }
      chain.addFirst(current.getHostAddress());
    }
    return chain;
  }

  boolean isFromTrustedProxy(ServerHttpRequest request) {
    InetSocketAddress peer = request.getRemoteAddress();
    return peer != null && peer.getAddress() != null && isTrusted(peer.getAddress());
  }

  private boolean isTrusted(InetAddress address) {
    return trustedProxies.stream().anyMatch(subnet -> subnet.matches(new InetSocketAddress(address, 0)));
  }

  private static List<String> claimedAddresses(ServerHttpRequest request) {
    return request.getHeaders().getOrEmpty(FORWARDED_FOR).stream()
        .flatMap(value -> Arrays.stream(value.split(",")))
        .map(String::trim)
        .toList();
  }

  private static IpSubnetFilterRule subnet(String cidr) {
    try {
      return new IpSubnetFilterRule(cidr, IpFilterRuleType.ACCEPT);
    } catch (RuntimeException e) {
      throw new IllegalArgumentException("gatelyst.trusted-proxies needs ranges like 10.0.0.0/8, not: " + cidr, e);
    }
  }
}
