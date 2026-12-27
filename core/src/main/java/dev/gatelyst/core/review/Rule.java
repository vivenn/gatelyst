package dev.gatelyst.core.review;

import dev.gatelyst.core.config.GatewayConfig;
import java.util.List;

/** One check. Rules must not use the network or change anything. */
public interface Rule {

  List<Finding> check(GatewayConfig config);
}
