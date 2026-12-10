package com.example.urlshortener.exception;

/**
 * Thrown when a unique short code cannot be generated within the retry budget.
 */
public class ShortCodeGenerationException extends RuntimeException {

    public ShortCodeGenerationException(String message) {
        super(message);
    }

    public ShortCodeGenerationException(String message, Throwable cause) {
        super(message, cause);
    }
}
