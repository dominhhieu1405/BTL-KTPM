package com.example.cinema.modules.booking.business;

import java.time.Instant;
import java.util.UUID;

public record BookingSummary(
        UUID bookingId,
        Instant createdAt,
        BookingStatus status) {
}