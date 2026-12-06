package com.example.cinema.integration;

import com.example.cinema.modules.booking.business.Booking;
import com.example.cinema.modules.booking.business.BookingRepository;
import com.example.cinema.modules.booking.business.BookingService;
import com.example.cinema.modules.booking.business.bookingSeat;
import com.example.cinema.modules.theater.business.AuditoriumService;
import com.example.cinema.modules.theater.business.CreateAuditoriumCommand;
import com.example.cinema.modules.theater.business.CreateShowtimeCommand;
import com.example.cinema.modules.theater.business.SeatType;
import com.example.cinema.modules.theater.business.ShowtimeService;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;
import java.util.Locale;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicInteger;

import org.hibernate.resource.jdbc.spi.StatementInspector;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.jdbc.AutoConfigureTestDatabase;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.ActiveProfiles;
import org.testcontainers.containers.PostgreSQLContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

@Testcontainers
@SpringBootTest(properties = "spring.jpa.properties.hibernate.session_factory.statement_inspector="
        + "com.example.cinema.integration.BookingSeatCheckIntegrationTest$SeatCheckCounter")
@ActiveProfiles("test")
class BookingSeatCheckIntegrationTest {

    @Container
    @ServiceConnection
    static final PostgreSQLContainer<?> postgres = new PostgreSQLContainer<>("postgres:17-alpine");

    @Autowired
    BookingService bookings;

    @Autowired
    BookingRepository repository;

    @Autowired
    AuditoriumService rooms;

    @Autowired
    ShowtimeService shows;

    @Autowired
    JdbcTemplate jdbc;

    public static class SeatCheckCounter
            implements StatementInspector {

        static final AtomicInteger checks = new AtomicInteger();

        @Override
        public String inspect(String sql) {

            String query = sql
                    .toLowerCase(Locale.ROOT)
                    .replaceAll("\\s+", " ");

            int where = query.indexOf(" where ");

            if (query.contains(" from booking_seats ")
                    && where >= 0) {

                String filter = query.substring(where);

                if (filter.contains("showtime_id")
                        && filter.contains("seat_id")) {
                    checks.incrementAndGet();
                }
            }

            return sql;
        }
    }

    @ParameterizedTest
    @ValueSource(ints = { 1, 2, 3, 4, 5, 6, 7, 8 })
    void checksAllSeatsOnceAndRejectsPartialConflicts(
            int count) {
        UUID user = UUID.randomUUID();
        UUID movie = UUID.randomUUID();

        jdbc.update("""
                INSERT INTO users(
                    id, username, password_hash,
                    role, created_at, updated_at
                )
                VALUES (?, ?, 'test', 'CUSTOMER', now(), now())
                """,
                user,
                user.toString());

        jdbc.update("""
                INSERT INTO movies(
                    id, title, description,
                    duration_minutes, age_rating,
                    release_date, status,
                    created_at, updated_at
                )
                VALUES (
                    ?, 'Seat check', 'Fixture',
                    90, 'P', CURRENT_DATE,
                    'NOW_SHOWING', now(), now()
                )
                """,
                movie);

        var room = rooms.create(
                new CreateAuditoriumCommand(
                        "Room " + user,
                        List.of(
                                new CreateAuditoriumCommand.SeatDefinition(
                                        "A",
                                        1,
                                        9,
                                        SeatType.STANDARD))));

        var seats = rooms.findSeats(room.id())
                .stream()
                .map(seat -> seat.id())
                .toList();

        Instant start = Instant.now().plusSeconds(86400);

        var first = shows.create(
                new CreateShowtimeCommand(
                        movie,
                        room.id(),
                        start,
                        BigDecimal.TEN));

        var second = shows.create(
                new CreateShowtimeCommand(
                        movie,
                        room.id(),
                        start.plusSeconds(10800),
                        BigDecimal.TEN));

        SeatCheckCounter.checks.set(0);

        var booking = bookings.createBooking(
                user,
                first.id(),
                seats.subList(0, count));

        assertThat(booking.getSeats())
                .hasSize(count);

        assertThat(SeatCheckCounter.checks.get())
                .isEqualTo(1);
        var saved = bookings.getBookingByUserId(
                user,
                booking.getBookingId());

        assertThat(saved.getTotalAmount())
                .isEqualByComparingTo(
                        BigDecimal.TEN.multiply(
                                BigDecimal.valueOf(count)));

        assertThat(saved.getPaymentStatus())
                .isEqualTo(booking.getPaymentStatus());

        assertThat(saved.getSeats())
                .extracting(bookingSeat::getSeatId)
                .containsExactlyInAnyOrderElementsOf(
                        seats.subList(0, count));

        assertThat(saved.getSeats())
                .allSatisfy(seat -> assertThat(seat.getPrice())
                        .isEqualByComparingTo(
                                BigDecimal.TEN));

        var conflicting = new Booking(
                user,
                first.id(),
                List.of(
                        new bookingSeat(
                                seats.get(8),
                                BigDecimal.TEN),
                        new bookingSeat(
                                seats.get(count - 1),
                                BigDecimal.TEN)),
                new BigDecimal("20.00"));

        assertThatThrownBy(() -> repository.save(conflicting)).isInstanceOf(DuplicateKeyException.class);

        assertThat(
                repository.findById(
                        conflicting.getBookingId()))
                .isEmpty();
        var mixed = List.of(
                seats.get(8),
                seats.get(count - 1));

        assertThatThrownBy(() -> bookings.createBooking(
                user,
                first.id(),
                mixed))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessage("Seat has already been booked");

        assertThat(
                jdbc.queryForObject(
                        """
                                SELECT count(*)
                                FROM booking_seats
                                WHERE showtime_id = ?
                                """,
                        Integer.class,
                        first.id()))
                .isEqualTo(count);

        assertThat(
                bookings.createBooking(
                        user,
                        second.id(),
                        mixed).getSeats())
                .hasSize(2);
    }
}