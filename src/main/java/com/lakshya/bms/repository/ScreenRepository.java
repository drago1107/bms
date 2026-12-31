package com.lakshya.bms.repository;

import java.util.List;
import java.util.Optional;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import com.lakshya.bms.entity.Screen;

import jakarta.persistence.LockModeType;

public interface ScreenRepository extends JpaRepository<Screen, Long> {

    // screens of one theatre, in the order they were added
    List<Screen> findByTheatreIdOrderById(Long theatreId);

    boolean existsByTheatreIdAndNameIgnoreCase(Long theatreId, String name);

    // SELECT ... FROM screens WHERE id = ? FOR NO KEY UPDATE   (a row lock; Hibernate's PESSIMISTIC_WRITE on Postgres)
    // locks this screen's row until the transaction ends. Another transaction asking for the SAME lock waits here,
    // so shows and seat layouts for one screen are created one at a time. Other screens are not affected
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select s from Screen s where s.id = :id")
    Optional<Screen> findAndLockById(@Param("id") Long id);
}