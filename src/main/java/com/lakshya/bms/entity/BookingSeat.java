package com.lakshya.bms.entity;

import java.math.BigDecimal;

import jakarta.persistence.Entity;
import jakarta.persistence.FetchType;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;

// one seat inside a booking, with the price paid for it
@Entity
@Table(name = "booking_seats")
public class BookingSeat {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "booking_id")
    private Booking booking;

    // always the booking's show. Stored here too so Postgres can enforce UNIQUE (show_id, seat_id)
    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "show_id")
    private Show show;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "seat_id")
    private Seat seat;

    // copied from the show's prices when booked: a later price change must not change what was paid
    private BigDecimal price;

    protected BookingSeat() {}   // for JPA

    // package-private: only Booking.addSeat creates these
    BookingSeat(Booking booking, Seat seat, BigDecimal price) {
        this.booking = booking;
        this.show = booking.getShow();
        this.seat = seat;
        this.price = price;
    }

    public Long getId() { return id; }
    public Seat getSeat() { return seat; }
    public BigDecimal getPrice() { return price; }
}