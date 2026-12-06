package com.example.urlshortener.dto;

import com.example.urlshortener.model.ShortUrl;
import java.time.Instant;

/**
 * Response payload representing a shortened URL record including its access count.
 */
public record ShortUrlStatsResponse(
        String id,
        String url,
        String shortCode,
        Instant createdAt,
        Instant updatedAt,
        long accessCount
) {
    public static ShortUrlStatsResponse from(ShortUrl entity) {
        return new ShortUrlStatsResponse(
                String.valueOf(entity.getId()),
                entity.getUrl(),
                entity.getShortCode(),
                entity.getCreatedAt(),
                entity.getUpdatedAt(),
                entity.getAccessCount()
        );
    }
}
