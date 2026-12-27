package com.lakshya.bms.repository;

import java.util.List;
import java.util.Optional;

import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;

import com.lakshya.bms.entity.Show;

// Spring Data reads each method NAME and writes the SQL for it
public interface ShowRepository extends JpaRepository<Show, Long> {

    // @EntityGraph("movie") = load each show's movie in the SAME query (a JOIN), not one query per show
    // findByMovieIdOrderByStartTime -> WHERE movie_id = ? ORDER BY start_time
    @EntityGraph(attributePaths = "movie")
    List<Show> findByMovieIdOrderByStartTime(Long movieId);

    // WHERE theatre = ?   (the clash check needs every show's movie length)
    @EntityGraph(attributePaths = "movie")
    List<Show> findByTheatre(String theatre);

    // one show plus its movie, in one query
    @EntityGraph(attributePaths = "movie")
    Optional<Show> findWithMovieById(Long id);

    // SELECT count(*) ... WHERE movie_id = ?   (no need to load the rows just to count them)
    long countByMovieId(Long movieId);
}