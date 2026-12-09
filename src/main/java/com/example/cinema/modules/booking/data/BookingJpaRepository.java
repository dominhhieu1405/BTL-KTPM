package com.example.cinema.modules.booking.data;

import com.example.cinema.modules.booking.business.BookingStatus;
import com.example.cinema.modules.booking.business.BookingSummary;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

interface BookingJpaRepository
        extends JpaRepository<BookingEntity, UUID> {

    boolean existsByShowtimeIdAndStatus(
            UUID showtimeId,
            BookingStatus status);

    Optional<BookingEntity> findByIdAndUserId(
            UUID bookingId,
            UUID userId);

    @Query("""
            select new com.example.cinema.modules.booking.business.BookingSummary(
                b.id,
                b.createdAt,
                b.status
            )
            from BookingEntity b
            where b.userId = :userId
            order by b.createdAt desc
            """)
    List<BookingSummary> findSummariesByUserId(
            @Param("userId") UUID userId);
}