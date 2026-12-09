package com.example.urlshortener.controller;

import com.example.urlshortener.dto.ShortUrlResponse;
import com.example.urlshortener.dto.ShortUrlStatsResponse;
import com.example.urlshortener.dto.ShortenRequest;
import com.example.urlshortener.service.ShortUrlService;
import jakarta.validation.Valid;
import java.net.URI;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * REST endpoints for creating, retrieving, updating, deleting, and inspecting short URLs.
 */
@RestController
@RequestMapping("/shorten")
public class ShortUrlController {

    private final ShortUrlService service;

    public ShortUrlController(ShortUrlService service) {
        this.service = service;
    }

    @PostMapping
    public ResponseEntity<ShortUrlResponse> create(@Valid @RequestBody ShortenRequest request) {
        return ResponseEntity.status(HttpStatus.CREATED).body(service.create(request.url()));
    }

    @GetMapping("/{code}")
    public ResponseEntity<Void> retrieve(@PathVariable String code) {
        ShortUrlResponse link = service.getAndIncrementAccess(code);
        return ResponseEntity.status(HttpStatus.FOUND)
                .location(URI.create(link.url()))
                .build();
    }

    @PutMapping("/{code}")
    public ShortUrlResponse update(@PathVariable String code, @Valid @RequestBody ShortenRequest request) {
        return service.update(code, request.url());
    }

    @DeleteMapping("/{code}")
    public ResponseEntity<Void> delete(@PathVariable String code) {
        service.delete(code);
        return ResponseEntity.noContent().build();
    }

    @GetMapping("/{code}/stats")
    public ShortUrlStatsResponse stats(@PathVariable String code) {
        return service.getStats(code);
    }
}
