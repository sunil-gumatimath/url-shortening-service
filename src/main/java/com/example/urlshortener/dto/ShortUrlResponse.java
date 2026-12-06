package com.example.urlshortener.dto;

import com.example.urlshortener.model.ShortUrl;
import java.time.Instant;

/**
 * Response payload representing a shortened URL record.
 */
public record ShortUrlResponse(
        String id,
        String url,
        String shortCode,
        Instant createdAt,
        Instant updatedAt
) {
    public static ShortUrlResponse from(ShortUrl entity) {
        return new ShortUrlResponse(
                String.valueOf(entity.getId()),
                entity.getUrl(),
                entity.getShortCode(),
                entity.getCreatedAt(),
                entity.getUpdatedAt()
        );
    }
}
