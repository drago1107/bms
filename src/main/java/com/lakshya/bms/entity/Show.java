package com.lakshya.bms.entity;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDateTime;

public class Show {
    private Long id;
    private Long movieId;
    private String theatre;
    private LocalDateTime startTime;
    private BigDecimal price;

    public Show(Long movieId, String theatre, LocalDateTime startTime, BigDecimal price) {
        this.movieId = movieId;
        this.theatre = theatre;
        this.startTime = startTime;
        this.price = toMoney(price);
    }

    // every price is stored with exactly 2 decimals: 350 -> 350.00, 299.5 -> 299.50
    // UNNECESSARY = never round; if a 3rd decimal sneaks past validation, fail loudly instead of changing the amount
    private static BigDecimal toMoney(BigDecimal amount) {
        return amount.setScale(2, RoundingMode.UNNECESSARY);
    }

    public Long getId() { return id; }
    public void setId(Long id) { this.id = id; }

    public Long getMovieId() { return movieId; }
    public void setMovieId(Long movieId) { this.movieId = movieId; }

    public String getTheatre() { return theatre; }
    public void setTheatre(String theatre) { this.theatre = theatre; }

    public LocalDateTime getStartTime() { return startTime; }
    public void setStartTime(LocalDateTime startTime) { this.startTime = startTime; }

    public BigDecimal getPrice() { return price; }
    public void setPrice(BigDecimal price) { this.price = toMoney(price); }
}