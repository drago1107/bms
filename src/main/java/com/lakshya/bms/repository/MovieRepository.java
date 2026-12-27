package com.lakshya.bms.repository;

import org.springframework.data.jpa.repository.JpaRepository;

import com.lakshya.bms.entity.Movie;

// Spring Data writes the class for us at startup: save, findById, findAll, existsById, deleteById, ...
public interface MovieRepository extends JpaRepository<Movie, Long> {
}