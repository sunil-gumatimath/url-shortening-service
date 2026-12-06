package com.example.urlshortener.service;

import com.example.urlshortener.config.ShortenerProperties;
import com.example.urlshortener.dto.ShortUrlResponse;
import com.example.urlshortener.dto.ShortUrlStatsResponse;
import com.example.urlshortener.exception.ShortUrlNotFoundException;
import com.example.urlshortener.model.ShortUrl;
import com.example.urlshortener.repository.ShortUrlRepository;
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
        String normalizedUrl = url.trim();
        int maxRetries = properties.getMaxCollisionRetries();
        int codeLength = properties.getCodeLength();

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
                    throw new IllegalStateException("Unable to generate a unique short code after " + maxRetries + " attempts", ex);
                }
            }
        }
        throw new IllegalStateException("Unable to generate a unique short code");
    }

    @Transactional
    public ShortUrlResponse getAndIncrementAccess(String shortCode) {
        int updatedRows = repository.incrementAccessCount(shortCode);
        if (updatedRows == 0) {
            throw new ShortUrlNotFoundException(shortCode);
        }
        ShortUrl entity = repository.findByShortCode(shortCode)
                .orElseThrow(() -> new ShortUrlNotFoundException(shortCode));
        return ShortUrlResponse.from(entity);
    }

    @Transactional
    public ShortUrlResponse update(String shortCode, String newUrl) {
        ShortUrl entity = repository.findByShortCode(shortCode)
                .orElseThrow(() -> new ShortUrlNotFoundException(shortCode));
        entity.updateUrl(newUrl.trim(), Instant.now());
        ShortUrl saved = repository.saveAndFlush(entity);
        return ShortUrlResponse.from(saved);
    }

    @Transactional
    public void delete(String shortCode) {
        long deletedCount = repository.deleteByShortCode(shortCode);
        if (deletedCount == 0) {
            throw new ShortUrlNotFoundException(shortCode);
        }
    }

    @Transactional(readOnly = true)
    public ShortUrlStatsResponse getStats(String shortCode) {
        ShortUrl entity = repository.findByShortCode(shortCode)
                .orElseThrow(() -> new ShortUrlNotFoundException(shortCode));
        return ShortUrlStatsResponse.from(entity);
    }
}
