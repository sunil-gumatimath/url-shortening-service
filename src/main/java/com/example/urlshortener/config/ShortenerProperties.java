package com.example.urlshortener.config;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;
import org.springframework.validation.annotation.Validated;

/**
 * Configuration properties for short code generation.
 */
@Validated
@ConfigurationProperties(prefix = "app.shortener")
public record ShortenerProperties(
        @Min(4) @Max(32) @DefaultValue("6") int codeLength,
        @Min(1) @DefaultValue("10") int maxCollisionRetries
) {
}
