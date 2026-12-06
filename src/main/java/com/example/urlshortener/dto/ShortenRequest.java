package com.example.urlshortener.dto;

import com.example.urlshortener.validation.ValidHttpUrl;
import jakarta.validation.constraints.NotBlank;

/**
 * Request payload for creating or updating a shortened URL.
 */
public record ShortenRequest(
        @NotBlank(message = "url is required")
        @ValidHttpUrl
        String url
) {
}
