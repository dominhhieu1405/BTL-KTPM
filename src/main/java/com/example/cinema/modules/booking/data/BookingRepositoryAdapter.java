package com.example.cinema.modules.booking.data;

import com.example.cinema.modules.booking.business.Booking;
import com.example.cinema.modules.booking.business.BookingRepository;
import com.example.cinema.modules.booking.business.BookingStatus;
import com.example.cinema.modules.booking.business.BookingSummary;
import com.example.cinema.modules.booking.business.SeatAlreadyBookedException;
import com.example.cinema.modules.booking.business.bookingSeat;

import java.sql.Timestamp;
import java.time.Instant;
import java.util.Comparator;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;
import org.springframework.transaction.annotation.Transactional;

@Repository
@ConditionalOnProperty(name = "cinema.booking.enabled", havingValue = "true", matchIfMissing = true)
class BookingRepositoryAdapter implements BookingRepository {

    private final BookingJpaRepository bookingJpaRepository;

    private final BookingSeatJpaRepository bookingSeatJpaRepository;

    private final JdbcTemplate jdbc;

    BookingRepositoryAdapter(
            BookingJpaRepository bookingJpaRepository,
            BookingSeatJpaRepository bookingSeatJpaRepository,
            JdbcTemplate jdbc) {
        this.bookingJpaRepository = bookingJpaRepository;
        this.bookingSeatJpaRepository = bookingSeatJpaRepository;
        this.jdbc = jdbc;
    }

    @Override
    @Transactional
    public Booking save(Booking booking) {

        jdbc.update("""
                INSERT INTO bookings (
                    id,
                    user_id,
                    showtime_id,
                    total_amount,
                    created_at,
                    payment_status
                )
                VALUES (?, ?, ?, ?, ?, ?)
                """,
                booking.getBookingId(),
                booking.getUserId(),
                booking.getShowtimeId(),
                booking.getTotalAmount(),
                Timestamp.from(booking.getCreatedAt()),
                booking.getPaymentStatus().name());

        // Concurrent bookings must insert seats in the same order to avoid deadlocks.
        List<bookingSeat> seats = booking.getSeats().stream()
                .sorted(Comparator.comparing(bookingSeat::getSeatId))
                .toList();
        try {
            jdbc.batchUpdate("""
                    INSERT INTO booking_seats (
                        id,
                        booking_id,
                        showtime_id,
                        seat_id,
                        price
                    )
                    VALUES (?, ?, ?, ?, ?)
                    """,
                    seats,
                    seats.size(),
                    (ps, seat) -> {
                        ps.setObject(1, UUID.randomUUID());
                        ps.setObject(2, booking.getBookingId());
                        ps.setObject(3, booking.getShowtimeId());
                        ps.setObject(4, seat.getSeatId());
                        ps.setBigDecimal(5, seat.getPrice());
                    });
        } catch (DuplicateKeyException exception) {
            if (exception.getMessage().contains("uq_active_showtime_seat")) {
                throw new SeatAlreadyBookedException();
            }
            throw exception;
        }

        return booking;
    }

    @Override
    public Optional<Booking> findById(UUID bookingId) {
        return bookingJpaRepository.findById(bookingId).map(this::toBooking);
    }

    @Override
    public Optional<Booking> findByIdAndUserId(UUID bookingId, UUID userId) {
        return bookingJpaRepository.findByIdAndUserId(bookingId, userId).map(this::toBooking);
    }

    @Override
    public List<BookingSummary> findSummariesByUserId(UUID userId) {
        return bookingJpaRepository
                .findSummariesByUserId(userId);
    }

    @Override
    public boolean existsByShowtimeIdAndSeatIdIn(UUID showtimeId, List<UUID> seatIds) {
        return bookingSeatJpaRepository
                .existsByShowtimeIdAndSeatIdInAndReleasedAtIsNull(
                        showtimeId,
                        seatIds);
    }

    @Override
    @Transactional
    public boolean cancel(UUID bookingId, Instant cancelledAt) {
        Timestamp timestamp = Timestamp.from(cancelledAt);
        int cancelled = jdbc.update(
                "UPDATE bookings SET status = 'CANCELLED', cancelled_at = ? WHERE id = ? AND status = 'CONFIRMED'",
                timestamp, bookingId);
        if (cancelled == 0) {
            return false;
        }
        jdbc.update("UPDATE booking_seats SET released_at = ? WHERE booking_id = ?", timestamp, bookingId);
        return true;
    }

    @Override
    public boolean existsConfirmedByShowtimeId(UUID showtimeId) {
        return bookingJpaRepository.existsByShowtimeIdAndStatus(showtimeId, BookingStatus.CONFIRMED);
    }

    @Override
    public List<UUID> findBookedSeatIds(UUID showtimeId) {
        return bookingSeatJpaRepository.findBookedSeatIds(showtimeId);
    }

    private Booking toBooking(BookingEntity entity) {
        List<bookingSeat> seats = bookingSeatJpaRepository.findAllByBookingId(entity.getId()).stream()
                .map(seat -> new bookingSeat(seat.getSeatId(), seat.getPrice()))
                .toList();
        return new Booking(entity.getId(), entity.getUserId(), entity.getShowtimeId(), seats,
                entity.getTotalAmount(), entity.getCreatedAt(), entity.getPaymentStatus(),
                entity.getStatus(), entity.getCancelledAt());
    }
}
