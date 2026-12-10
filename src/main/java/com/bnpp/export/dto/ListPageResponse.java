package com.bnpp.export.dto;

import java.util.List;

/** A page of lists, by name: {@code total} match, this page starts at {@code offset}. */
public record ListPageResponse(long total, int offset, List<ListSummaryResponse> lists) {
}
