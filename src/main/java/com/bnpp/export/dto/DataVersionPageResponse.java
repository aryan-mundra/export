package com.bnpp.export.dto;

import java.util.List;

/** A page of the data versions of one list, newest first: {@code total} in all, this page starts at {@code offset}. */
public record DataVersionPageResponse(long total, int offset, List<DataVersionResponse> versions) {
}
