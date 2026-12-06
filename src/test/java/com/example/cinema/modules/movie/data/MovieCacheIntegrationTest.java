package com.example.cinema.modules.movie.data;

import com.example.cinema.modules.movie.business.AgeRating;
import com.example.cinema.modules.movie.business.Movie;
import com.example.cinema.modules.movie.business.MovieField;
import com.example.cinema.modules.movie.business.MovieService;
import com.example.cinema.modules.movie.business.MovieStatus;

import jakarta.persistence.EntityManagerFactory;

import java.time.LocalDate;
import java.util.Set;

import org.hibernate.SessionFactory;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.transaction.support.TransactionTemplate;

import static org.assertj.core.api.Assertions.assertThat;

@SpringBootTest(properties = "spring.jpa.properties.hibernate.generate_statistics=true")
@ActiveProfiles("test")
class MovieCacheIntegrationTest {

    @DynamicPropertySource
    static void database(
            DynamicPropertyRegistry registry) {
        MovieTestDatabase.configure(registry);
    }

    @Autowired
    MovieService service;

    @Autowired
    EntityManagerFactory emf;

    @Autowired
    TransactionTemplate transactions;

    private Movie create(String title) {

        return service.create(
                title,
                "Description",
                120,
                AgeRating.P,
                LocalDate.of(2026, 1, 1),
                null,
                MovieStatus.NOW_SHOWING);
    }

    @Test
    void repeatedReadsAndWrites() {

        long initial = service.list(
                1,
                20,
                null).getTotalItems();

        Movie movie = create("Cache test");

        for (int i = 1; i <= 20; i++) {
            create("Movie " + i);
        }

        var stats = emf.unwrap(
                SessionFactory.class).getStatistics();

        stats.clear();

        for (int i = 0; i < 100; i++) {

            assertThat(
                    service.list(
                            1,
                            20,
                            null).getTotalItems())
                    .isEqualTo(initial + 21);
        }

        long pages = stats.getPrepareStatementCount();

        stats.clear();

        for (int i = 0; i < 100; i++) {

            assertThat(
                    service.getById(movie.getId())
                            .orElseThrow()
                            .getTitle())
                    .isEqualTo("Cache test");
        }

        long details = stats.getPrepareStatementCount();

        System.out.printf(
                "SQL pages=%d details=%d%n",
                pages,
                details);

        assertThat(pages).isEqualTo(2);

        assertThat(details).isEqualTo(1);

        assertThat(
                service.list(2, 20, null)
                        .getItems())
                .isNotEmpty();

        assertThat(
                service.list(1, 1, null)
                        .getItems())
                .hasSize(1);

        assertThat(
                service.list(
                        1,
                        1,
                        MovieStatus.ENDED).getItems())
                .allMatch(
                        item -> item.getStatus() == MovieStatus.ENDED);

        service.update(
                movie.getId(),
                "Edited",
                null,
                null,
                null,
                null,
                null,
                null,
                Set.of(MovieField.TITLE));

        assertThat(
                service.getById(movie.getId())
                        .orElseThrow()
                        .getTitle())
                .isEqualTo("Edited");

        transactions.executeWithoutResult(tx -> {

            service.softDelete(movie.getId());

            assertThat(
                    service.getById(movie.getId())).isEmpty();

            tx.setRollbackOnly();
        });

        assertThat(
                service.getById(movie.getId())).isPresent();

        assertThat(
                service.list(1, 20, null)
                        .getTotalItems())
                .isEqualTo(initial + 21);

        assertThat(
                service.softDelete(movie.getId())).isTrue();

        assertThat(
                service.getById(movie.getId())).isEmpty();

        assertThat(
                service.list(1, 20, null)
                        .getTotalItems())
                .isEqualTo(initial + 20);
    }
}