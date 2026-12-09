package com.example.cinema.modules.booking.business;

import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface BookingRepository {

    Booking save(Booking booking);

    Optional<Booking> findById(UUID bookingId);

    Optional<Booking> findByIdAndUserId(
            UUID bookingId,
            UUID userId);

    List<BookingSummary> findSummariesByUserId(
            UUID userId);

    boolean existsByShowtimeIdAndSeatIdIn(
            UUID showtimeId,
            List<UUID> seatIds);

    boolean existsConfirmedByShowtimeId(
            UUID showtimeId);

    List<UUID> findBookedSeatIds(
            UUID showtimeId);

    boolean cancel(
            UUID bookingId,
            Instant cancelledAt);
}