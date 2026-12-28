package com.lakshya.bms.repository;

import java.util.List;
import java.util.Optional;

import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;

import com.lakshya.bms.entity.Screen;

public interface ScreenRepository extends JpaRepository<Screen, Long> {

    // screens of one theatre, in the order they were added
    List<Screen> findByTheatreIdOrderById(Long theatreId);

    boolean existsByTheatreIdAndNameIgnoreCase(Long theatreId, String name);

    // one screen plus its theatre, in one query (shows need the theatre's name)
    @EntityGraph(attributePaths = "theatre")
    Optional<Screen> findWithTheatreById(Long id);
}