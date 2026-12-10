package com.bnpp.export.dto;

import java.util.List;

/**
 * A page of the versions of one list, newest first ({@code total} versions in all), and the version in use even when it is
 * on an older page (the editor needs it next to the newest one).
 */
public record ListVersionsResponse(long total, int offset, List<FormatTemplateResponse> versions, FormatTemplateResponse inUse) {
}
