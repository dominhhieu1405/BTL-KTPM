package com.example.cinema.integration;

import com.example.cinema.modules.booking.business.BookingService;
import com.example.cinema.modules.theater.business.AuditoriumService;
import com.example.cinema.modules.theater.business.CreateAuditoriumCommand;
import com.example.cinema.modules.theater.business.CreateShowtimeCommand;
import com.example.cinema.modules.theater.business.SeatType;
import com.example.cinema.modules.theater.business.ShowtimeService;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;
import java.util.Arrays;
import java.util.UUID;
import org.hibernate.SessionFactory;
import org.hibernate.stat.QueryStatistics;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.ActiveProfiles;
import org.testcontainers.containers.PostgreSQLContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

@Testcontainers
@SpringBootTest(properties = "spring.jpa.properties.hibernate.generate_statistics=true")
@ActiveProfiles("test")
class BookingSnapshotIntegrationTest {
        @Container
        @ServiceConnection
        static final PostgreSQLContainer<?> postgres = new PostgreSQLContainer<>("postgres:17-alpine");

        @Autowired
        BookingService bookings;
        @Autowired
        AuditoriumService rooms;
        @Autowired
        ShowtimeService shows;
        @Autowired
        JdbcTemplate jdbc;

        @Autowired
        jakarta.persistence.EntityManagerFactory emf;

        @ParameterizedTest
        @ValueSource(ints = { 1, 2, 4, 8 })
        void onlyLoadsSelectedSeatsAndPreservesLayout(int count) {
                UUID user = UUID.randomUUID();
                UUID movie = UUID.randomUUID();
                jdbc.update("""
                                INSERT INTO users(id,username,password_hash,role,created_at,updated_at)
                                VALUES (?,?,'test','CUSTOMER',now(),now())
                                """, user, user.toString());
                jdbc.update("""
                                INSERT INTO movies(id,title,description,duration_minutes,age_rating,release_date,status,created_at,updated_at)
                                VALUES (?,'Seat check','Fixture',90,'P',CURRENT_DATE,'NOW_SHOWING',now(),now())
                                """,
                                movie);
                var room = rooms.create(new CreateAuditoriumCommand("Room " + user,
                                List.of(new CreateAuditoriumCommand.SeatDefinition("A", 1, 300, SeatType.STANDARD))));
                var seats = rooms.findSeats(room.id()).stream().map(seat -> seat.id()).toList();
                Instant start = Instant.now().plusSeconds(86400);
                var first = shows.create(new CreateShowtimeCommand(movie, room.id(), start, BigDecimal.TEN));
                var selected = seats.subList(0, count);
                var stats = emf.unwrap(SessionFactory.class).getStatistics();
                stats.clear();
                var booking = bookings.createBooking(user, first.id(), selected);
                var queries = Arrays.stream(stats.getQueries())
                                .filter(q -> q.contains(" from seats "))
                                .map(stats::getQueryStatistics).toList();
                long calls = queries.stream().mapToLong(QueryStatistics::getExecutionCount).sum();
                long rows = queries.stream().mapToLong(QueryStatistics::getExecutionRowCount).sum();
                assertThat(calls).isEqualTo(1);
                assertThat(rows).isEqualTo(count);
                assertThat(booking.getSeats()).hasSize(count);
                var layout = bookings.getSeatAvailability(first.id());
                assertThat(layout).hasSize(300);
                assertThat(layout).filteredOn(item -> item.booked())
                                .extracting(item -> item.seat().seatId()).containsExactlyInAnyOrderElementsOf(selected);
                var foreignRoom = rooms.create(new CreateAuditoriumCommand("Other " + user,
                                List.of(new CreateAuditoriumCommand.SeatDefinition("B", 1, 1, SeatType.STANDARD))));
                var foreign = rooms.findSeats(foreignRoom.id()).getFirst().id();
                assertThatThrownBy(() -> bookings.createBooking(user, first.id(), List.of(seats.get(10), foreign)))
                                .isInstanceOf(IllegalArgumentException.class)
                                .hasMessage("Seat does not belong to showtime auditorium");
                assertThatThrownBy(() -> bookings.createBooking(user, first.id(), List.of(UUID.randomUUID())))
                                .isInstanceOf(IllegalArgumentException.class)
                                .hasMessage("Theater did not return every requested seat");
        }
}
