package com.lakshya.bms.entity;

import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.FetchType;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.SequenceGenerator;
import jakarta.persistence.Table;

import java.util.Comparator;

@Entity
@Table(name = "seats")
public class Seat {
    // SEQUENCE + allocationSize 50: Hibernate gets 50 ids in one call and can batch the INSERTs
    // (with IDENTITY it must insert one row at a time to learn each id)
    @Id
    @GeneratedValue(strategy = GenerationType.SEQUENCE, generator = "seat_id_gen")
    @SequenceGenerator(name = "seat_id_gen", sequenceName = "seats_id_seq", allocationSize = 50)
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "screen_id")
    private Screen screen;

    private String rowLabel;     // column row_label: "A", "B", ... "AA"
    private int seatNumber;      // column seat_number: 1, 2, 3 ...

    @Enumerated(EnumType.STRING)   // store "RECLINER", not 2: adding a type later can't shift old data
    private SeatType seatType;

    // display order: A, B, ... Z, then AA (shorter labels first), then seat number. Same as SeatRepository.findLayout
    public static final Comparator<Seat> DISPLAY_ORDER = Comparator
            .comparingInt((Seat seat) -> seat.getRowLabel().length())
            .thenComparing(Seat::getRowLabel)
            .thenComparingInt(Seat::getSeatNumber);

    protected Seat() {}   // for JPA

    public Seat(Screen screen, String rowLabel, int seatNumber, SeatType seatType) {
        this.screen = screen;
        this.rowLabel = rowLabel;
        this.seatNumber = seatNumber;
        this.seatType = seatType;
    }

    public Long getId() { return id; }
    public Screen getScreen() { return screen; }
    public String getRowLabel() { return rowLabel; }
    public int getSeatNumber() { return seatNumber; }
    public SeatType getSeatType() { return seatType; }
    // "A-7"
    public String getLabel() { return rowLabel + "-" + seatNumber; }
}