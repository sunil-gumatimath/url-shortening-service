package com.example.urlshortener.validation;

import jakarta.validation.ConstraintValidator;
import jakarta.validation.ConstraintValidatorContext;
import java.net.URI;

/**
 * Bean Validation validator ensuring a URL uses http/https and includes a host.
 */
public class HttpUrlValidator implements ConstraintValidator<ValidHttpUrl, String> {

    private static final int MAX_URL_LENGTH = 2048;

    @Override
    public boolean isValid(String value, ConstraintValidatorContext context) {
        if (value == null || value.isBlank()) {
            return true;
        }
        if (value.length() > MAX_URL_LENGTH) {
            return false;
        }
        try {
            URI uri = URI.create(value);
            String scheme = uri.getScheme();
            if (scheme == null || (!scheme.equalsIgnoreCase("http") && !scheme.equalsIgnoreCase("https"))) {
                return false;
            }
            int port = uri.getPort();
            boolean portOk = port == -1 || (port >= 1 && port <= 65535);
            return uri.isAbsolute() && uri.getHost() != null && !uri.getHost().isBlank() && portOk;
        } catch (IllegalArgumentException ex) {
            return false;
        }
    }
}
