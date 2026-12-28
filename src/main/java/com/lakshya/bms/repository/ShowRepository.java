package com.lakshya.bms.repository;

import java.util.List;
import java.util.Optional;

import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;

import com.lakshya.bms.entity.Show;

// Spring Data reads each method NAME and writes the SQL for it
public interface ShowRepository extends JpaRepository<Show, Long> {

    // @EntityGraph: load the movie, the screen AND the screen's theatre in the SAME query (3 JOINs)
    // "screen.theatre" = follow screen, then its theatre
    @EntityGraph(attributePaths = {"movie", "screen", "screen.theatre"})
    List<Show> findByMovieIdOrderByStartTime(Long movieId);

    // WHERE screen_id = ?   (the clash check: shows on one screen)
    @EntityGraph(attributePaths = {"movie", "screen", "screen.theatre"})
    List<Show> findByScreenId(Long screenId);

    // one show with everything ShowResponse needs, in one query
    @EntityGraph(attributePaths = {"movie", "screen", "screen.theatre"})
    Optional<Show> findWithDetailsById(Long id);

    // SELECT count(*) ... WHERE movie_id = ?   (no need to load the rows just to count them)
    long countByMovieId(Long movieId);
}
