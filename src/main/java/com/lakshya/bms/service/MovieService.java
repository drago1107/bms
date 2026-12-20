package com.lakshya.bms.service;

import org.springframework.stereotype.Service;

import com.lakshya.bms.dto.MovieRequest;
import com.lakshya.bms.dto.MovieResponse;
import com.lakshya.bms.repository.MovieRepository;
import com.lakshya.bms.entity.Movie;

@Service 
public class MovieService {
    private final MovieRepository movieRepository;

    public MovieService (MovieRepository movieRepository){
        this.movieRepository = movieRepository;
    }

    public MovieResponse create(MovieRequest request){
        Movie movie = new Movie(request.title(), request.language(), request.durationMinutes(), request.genre());
        return MovieResponse.from(movieRepository.save(movie));
    }

    

}
