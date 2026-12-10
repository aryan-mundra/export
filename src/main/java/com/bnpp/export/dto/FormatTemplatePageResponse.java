package com.bnpp.export.dto;

import java.util.List;

/** A page of list versions (List page), by name then newest version first: {@code total} match, this page starts at {@code offset}. */
public record FormatTemplatePageResponse(long total, int offset, List<FormatTemplateResponse> templates) {
}
