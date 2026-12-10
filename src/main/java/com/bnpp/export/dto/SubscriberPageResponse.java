package com.bnpp.export.dto;

import java.util.List;

/** A page of subscribers, by id: {@code total} match, this page starts at {@code offset}. */
public record SubscriberPageResponse(long total, int offset, List<SubscriberResponse> subscribers) {
}
