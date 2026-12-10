package com.example.urlshortener.model;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.time.Instant;
import org.hibernate.annotations.DynamicUpdate;

/**
 * Persistent entity representing a shortened URL mapping and its access count.
 */
@Entity
@Table(name = "short_urls")
@DynamicUpdate // URL updates flush only changed columns, so they cannot overwrite a concurrent access_count increment with a stale value.
public class ShortUrl {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(nullable = false, length = 2048)
    private String url;

    @Column(name = "short_code", nullable = false, unique = true, length = 32)
    private String shortCode;

    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;

    @Column(name = "updated_at", nullable = false)
    private Instant updatedAt;

    @Column(name = "access_count", nullable = false)
    private long accessCount;

    protected ShortUrl() {
    }

    public ShortUrl(String url, String shortCode, Instant now) {
        this.url = url;
        this.shortCode = shortCode;
        this.createdAt = now;
        this.updatedAt = now;
        this.accessCount = 0L;
    }

    public Long getId() {
        return id;
    }

    public String getUrl() {
        return url;
    }

    public String getShortCode() {
        return shortCode;
    }

    public Instant getCreatedAt() {
        return createdAt;
    }

    public Instant getUpdatedAt() {
        return updatedAt;
    }

    public long getAccessCount() {
        return accessCount;
    }

    public void updateUrl(String newUrl, Instant now) {
        this.url = newUrl;
        // Clamp backwards clock values so updatedAt never precedes the previous timestamp.
        this.updatedAt = now.isBefore(this.updatedAt) ? this.updatedAt : now;
    }
}
