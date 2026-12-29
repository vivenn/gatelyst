package dev.gatelyst.cli.report;

import java.time.LocalDate;

/**
 * Something in one day of traffic that could be an attack.
 *
 * @param veryLikely false when it is only worth a look
 * @param client the address, or a description when it was more than one
 * @param requests how many requests belong to it
 */
public record SuspiciousActivity(LocalDate day, Suspicion suspicion, boolean veryLikely, String client, long requests,
    String details) {}
