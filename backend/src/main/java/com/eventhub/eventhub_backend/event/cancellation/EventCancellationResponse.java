package com.eventhub.eventhub_backend.event.cancellation;

import lombok.Builder;

import java.time.Instant;

@Builder
public record EventCancellationResponse(String id, String eventId, String eventTitle, Instant eventStartAt,
                                        String requestedByEmail, String reason, EventCancellationStatus status,
                                        String decisionNote, Instant decidedAt, Instant completedAt,
                                        long confirmedBookings, Instant createdAt) {

    static EventCancellationResponse from(EventCancellation c, long confirmedBookings) {
        return EventCancellationResponse.builder()
                .id(c.getId())
                .eventId(c.getEvent().getId())
                .eventTitle(c.getEvent().getTitle())
                .eventStartAt(c.getEvent().getStartAt())
                .requestedByEmail(c.getRequestedBy() == null ? null : c.getRequestedBy().getEmail())
                .reason(c.getReason())
                .status(c.getStatus())
                .decisionNote(c.getDecisionNote())
                .decidedAt(c.getDecidedAt())
                .completedAt(c.getCompletedAt())
                .confirmedBookings(confirmedBookings)
                .createdAt(c.getCreatedAt())
                .build();
    }
}
