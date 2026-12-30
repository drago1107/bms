package com.lakshya.bms.entity;

import java.time.ZoneId;

import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

@Entity
@Table(name = "theatres")
public class Theatre {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;
    private String name;
    private String city;

    // column zone_id. Hibernate stores a ZoneId as its name: "Asia/Kolkata"
    private ZoneId zoneId;

    protected Theatre() {}   // for JPA

    public Theatre(String name, String city, ZoneId zoneId) {
        this.name = name;
        this.city = city;
        this.zoneId = zoneId;
    }

    public Long getId() { return id; }

    public String getName() { return name; }
    public void setName(String name) { this.name = name; }

    public String getCity() { return city; }
    public void setCity(String city) { this.city = city; }

    public ZoneId getZoneId() { return zoneId; }
    public void setZoneId(ZoneId zoneId) { this.zoneId = zoneId; }
}