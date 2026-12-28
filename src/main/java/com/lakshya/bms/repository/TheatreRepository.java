package com.lakshya.bms.repository;

import java.util.List;
import java.util.Optional;

import org.springframework.data.jpa.repository.JpaRepository;

import com.lakshya.bms.entity.Theatre;

public interface TheatreRepository extends JpaRepository<Theatre, Long> {

    // WHERE upper(city) = upper(?) ORDER BY name
    List<Theatre> findByCityIgnoreCaseOrderByName(String city);

    // is this name already taken in this city? (case ignored, like the unique index)
    Optional<Theatre> findByNameIgnoreCaseAndCityIgnoreCase(String name, String city);
}