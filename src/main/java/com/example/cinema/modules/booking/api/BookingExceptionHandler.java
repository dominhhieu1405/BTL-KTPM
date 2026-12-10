package com.example.cinema.modules.booking.api;

import com.example.cinema.modules.booking.business.BookingCannotBeCancelledException;
import com.example.cinema.modules.booking.business.BookingNotFoundException;
import com.example.cinema.modules.booking.business.SeatAlreadyBookedException;
import com.example.cinema.modules.booking.business.SeatNotFoundException;
import com.example.cinema.modules.theater.business.ShowtimeNotFoundException;
import com.example.cinema.shared.api.ErrorResponse;
import com.example.cinema.shared.api.RequestIdFilter;
import jakarta.servlet.http.HttpServletRequest;
import org.springframework.core.Ordered;
import org.springframework.core.annotation.Order;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;

@RestControllerAdvice(basePackageClasses = BookingController.class)
@Order(Ordered.HIGHEST_PRECEDENCE)
public class BookingExceptionHandler {

    @ExceptionHandler(BookingNotFoundException.class)
    ResponseEntity<ErrorResponse> handleBookingNotFound(HttpServletRequest request) {
        return error(request, HttpStatus.NOT_FOUND, "BOOKING_NOT_FOUND", "Booking not found");
    }

    @ExceptionHandler(ShowtimeNotFoundException.class)
    ResponseEntity<ErrorResponse> handleShowtimeNotFound(HttpServletRequest request) {
        return error(request, HttpStatus.NOT_FOUND, "SHOWTIME_NOT_FOUND", "Showtime not found");
    }

    @ExceptionHandler(SeatNotFoundException.class)
    ResponseEntity<ErrorResponse> handleSeatNotFound(HttpServletRequest request) {
        return error(request, HttpStatus.NOT_FOUND, "SEAT_NOT_FOUND", "Seat not found");
    }

    @ExceptionHandler(SeatAlreadyBookedException.class)
    ResponseEntity<ErrorResponse> handleSeatAlreadyBooked(HttpServletRequest request) {
        return error(request, HttpStatus.CONFLICT, "SEAT_ALREADY_BOOKED", "Seat has already been booked");
    }

    @ExceptionHandler(BookingCannotBeCancelledException.class)
    ResponseEntity<ErrorResponse> handleBookingCannotBeCancelled(HttpServletRequest request) {
        return error(request, HttpStatus.CONFLICT, "BOOKING_CANNOT_BE_CANCELLED", "Booking cannot be cancelled");
    }

    @ExceptionHandler(IllegalArgumentException.class)
    ResponseEntity<ErrorResponse> handleInvalidRequest(IllegalArgumentException exception, HttpServletRequest request) {
        return error(request, HttpStatus.UNPROCESSABLE_ENTITY, "VALIDATION_ERROR", exception.getMessage());
    }

    private ResponseEntity<ErrorResponse> error(
            HttpServletRequest request,
            HttpStatus status,
            String code,
            String message
    ) {
        return ResponseEntity.status(status).body(ErrorResponse.of(code, message, RequestIdFilter.get(request)));
    }
}
