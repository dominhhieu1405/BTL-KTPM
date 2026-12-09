package com.example.cinema.modules.booking.api;

import com.example.cinema.modules.booking.business.BookingStatus;
import com.example.cinema.modules.booking.business.BookingSummary;

import java.time.Instant;
import java.util.UUID;

public class BookingSummaryResponse {

    private final UUID bookingId;
    private final Instant createdAt;
    private final BookingStatus status;

    public BookingSummaryResponse(
            UUID bookingId,
            Instant createdAt,
            BookingStatus status) {
        this.bookingId = bookingId;
        this.createdAt = createdAt;
        this.status = status;
    }

    public static BookingSummaryResponse from(
            BookingSummary booking) {
        return new BookingSummaryResponse(
                booking.bookingId(),
                booking.createdAt(),
                booking.status());
    }

    public UUID getBookingId() {
        return bookingId;
    }

    public Instant getCreatedAt() {
        return createdAt;
    }

    public BookingStatus getStatus() {
        return status;
    }
}