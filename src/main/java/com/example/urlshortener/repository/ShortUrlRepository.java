package com.example.urlshortener.repository;

import com.example.urlshortener.model.ShortUrl;
import java.time.Instant;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

/**
 * Spring Data JPA repository for {@link ShortUrl} records.
 */
public interface ShortUrlRepository extends JpaRepository<ShortUrl, Long> {

    Optional<ShortUrl> findByShortCode(String shortCode);

    @Modifying
    @Query("UPDATE ShortUrl s SET s.accessCount = s.accessCount + 1 WHERE s.shortCode = :shortCode")
    int incrementAccessCount(@Param("shortCode") String shortCode);

    @Query("SELECT s.url FROM ShortUrl s WHERE s.shortCode = :shortCode")
    Optional<String> findUrlByShortCode(@Param("shortCode") String shortCode);

    @Modifying(clearAutomatically = true)
    @Query("UPDATE ShortUrl s SET s.url = :url, "
            + "s.updatedAt = CASE WHEN s.updatedAt > :now THEN s.updatedAt ELSE :now END "
            + "WHERE s.shortCode = :shortCode")
    int updateUrlByShortCode(@Param("shortCode") String shortCode, @Param("url") String url, @Param("now") Instant now);

    long deleteByShortCode(String shortCode);
}
