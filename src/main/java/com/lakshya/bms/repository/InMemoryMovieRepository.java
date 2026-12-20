package com.lakshya.bms.repository;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicLong;

import org.springframework.stereotype.Repository;

import com.lakshya.bms.entity.Movie;

@Repository
public class InMemoryMovieRepository implements MovieRepository {

    private final Map<Long, Movie> store = new ConcurrentHashMap<>();
    private final AtomicLong nextId = new AtomicLong(1);

    @Override
    public Movie save(Movie movie) {
        if (movie.getId() == null) {
            movie.setId(nextId.getAndIncrement());   // new movie: assign the next id
        }
        store.put(movie.getId(), movie);
        return movie;
    }

    @Override
    public Optional<Movie> findById(Long id) {
        return Optional.ofNullable(store.get(id));   // empty box if not found
    }

    @Override
    public List<Movie> findAll() {
        return new ArrayList<>(store.values());
    }

    @Override
    public boolean existsById(Long id) {
        return store.containsKey(id);
    }

    @Override
    public void deleteById(Long id) {
        store.remove(id);
    }
}