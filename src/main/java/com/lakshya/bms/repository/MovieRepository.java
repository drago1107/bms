package com.lakshya.bms.repository;

import java.util.List;
import java.util.Optional;

import com.lakshya.bms.entity.Movie;

public interface MovieRepository {
    Movie save(Movie movie);
    Optional<Movie> findById(Long id);
    List<Movie> findAll();
    boolean existsById(Long id);
    void deleteById(Long id);
}