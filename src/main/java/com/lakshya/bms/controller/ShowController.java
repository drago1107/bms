package com.lakshya.bms.controller;

import java.net.URI;
import java.util.List;

import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RestController;

import com.lakshya.bms.dto.ShowBatchRequest;
import com.lakshya.bms.dto.ShowPricesRequest;
import com.lakshya.bms.dto.ShowRequest;
import com.lakshya.bms.dto.ShowResponse;
import com.lakshya.bms.service.ShowService;

import jakarta.validation.Valid;

@RestController
public class ShowController {
    private final ShowService showService;

    public ShowController(ShowService showService) {
        this.showService = showService;
    }

    // a show is created under its movie
    @PostMapping("/movies/{movieId}/shows")
    public ResponseEntity<ShowResponse> create(@PathVariable Long movieId,
                                               @Valid @RequestBody ShowRequest request) {
        ShowResponse created = showService.create(movieId, request);
        return ResponseEntity.created(URI.create("/shows/" + created.id())).body(created);
    }

    // many shows at once, in ONE transaction: all are created, or none
    @PostMapping("/movies/{movieId}/shows/batch")
    public ResponseEntity<List<ShowResponse>> createBatch(@PathVariable Long movieId,
                                                          @Valid @RequestBody ShowBatchRequest request) {
        return ResponseEntity.status(HttpStatus.CREATED).body(showService.createBatch(movieId, request.shows()));
    }

    // all shows of one movie
    @GetMapping("/movies/{movieId}/shows")
    public List<ShowResponse> findByMovie(@PathVariable Long movieId) {
        return showService.findByMovie(movieId);
    }

    // one show, by its own id
    @GetMapping("/shows/{id}")
    public ShowResponse findById(@PathVariable Long id) {
        return showService.findById(id);
    }

    // replace all prices of a show (PUT = "here is the full new state")
    @PutMapping("/shows/{id}/prices")
    public ShowResponse updatePrices(@PathVariable Long id, @Valid @RequestBody ShowPricesRequest request) {
        return showService.updatePrices(id, request);
    }

    @DeleteMapping("/shows/{id}")
    public ResponseEntity<Void> delete(@PathVariable Long id) {
        showService.delete(id);
        return ResponseEntity.noContent().build();
    }
}