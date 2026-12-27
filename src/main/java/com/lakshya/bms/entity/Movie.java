package com.lakshya.bms.entity;

import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

@Entity                      // JPA: this class maps to a table
@Table(name = "movies")      // ...this table (created by V1__create_movies.sql)
public class Movie {
    @Id                                                   // primary key
    @GeneratedValue(strategy = GenerationType.IDENTITY)   // the database picks the id on INSERT
    private Long id;
    private String title;
    private String genre;
    private String language;
    private int durationMinutes;   // column duration_minutes (camelCase -> snake_case automatically)

    // JPA needs an empty constructor to build objects from rows; protected = only JPA should use it
    protected Movie() {}

    public Movie(String title, String language, int durationMinutes, String genre){
        this.title = title;
        this.language = language;
        this.genre = genre;
        this.durationMinutes = durationMinutes;
    }

    public Long getId() { return id; }   // no setId: the database owns the id now

    public String getTitle() { return title; }
    public void setTitle(String title) { this.title = title; }

    public String getLanguage() { return language; }
    public void setLanguage(String language) { this.language = language; }

    public int getDurationMinutes() { return durationMinutes; }
    public void setDurationMinutes(int durationMinutes) { this.durationMinutes = durationMinutes; }

    public String getGenre() { return genre; }
    public void setGenre(String genre) { this.genre = genre; }
}