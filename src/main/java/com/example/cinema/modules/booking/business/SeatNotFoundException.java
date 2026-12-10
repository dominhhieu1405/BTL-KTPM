package com.example.cinema.modules.booking.business;

public class SeatNotFoundException extends RuntimeException {

    public SeatNotFoundException() {
        super("Seat was not found");
    }
}
