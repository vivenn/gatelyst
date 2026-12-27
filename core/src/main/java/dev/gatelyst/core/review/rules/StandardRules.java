package dev.gatelyst.core.review.rules;

import dev.gatelyst.core.review.Rule;
import java.util.List;

/** Every rule that Gatelyst brings along. Ids are never reused, because people refer to them. */
public final class StandardRules {

  private StandardRules() {}

  public static List<Rule> all() {
    return List.of(
        new PublicAdminPathRule(),
        new PublicCatchAllRule(),
        new UnreachableRouteRule(),
        new UnencryptedUpstreamRule(),
        new CloudMetadataUpstreamRule(),
        new UnlimitedLoginPathRule(),
        new UnlimitedPublicRouteRule(),
        new LongTimeoutRule(),
        new LooseRateLimitRule(),
        new LocalhostUpstreamRule());
  }
}
