package dev.gatelyst.cli;

/** A suggestion from the AI. Unlike a finding, it can be wrong. */
record Advice(String routeId, String problem, String fix) {}
