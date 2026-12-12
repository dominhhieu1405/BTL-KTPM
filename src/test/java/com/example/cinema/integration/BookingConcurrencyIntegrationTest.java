package com.example.cinema.integration;

import com.example.cinema.modules.booking.business.BookingService;
import com.example.cinema.modules.theater.business.AuditoriumService;
import com.example.cinema.modules.theater.business.CreateAuditoriumCommand;
import com.example.cinema.modules.theater.business.CreateShowtimeCommand;
import com.example.cinema.modules.theater.business.SeatType;
import com.example.cinema.modules.theater.business.ShowtimeService;
import java.math.BigDecimal;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.stream.Stream;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.ActiveProfiles;
import org.testcontainers.containers.PostgreSQLContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;

import static org.assertj.core.api.Assertions.assertThat;

@Testcontainers
@SpringBootTest
@ActiveProfiles("test")
class BookingConcurrencyIntegrationTest {

    private static final int USERS = 10;

    @Container
    @ServiceConnection
    static final PostgreSQLContainer<?> postgres = new PostgreSQLContainer<>("postgres:17-alpine");

    @Autowired BookingService bookings;
    @Autowired AuditoriumService rooms;
    @Autowired ShowtimeService showtimes;
    @Autowired JdbcTemplate jdbc;

    private UUID showtime;
    private List<UUID> seats;

    @BeforeEach
    void seed() {
        UUID movie = UUID.randomUUID();
        jdbc.update("""
                INSERT INTO movies (id,title,description,duration_minutes,age_rating,release_date,status,created_at,updated_at)
                VALUES (?, 'Concurrent booking', 'Test fixture', 90, 'P', CURRENT_DATE, 'NOW_SHOWING', now(), now())
                """, movie);
        var room = rooms.create(new CreateAuditoriumCommand("Booking " + movie,
                List.of(new CreateAuditoriumCommand.SeatDefinition("A", 1, 20, SeatType.STANDARD))));
        seats = rooms.findSeats(room.id()).stream().map(seat -> seat.id()).toList();
        showtime = showtimes.create(new CreateShowtimeCommand(movie, room.id(),
                Instant.now().plus(Duration.ofDays(1)), BigDecimal.TEN)).id();
    }

    @Test
    void onlyOneUserCanBookTheSameSeat() throws Exception {
        List<String> outcomes = bookTogether(Collections.nCopies(USERS, List.of(seats.getFirst())));

        assertThat(outcomes).containsOnlyOnce("OK");
        assertThat(outcomes).filteredOn("SeatAlreadyBookedException"::equals).hasSize(USERS - 1);
        assertThat(activeSeats()).isEqualTo(1);
    }

    @Test
    void usersCanBookDifferentSeatsTogether() throws Exception {
        List<String> outcomes = bookTogether(seats.stream().limit(USERS).map(List::of).toList());

        assertThat(outcomes).hasSize(USERS).containsOnly("OK");
        assertThat(activeSeats()).isEqualTo(USERS);
    }

    @Test
    void overlappingSeatsInOppositeOrderDoNotDeadlock() throws Exception {
        for (int index = 0; index < seats.size(); index += 2) {
            List<UUID> pair = seats.subList(index, index + 2);

            assertThat(bookTogether(List.of(pair, pair.reversed())))
                    .containsExactlyInAnyOrder("OK", "SeatAlreadyBookedException");
        }
        assertThat(activeSeats()).isEqualTo(seats.size());
    }

    private List<String> bookTogether(List<List<UUID>> requests) throws Exception {
        List<UUID> users = Stream.generate(this::createUser).limit(requests.size()).toList();
        var ready = new CountDownLatch(requests.size());
        var go = new CountDownLatch(1);
        try (var executor = Executors.newVirtualThreadPerTaskExecutor()) {
            List<Future<String>> futures = new ArrayList<>();
            for (int index = 0; index < requests.size(); index++) {
                UUID user = users.get(index);
                List<UUID> seatIds = requests.get(index);
                futures.add(executor.submit(() -> {
                    ready.countDown();
                    go.await();
                    try {
                        bookings.createBooking(user, showtime, seatIds);
                        return "OK";
                    } catch (RuntimeException failure) {
                        return failure.getClass().getSimpleName();
                    }
                }));
            }
            assertThat(ready.await(10, TimeUnit.SECONDS)).isTrue();
            go.countDown();
            List<String> outcomes = new ArrayList<>();
            for (Future<String> future : futures) {
                outcomes.add(future.get(20, TimeUnit.SECONDS));
            }
            return outcomes;
        }
    }

    private UUID createUser() {
        UUID user = UUID.randomUUID();
        jdbc.update("""
                INSERT INTO users (id,username,password_hash,role,created_at,updated_at)
                VALUES (?, ?, 'test', 'CUSTOMER', now(), now())
                """, user, user.toString());
        return user;
    }

    private int activeSeats() {
        return jdbc.queryForObject("SELECT count(*) FROM booking_seats WHERE showtime_id = ? AND released_at IS NULL",
                Integer.class, showtime);
    }
}
