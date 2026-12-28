package dev.gatelyst.cli;

/**
 * A suggestion from the AI. Unlike a finding, it can be wrong.
 *
 * @param opensRoute true when following it could let anyone into a route that needs a login today
 */
record Advice(String routeId, String problem, String fix, boolean opensRoute) {}
