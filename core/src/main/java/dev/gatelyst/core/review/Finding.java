package dev.gatelyst.core.review;

/** One problem in the configuration, with the change that fixes it. */
public record Finding(String ruleId, Severity severity, String routeId, String problem, String fix) {}
