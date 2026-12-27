package com.lakshya.bms.repository;

import java.util.List;
import java.util.Optional;

import com.lakshya.bms.entity.Show;

public interface ShowRepository {
    Show save(Show show);
    Optional<Show> findById(Long id);
    List<Show> findByTheatre(String theatre);
    List<Show> findByMovieId(Long movieId);
    boolean existsById(Long id);
    void deleteById(Long id);
}