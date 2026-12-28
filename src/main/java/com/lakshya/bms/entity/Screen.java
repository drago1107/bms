package com.lakshya.bms.entity;

import jakarta.persistence.Entity;
import jakarta.persistence.FetchType;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;

@Entity
@Table(name = "screens")
public class Screen {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    // many screens -> one theatre (same pattern as Show -> Movie)
    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "theatre_id")
    private Theatre theatre;

    private String name;

    protected Screen() {}   // for JPA

    public Screen(Theatre theatre, String name) {
        this.theatre = theatre;
        this.name = name;
    }

    public Long getId() { return id; }
    public Theatre getTheatre() { return theatre; }
    public String getName() { return name; }
}