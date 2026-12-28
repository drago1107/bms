package com.lakshya.bms.controller;

import java.net.URI;
import java.util.List;

import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import com.lakshya.bms.dto.ScreenRequest;
import com.lakshya.bms.dto.ScreenResponse;
import com.lakshya.bms.dto.TheatreRequest;
import com.lakshya.bms.dto.TheatreResponse;
import com.lakshya.bms.service.TheatreService;

import jakarta.validation.Valid;

@RestController
public class TheatreController {
    private final TheatreService theatreService;

    public TheatreController(TheatreService theatreService) {
        this.theatreService = theatreService;
    }

    @PostMapping("/theatres")
    public ResponseEntity<TheatreResponse> create(@Valid @RequestBody TheatreRequest request) {
        TheatreResponse created = theatreService.create(request);
        return ResponseEntity.created(URI.create("/theatres/" + created.id())).body(created);
    }

    // ?city= is optional: without it, every theatre
    @GetMapping("/theatres")
    public List<TheatreResponse> findAll(@RequestParam(required = false) String city) {
        return theatreService.findAll(city);
    }

    @GetMapping("/theatres/{id}")
    public TheatreResponse findById(@PathVariable Long id) {
        return theatreService.findById(id);
    }

    @PutMapping("/theatres/{id}")
    public TheatreResponse update(@PathVariable Long id, @Valid @RequestBody TheatreRequest request) {
        return theatreService.update(id, request);
    }

    // a screen is created under its theatre (same pattern as shows under a movie)
    @PostMapping("/theatres/{theatreId}/screens")
    public ResponseEntity<ScreenResponse> addScreen(@PathVariable Long theatreId,
                                                    @Valid @RequestBody ScreenRequest request) {
        ScreenResponse created = theatreService.addScreen(theatreId, request);
        return ResponseEntity.created(URI.create("/screens/" + created.id())).body(created);
    }

    @GetMapping("/theatres/{theatreId}/screens")
    public List<ScreenResponse> findScreens(@PathVariable Long theatreId) {
        return theatreService.findScreens(theatreId);
    }

    // one screen, by its own id
    @GetMapping("/screens/{id}")
    public ScreenResponse findScreen(@PathVariable Long id) {
        return theatreService.findScreen(id);
    }
}