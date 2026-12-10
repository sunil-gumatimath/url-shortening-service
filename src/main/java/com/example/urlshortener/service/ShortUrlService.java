package com.example.urlshortener.service;

import com.example.urlshortener.config.ShortenerProperties;
import com.example.urlshortener.dto.ShortUrlResponse;
import com.example.urlshortener.exception.ShortCodeGenerationException;
import com.example.urlshortener.exception.ShortUrlNotFoundException;
import com.example.urlshortener.model.ShortUrl;
import com.example.urlshortener.repository.ShortUrlRepository;
import com.example.urlshortener.validation.HttpUrlValidator;
import java.time.Instant;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * Application service managing short URL creation, retrieval, updates, deletion, and statistics.
 */
@Service
public class ShortUrlService {

    private final ShortUrlRepository repository;
    private final ShortCodeGenerator codeGenerator;
    private final ShortenerProperties properties;
    private static final HttpUrlValidator URL_VALIDATOR = new HttpUrlValidator();

    private final TransactionTemplate transactionTemplate;

    public ShortUrlService(
            ShortUrlRepository repository,
            ShortCodeGenerator codeGenerator,
            ShortenerProperties properties,
            TransactionTemplate transactionTemplate
    ) {
        this.repository = repository;
        this.codeGenerator = codeGenerator;
        this.properties = properties;
        this.transactionTemplate = transactionTemplate;
    }

    public ShortUrlResponse create(String url) {
        String normalizedUrl = requireValidUrl(url);
        int maxRetries = properties.maxCollisionRetries();
        int codeLength = properties.codeLength();

        for (int attempt = 0; attempt < maxRetries; attempt++) {
            String candidateCode = codeGenerator.generate(codeLength);
            try {
                ShortUrl saved = transactionTemplate.execute(status -> {
                    Instant now = Instant.now();
                    return repository.saveAndFlush(new ShortUrl(normalizedUrl, candidateCode, now));
                });
                if (saved != null) {
                    return ShortUrlResponse.from(saved);
                }
            } catch (DataIntegrityViolationException ex) {
                if (attempt == maxRetries - 1) {
                    throw new ShortCodeGenerationException("Unable to generate a unique short code after " + maxRetries + " attempts", ex);
                }
            }
        }
        throw new ShortCodeGenerationException("Unable to generate a unique short code");
    }

    @Transactional
    public String getAndIncrementAccess(String shortCode) {
        int updatedRows = repository.incrementAccessCount(shortCode);
        if (updatedRows == 0) {
            throw new ShortUrlNotFoundException(shortCode);
        }
        return repository.findUrlByShortCode(shortCode)
                .orElseThrow(() -> new ShortUrlNotFoundException(shortCode));
    }

    @Transactional
    public ShortUrlResponse update(String shortCode, String newUrl) {
        String normalizedUrl = requireValidUrl(newUrl);
        // Single conditional UPDATE: 0 affected rows means the row vanished (concurrent DELETE),
        // which must be a 404 rather than a phantom success from a stale entity flush.
        int updatedRows = repository.updateUrlByShortCode(shortCode, normalizedUrl, Instant.now());
        if (updatedRows == 0) {
            throw new ShortUrlNotFoundException(shortCode);
        }
        ShortUrl entity = repository.findByShortCode(shortCode)
                .orElseThrow(() -> new ShortUrlNotFoundException(shortCode));
        return ShortUrlResponse.from(entity);
    }

    private static String requireValidUrl(String url) {
        if (url == null || url.isBlank()) {
            throw new IllegalArgumentException("url is required");
        }
        String trimmed = url.trim();
        if (!URL_VALIDATOR.isValid(trimmed, null)) {
            throw new IllegalArgumentException("must be a valid absolute HTTP or HTTPS URL");
        }
        return trimmed;
    }

    @Transactional
    public void delete(String shortCode) {
        long deletedCount = repository.deleteByShortCode(shortCode);
        if (deletedCount == 0) {
            throw new ShortUrlNotFoundException(shortCode);
        }
    }

    @Transactional(readOnly = true)
    public ShortUrlResponse getStats(String shortCode) {
        ShortUrl entity = repository.findByShortCode(shortCode)
                .orElseThrow(() -> new ShortUrlNotFoundException(shortCode));
        return ShortUrlResponse.fromWithAccessCount(entity);
    }
}
