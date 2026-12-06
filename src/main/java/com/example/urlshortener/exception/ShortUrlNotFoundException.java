package com.example.urlshortener.exception;

/**
 * Thrown when a requested short code does not exist.
 */
public class ShortUrlNotFoundException extends RuntimeException {

    public ShortUrlNotFoundException(String shortCode) {
        super("Short URL not found for code: " + shortCode);
    }
}
