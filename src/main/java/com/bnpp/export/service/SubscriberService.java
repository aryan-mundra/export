package com.bnpp.export.service;

import com.bnpp.export.dto.SubscriberChoiceResponse;
import com.bnpp.export.dto.SubscriberPageResponse;
import com.bnpp.export.dto.SubscriberRequest;
import com.bnpp.export.dto.SubscriberResponse;

import java.util.List;

/**
 * Subscribers: who receives a list and where its file is delivered. A new delivery endpoint must be approved by a
 * List Owner before the subscriber receives files.
 */
public interface SubscriberService {

    /** The formats the module can write. XML is the only one today. */
    List<String> FORMATS = List.of("XML", "CSV");

    /** What a subscriber's scope and mode can be. */
    List<String> SCOPES = List.of("ALL", "SANCTIONS", "WORLDCHECK", "PFA");
    List<String> MODES = List.of("FULL", "DELTA");

    /** The formats a subscriber can be given. */
    List<String> formats();

    /**
     * A page of the subscribers matching {@code query} (name, endpoint, list, business line, region or scope; all when
     * blank), by id; {@code limit} is at most 100. {@code active} and {@code endpointStatus}, when given, keep only those
     * subscribers; {@code familyId}, when given, puts the subscribers of that list first (the send page).
     */
    SubscriberPageResponse page(String query, Boolean active, String endpointStatus, Long familyId, int offset, int limit);

    /** Every subscriber's id and number of files (one per format), by id, to tick them all without loading their rows. */
    List<SubscriberChoiceResponse> choices(Boolean active, Long familyId);

    SubscriberResponse create(SubscriberRequest request);

    SubscriberResponse update(Long id, SubscriberRequest request);

    /** Approves a subscriber's new delivery endpoint and activates the subscriber. */
    SubscriberResponse approveEndpoint(Long id);

    /** Deletes a subscriber without history; one with history must be deactivated instead. */
    void delete(Long id);
}
