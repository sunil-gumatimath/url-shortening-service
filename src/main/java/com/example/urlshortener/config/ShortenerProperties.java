package com.example.urlshortener.config;

import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.Max;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.validation.annotation.Validated;

/**
 * Configuration properties for short code generation.
 */
@Validated
@ConfigurationProperties(prefix = "app.shortener")
public class ShortenerProperties {

    @Min(4)
    @Max(32)
    private int codeLength = 6;

    @Min(1)
    private int maxCollisionRetries = 10;

    public int getCodeLength() {
        return codeLength;
    }

    public void setCodeLength(int codeLength) {
        this.codeLength = codeLength;
    }

    public int getMaxCollisionRetries() {
        return maxCollisionRetries;
    }

    public void setMaxCollisionRetries(int maxCollisionRetries) {
        this.maxCollisionRetries = maxCollisionRetries;
    }
}
