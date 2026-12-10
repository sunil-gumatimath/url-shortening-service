package com.example.urlshortener;

import static org.assertj.core.api.Assertions.assertThat;

import com.example.urlshortener.config.ShortenerProperties;
import com.example.urlshortener.validation.HttpUrlValidator;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicReference;
import net.jqwik.api.Arbitraries;
import net.jqwik.api.Arbitrary;
import net.jqwik.api.Assume;
import net.jqwik.api.Example;
import net.jqwik.api.ForAll;
import net.jqwik.api.Combinators;
import net.jqwik.api.constraints.IntRange;
import net.jqwik.api.Property;
import net.jqwik.api.Provide;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;
import org.springframework.context.annotation.Configuration;

/**
 * Property tests for bugs fixed in git history (no Spring test context needed):
 * codeLength bounds vs the 32-char DB column (f06ec81), URL validator contract.
 */
class BugPropertyTest {

    private final HttpUrlValidator validator = new HttpUrlValidator();

    @Provide
    Arbitrary<String> validUrls() {
        Arbitrary<String> host = Arbitraries.strings().alpha().ofMinLength(1).ofMaxLength(8);
        Arbitrary<String> path = Arbitraries.strings().alpha().ofMinLength(0).ofMaxLength(12);
        return Combinators.combine(host, path).as((h, p) -> "https://" + h + ".example.com/" + p);
    }

    @Property
    void generatedValidUrlsAreAccepted(@ForAll("validUrls") String url) {
        assertThat(validator.isValid(url, null)).isTrue();
    }

    @Provide
    Arbitrary<String> nonHttpSchemes() {
        return Arbitraries.of("ftp", "file", "ws", "wss", "javascript", "data", "mailto", "http2", "htp", "htt");
    }

    @Property
    void nonHttpSchemesAreRejected(@ForAll("nonHttpSchemes") String scheme) {
        assertThat(validator.isValid(scheme + "://example.com/path", null)).isFalse();
    }

    @Property
    void overlongUrlsAreRejected(@ForAll @IntRange(min = 2048, max = 5000) int length) {
        String url = "https://example.com/" + "a".repeat(Math.max(0, length - 20));
        Assume.that(url.length() > 2048);
        assertThat(validator.isValid(url, null)).isFalse();
    }

    @Property
    void blankUrlsDeferToNotBlank(@ForAll @IntRange(min = 0, max = 20) int length) {
        // Contract: null/blank returns true here; @NotBlank on the request rejects it upstream.
        assertThat(validator.isValid(" ".repeat(length), null)).isTrue();
        assertThat(validator.isValid(null, null)).isTrue();
    }

    // --- f06ec81: codeLength > 32 exceeded the short_code column length (32); startup must reject it.

    private final ApplicationContextRunner contextRunner = new ApplicationContextRunner()
            .withUserConfiguration(TestConfiguration.class);

    private boolean binds(String... props) {
        AtomicBoolean failed = new AtomicBoolean();
        contextRunner.withPropertyValues(props).run(ctx -> failed.set(ctx.getStartupFailure() != null));
        return !failed.get();
    }

    @Property(tries = 100)
    void codeLengthBindsIffWithinDbColumnLimit(@ForAll int codeLength) {
        boolean ok = binds("app.shortener.code-length=" + codeLength, "app.shortener.max-collision-retries=10");
        assertThat(ok).isEqualTo(codeLength >= 4 && codeLength <= 32);
    }

    @Property(tries = 100)
    void maxCollisionRetriesBindsIffAtLeastOne(@ForAll int retries) {
        boolean ok = binds("app.shortener.code-length=6", "app.shortener.max-collision-retries=" + retries);
        assertThat(ok).isEqualTo(retries >= 1);
    }

    @Example
    void absentPropertiesUseDefaults() {
        AtomicReference<ShortenerProperties> ref = new AtomicReference<>();
        contextRunner.run(ctx -> ref.set(ctx.getBean(ShortenerProperties.class)));
        assertThat(ref.get().codeLength()).isEqualTo(6);
        assertThat(ref.get().maxCollisionRetries()).isEqualTo(10);
    }

    @Configuration(proxyBeanMethods = false)
    @EnableConfigurationProperties(ShortenerProperties.class)
    static class TestConfiguration {
    }
}
