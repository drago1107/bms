package com.lakshya.bms.repository;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicLong;

import org.springframework.stereotype.Repository;

import com.lakshya.bms.entity.Show;

@Repository
public class InMemoryShowRepository implements ShowRepository {

    private final Map<Long, Show> store = new ConcurrentHashMap<>();
    private final AtomicLong nextId = new AtomicLong(1);

    @Override
    public Show save(Show show) {
        if (show.getId() == null) {
            show.setId(nextId.getAndIncrement());
        }
        store.put(show.getId(), show);
        return show;
    }

    @Override
    public Optional<Show> findById(Long id) {
        return Optional.ofNullable(store.get(id));
    }

    @Override
    public List<Show> findByMovieId(Long movieId) {
        List<Show> result = new ArrayList<>();
        for (Show show : store.values()) {          // checks every show: fine for now, slow at scale
            if (show.getMovieId().equals(movieId)) {
                result.add(show);
            }
        }
        return result;
    }

    @Override
    public List<Show> findByTheatre(String theatre) {
        List<Show> result = new ArrayList<>();
        for (Show show : store.values()) {
            if (show.getTheatre().equals(theatre)) {
                result.add(show);
            }
        }
        return result;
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