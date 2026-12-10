package com.bnpp.export.dto;

import java.time.LocalDateTime;

/**
 * One list as the menus and the Export page show it, without the columns of its versions.
 *
 * @param inUse        the approved version in use, or null
 * @param latest       the newest version
 * @param dataVersions how many data versions were taken of it
 * @param newestData   its newest data version, or null
 */
public record ListSummaryResponse(Long id, String name, VersionRef inUse, VersionRef latest, long dataVersions, DataRef newestData) {

    /** A version of the list: PENDING, APPROVED, CHANGES_REQUESTED, REJECTED or SUPERSEDED. */
    public record VersionRef(Long id, int versionNumber, String status, String createdBy) {
    }

    /** A data version of the list. */
    public record DataRef(Long id, int number, long records, LocalDateTime createdAt) {
    }
}
