package dev.gatelyst.cli;

/**
 * A suggestion from the AI. Unlike a finding, it can be wrong.
 *
 * @param opensRoute true when the fix sounds as if it could let more people in. This reads free text, so it can miss some
 */
record Advice(String routeId, String problem, String fix, boolean opensRoute) {}
