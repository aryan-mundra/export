package com.bnpp.export.dto;

/** A subscriber the send page can tick without loading its row: its id and how many files it receives (one per format). */
public record SubscriberChoiceResponse(Long id, int files) {
}
