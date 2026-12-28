package com.lakshya.bms.entity;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDateTime;

import jakarta.persistence.Entity;
import jakarta.persistence.FetchType;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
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
    private BigDecimal price;

    protected Show() {}   // for JPA

    public Show(Movie movie, Screen screen, LocalDateTime startTime, BigDecimal price) {
        this.movie = movie;
        this.screen = screen;
        this.startTime = startTime;
        this.price = toMoney(price);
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

    public BigDecimal getPrice() { return price; }
    public void setPrice(BigDecimal price) { this.price = toMoney(price); }
}