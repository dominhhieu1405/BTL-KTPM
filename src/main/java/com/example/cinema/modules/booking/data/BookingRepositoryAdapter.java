package com.example.cinema.modules.booking.data;

import com.example.cinema.modules.booking.business.Booking;
import com.example.cinema.modules.booking.business.BookingRepository;
import com.example.cinema.modules.booking.business.BookingSummary;
import com.example.cinema.modules.booking.business.bookingSeat;

import java.sql.Timestamp;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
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
                booking.getSeats(),
                booking.getSeats().size(),
                (ps, seat) -> {
                    ps.setObject(1, UUID.randomUUID());
                    ps.setObject(2, booking.getBookingId());
                    ps.setObject(3, booking.getShowtimeId());
                    ps.setObject(4, seat.getSeatId());
                    ps.setBigDecimal(5, seat.getPrice());
                });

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
                .existsByShowtimeIdAndSeatIdIn(
                        showtimeId,
                        seatIds);
    }

    @Override
    @Transactional
    public void deleteById(UUID bookingId) {
        bookingSeatJpaRepository.deleteAllByBookingId(bookingId);
        bookingJpaRepository.deleteById(bookingId);
    }

    @Override
    public boolean existsConfirmedByShowtimeId(UUID showtimeId) {
        // Every saved booking is confirmed immediately in current persistence.
        // payment_status is independent of confirmation and does not release seats.
        return bookingJpaRepository.existsByShowtimeId(showtimeId);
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
                entity.getTotalAmount(), entity.getCreatedAt(), entity.getPaymentStatus());
    }
}
