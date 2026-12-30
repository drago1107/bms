package com.lakshya.bms.entity;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDateTime;
import java.util.Collections;
import java.util.EnumMap;
import java.util.Map;

import jakarta.persistence.CollectionTable;
import jakarta.persistence.Column;
import jakarta.persistence.ElementCollection;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.FetchType;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.MapKeyColumn;
import jakarta.persistence.MapKeyEnumerated;
import jakarta.persistence.Table;

@Entity
@Table(name = "shows")
public class Show {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    // many shows -> one movie. LAZY = don't load the movie until someone asks for it
    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "movie_id")   // the foreign key column in the shows table
    private Movie movie;

    // many shows -> one screen (the screen knows its theatre)
    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "screen_id")
    private Screen screen;
    private LocalDateTime startTime;

    // seat type -> price, stored in its own table show_prices (show_id, seat_type, price).
    // @ElementCollection: the prices are values that belong to this show, not entities with their own id.
    // LAZY by default: loaded only when read (the repository's @EntityGraph loads them when needed)
    @ElementCollection
    @CollectionTable(name = "show_prices", joinColumns = @JoinColumn(name = "show_id"))
    @MapKeyEnumerated(EnumType.STRING)   // the map key (seat type) is stored as "RECLINER", like Seat
    @MapKeyColumn(name = "seat_type")
    @Column(name = "price")
    private Map<SeatType, BigDecimal> prices = new EnumMap<>(SeatType.class);

    protected Show() {}   // for JPA

    public Show(Movie movie, Screen screen, LocalDateTime startTime, Map<SeatType, BigDecimal> prices) {
        this.movie = movie;
        this.screen = screen;
        this.startTime = startTime;
        replacePrices(prices);
    }

    // every price is stored with exactly 2 decimals: 350 -> 350.00, 299.5 -> 299.50
    // UNNECESSARY = never round; if a 3rd decimal sneaks past validation, fail loudly instead of changing the amount
    private static BigDecimal toMoney(BigDecimal amount) {
        return amount.setScale(2, RoundingMode.UNNECESSARY);
    }

    public Long getId() { return id; }

    public Movie getMovie() { return movie; }

    public Screen getScreen() { return screen; }

    public LocalDateTime getStartTime() { return startTime; }
    public void setStartTime(LocalDateTime startTime) { this.startTime = startTime; }

    // read-only view: callers change prices only through replacePrices
    public Map<SeatType, BigDecimal> getPrices() { return Collections.unmodifiableMap(prices); }

    // change the SAME map, never assign a new one: Hibernate compares it with what it loaded
    // and writes only the rows that changed. A new map = delete all price rows of this show + insert them again
    public void replacePrices(Map<SeatType, BigDecimal> newPrices) {
        prices.clear();
        newPrices.forEach((type, price) -> prices.put(type, toMoney(price)));
    }
}