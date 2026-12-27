package dev.gatelyst.gateway.web;

import org.springframework.core.Ordered;

/** The outer filter sees what the inner ones did, so the log includes errors and refused paths. */
final class FilterOrder {

  static final int ACCESS_LOG = Ordered.HIGHEST_PRECEDENCE + 10;
  static final int ERRORS = Ordered.HIGHEST_PRECEDENCE + 20;
  static final int REQUEST_FIREWALL = Ordered.HIGHEST_PRECEDENCE + 30;

  private FilterOrder() {}
}
