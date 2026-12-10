package com.bnpp.export.dto;

/**
 * The sidebar's counts.
 *
 * @param waiting  list versions waiting for a List Owner
 * @param returned lists of the signed-in user whose newest version was sent back with changes requested
 */
public record ReviewCountsResponse(long waiting, long returned) {
}
