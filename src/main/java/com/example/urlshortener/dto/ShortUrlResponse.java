package com.example.urlshortener.dto;

import com.example.urlshortener.model.ShortUrl;
import com.fasterxml.jackson.annotation.JsonInclude;
import java.time.Instant;

/**
 * Response payload representing a shortened URL record.
 * {@code accessCount} is present only on stats responses (null is omitted from JSON).
 */
@JsonInclude(JsonInclude.Include.NON_NULL)
public record ShortUrlResponse(
        String id,
        String url,
        String shortCode,
        Instant createdAt,
        Instant updatedAt,
        Long accessCount
) {
    public static ShortUrlResponse from(ShortUrl entity) {
        return new ShortUrlResponse(
                String.valueOf(entity.getId()),
                entity.getUrl(),
                entity.getShortCode(),
                entity.getCreatedAt(),
                entity.getUpdatedAt(),
                null
        );
    }

    public static ShortUrlResponse fromWithAccessCount(ShortUrl entity) {
        return new ShortUrlResponse(
                String.valueOf(entity.getId()),
                entity.getUrl(),
                entity.getShortCode(),
                entity.getCreatedAt(),
                entity.getUpdatedAt(),
                entity.getAccessCount()
        );
    }
}
