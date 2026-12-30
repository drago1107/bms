package com.lakshya.bms.entity;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

import jakarta.persistence.CascadeType;
import jakarta.persistence.Entity;
import jakarta.persistence.FetchType;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.OneToMany;
import jakarta.persistence.Table;

@Entity
@Table(name = "bookings")
public class Booking {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "show_id")
    private Show show;

    private String customerName;
    private BigDecimal totalAmount;

    // an exact moment, not a local time: column booked_at is TIMESTAMPTZ
    private Instant bookedAt;

    // one booking -> many booked seats. mappedBy = "booking": BookingSeat.booking owns the booking_id column.
    // cascade ALL: saving the booking saves its seats too (no BookingSeat repository needed for inserts)
    // orphanRemoval: a seat removed from this list is deleted from the table
    @OneToMany(mappedBy = "booking", cascade = CascadeType.ALL, orphanRemoval = true)
    private List<BookingSeat> seats = new ArrayList<>();

    protected Booking() {}   // for JPA

    public Booking(Show show, String customerName, Instant bookedAt) {
        this.show = show;
        this.customerName = customerName;
        this.bookedAt = bookedAt;
        this.totalAmount = new BigDecimal("0.00");
    }

    // the only way to add a seat: keeps both sides of the relationship and the total in step
    public void addSeat(Seat seat, BigDecimal price) {
        seats.add(new BookingSeat(this, seat, price));
        totalAmount = totalAmount.add(price);
    }

    public Long getId() { return id; }
    public Show getShow() { return show; }
    public String getCustomerName() { return customerName; }
    public BigDecimal getTotalAmount() { return totalAmount; }
    public Instant getBookedAt() { return bookedAt; }
    public List<BookingSeat> getSeats() { return Collections.unmodifiableList(seats); }
}