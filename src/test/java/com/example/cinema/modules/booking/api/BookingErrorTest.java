package com.example.cinema.modules.booking.api;

import com.example.cinema.modules.booking.business.BookingCannotBeCancelledException;
import com.example.cinema.modules.booking.business.BookingNotFoundException;
import com.example.cinema.modules.booking.business.BookingService;
import com.example.cinema.modules.booking.business.SeatAlreadyBookedException;
import com.example.cinema.modules.booking.business.SeatNotFoundException;
import com.example.cinema.modules.theater.business.ShowtimeNotFoundException;
import com.example.cinema.shared.api.GlobalExceptionHandler;
import java.util.UUID;
import java.util.stream.Stream;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

class BookingErrorTest {

    private final BookingService service = mock(BookingService.class);
    private final MockMvc mvc = MockMvcBuilders
            .standaloneSetup(new BookingController(service), new ShowtimeSeatController(service))
            .setControllerAdvice(new GlobalExceptionHandler(), new BookingExceptionHandler())
            .build();

    static Stream<Arguments> createErrors() {
        return Stream.of(
                Arguments.of(new SeatAlreadyBookedException(), 409, "SEAT_ALREADY_BOOKED"),
                Arguments.of(new ShowtimeNotFoundException(UUID.randomUUID()), 404, "SHOWTIME_NOT_FOUND"),
                Arguments.of(new SeatNotFoundException(), 404, "SEAT_NOT_FOUND"),
                Arguments.of(new IllegalArgumentException("Booking must contain from 1 to 8 seats"), 422, "VALIDATION_ERROR"));
    }

    @ParameterizedTest
    @MethodSource("createErrors")
    void createReturnsStandardErrors(RuntimeException failure, int status, String code) throws Exception {
        when(service.createBooking(any(), any(), any())).thenThrow(failure);

        mvc.perform(post("/api/v1/bookings").contentType(MediaType.APPLICATION_JSON).content("{}"))
                .andExpect(status().is(status))
                .andExpect(jsonPath("$.error.code").value(code));
    }

    @Test
    void cancelReturnsConflictWhenBookingCannotBeCancelled() throws Exception {
        doThrow(new BookingCannotBeCancelledException()).when(service).cancelBooking(any(), any());

        mvc.perform(delete("/api/v1/bookings/{id}", UUID.randomUUID()))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.error.code").value("BOOKING_CANNOT_BE_CANCELLED"));
    }

    @Test
    void missingBookingAndShowtimeReturnNotFound() throws Exception {
        UUID id = UUID.randomUUID();
        when(service.getBookingByUserId(any(), any())).thenThrow(new BookingNotFoundException(id));
        when(service.getSeatAvailability(id)).thenThrow(new ShowtimeNotFoundException(id));

        mvc.perform(get("/api/v1/bookings/{id}", id))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.error.code").value("BOOKING_NOT_FOUND"));
        mvc.perform(get("/api/v1/showtimes/{id}/seats", id))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.error.code").value("SHOWTIME_NOT_FOUND"));
    }
}
