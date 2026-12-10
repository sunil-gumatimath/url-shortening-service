package com.example.urlshortener;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.example.urlshortener.config.ShortenerProperties;
import com.example.urlshortener.model.ShortUrl;
import com.example.urlshortener.repository.ShortUrlRepository;
import com.example.urlshortener.service.ShortCodeGenerator;
import com.example.urlshortener.service.ShortUrlService;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.net.URI;
import java.sql.SQLException;
import java.time.Instant;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.Set;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import org.junit.jupiter.api.Test;
import org.mockito.Mockito;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.support.SimpleTransactionStatus;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * Prompt 4 falsification suite. PROVEN tests assert invariants that hold;
 * CE tests assert CURRENT counterexample behaviour (they fail when the bug is fixed,
 * signalling that docs/delusional-prompts-report.md must be updated).
 */
@SpringBootTest
@AutoConfigureMockMvc
class InvariantFalsificationTest {

    @Autowired
    private MockMvc mvc;

    @Autowired
    private ObjectMapper mapper;

    @Autowired
    private ShortUrlService service;

    @Autowired
    private ShortUrlRepository repository;

    @Autowired
    private ShortCodeGenerator generator;

    private String createViaHttp(String url) throws Exception {
        String body = mvc.perform(post("/shorten").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"url\":\"" + url + "\"}"))
                .andExpect(status().isCreated()).andReturn().getResponse().getContentAsString();
        return mapper.readTree(body).get("shortCode").asText();
    }

    // ---------- invariant holds (proof + falsification attempts failed to break it) ----------

    @Test
    void generatorEmitsExactLengthAlphabet() {
        Random rng = new Random(7);
        for (int i = 0; i < 200; i++) {
            int len = 4 + rng.nextInt(29);
            assertThat(generator.generate(len)).matches("[0-9A-Za-z]{" + len + "}");
        }
    }

    @Test
    void generatorDigitsRoughlyUniform() {
        Map<Character, Integer> counts = new HashMap<>();
        for (int i = 0; i < 62_000; i++) {
            counts.merge(generator.generate(1).charAt(0), 1, Integer::sum);
        }
        assertThat(counts.keySet()).hasSize(62);
        assertThat(counts.values()).allMatch(c -> c > 100); // expected 1000/bucket, sd ~31: >100 is 29 sigma away
    }

    @Test
    void parallelCreatesYieldDistinctCodes() throws Exception {
        ExecutorService pool = Executors.newFixedThreadPool(8);
        List<Future<String>> futures = new ArrayList<>();
        for (int i = 0; i < 120; i++) {
            int n = i;
            futures.add(pool.submit(() -> service.create("https://example.com/p/" + n).shortCode()));
        }
        Set<String> codes = new HashSet<>();
        try {
            for (Future<String> f : futures) {
                codes.add(f.get());
            }
        } finally {
            pool.shutdownNow();
        }
        assertThat(codes).hasSize(120);
    }

    @Test
    void statsNeverIncrementsAndUnknownCodesAlways404() throws Exception {
        String code = createViaHttp("https://example.com/invariant");
        for (int i = 0; i < 5; i++) {
            mvc.perform(get("/shorten/" + code + "/stats")).andExpect(status().isOk())
                    .andExpect(org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath("$.accessCount").value(0));
        }
        // Hyphen can never appear in a generated code, so these are guaranteed unknown (20 trials).
        Random rng = new Random(99);
        for (int i = 0; i < 20; i++) {
            String unknown = "missing-" + rng.nextInt(1_000_000);
            mvc.perform(get("/shorten/" + unknown)).andExpect(status().isNotFound());
            mvc.perform(get("/shorten/" + unknown + "/stats")).andExpect(status().isNotFound());
            mvc.perform(put("/shorten/" + unknown).contentType(MediaType.APPLICATION_JSON)
                    .content("{\"url\":\"https://example.com/x\"}")).andExpect(status().isNotFound());
            mvc.perform(delete("/shorten/" + unknown)).andExpect(status().isNotFound());
        }
    }

    @Test
    void deletedCodeStaysGoneUntilRecreated() throws Exception {
        String code = createViaHttp("https://example.com/gone-soon");
        mvc.perform(delete("/shorten/" + code)).andExpect(status().isNoContent());
        mvc.perform(get("/shorten/" + code)).andExpect(status().isNotFound());
        mvc.perform(get("/shorten/" + code + "/stats")).andExpect(status().isNotFound());
        mvc.perform(delete("/shorten/" + code)).andExpect(status().isNotFound());
    }

    // ---------- counterexamples (current behaviour documented) ----------

    @Test
    void ce_invalidPortAccepted() throws Exception {
        // CE-1: URI parses port 99999; validator only checks scheme/host, so an unroutable URL is stored.
        mvc.perform(post("/shorten").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"url\":\"http://example.com:99999/x\"}"))
                .andExpect(status().isCreated());
    }

    @Test
    void ce_serviceBypassesValidationAndPoisonsRedirect() {
        // CE-2: validation lives only at the HTTP boundary. Direct service callers store anything.
        // (a) "not-a-url" parses as a RELATIVE URI: redirect Location would not be absolute.
        var created = service.create("not-a-url");
        assertThat(repository.findByShortCode(created.shortCode())).isPresent();
        String relative = service.getAndIncrementAccess(created.shortCode());
        assertThat(URI.create(relative).isAbsolute()).isFalse();
        assertThat(service.getStats(created.shortCode()).accessCount()).isEqualTo(1);

        // (b) "not a url" (space): increment commits, then controller's URI.create throws -> 500 after counting.
        var poisoned = service.create("not a url");
        String spaced = service.getAndIncrementAccess(poisoned.shortCode());
        assertThatThrownBy(() -> URI.create(spaced)).isInstanceOf(IllegalArgumentException.class);
        assertThat(service.getStats(poisoned.shortCode()).accessCount()).isEqualTo(1);
    }

    @Test
    void ce_nullUrlNpeAtServiceLayer() {
        // CE-3: no null guard in service; HTTP layer is shielded by @NotBlank.
        assertThatThrownBy(() -> service.create(null)).isInstanceOf(NullPointerException.class);
    }

    @Test
    void ce_caseVariantCodesCoexist() {
        // CE-4: uniqueness is case-sensitive (DB collation + alphabet contains both cases).
        Instant now = Instant.now();
        repository.saveAndFlush(new ShortUrl("https://example.com/upper", "AbC9zz", now));
        repository.saveAndFlush(new ShortUrl("https://example.com/lower", "aBc9zz", now));
        assertThat(repository.findByShortCode("AbC9zz")).isPresent();
        assertThat(repository.findByShortCode("aBc9zz")).isPresent();
    }

    @Test
    void ce_updatedAtCanPrecedeCreatedAt() {
        // CE-5: nothing enforces updatedAt >= createdAt; service passes wall-clock Instant.now().
        Instant created = Instant.parse("2026-01-01T00:00:00Z");
        ShortUrl entity = new ShortUrl("https://example.com/a", "codeE5", created);
        entity.updateUrl("https://example.com/b", created.minusSeconds(3600));
        assertThat(entity.getUpdatedAt()).isBefore(entity.getCreatedAt());
    }

    @Test
    void ce_routingAndMethodErrorsBreakErrorShape() throws Exception {
        // CE-6: only service/validation errors use ErrorResponse shape (message+fieldErrors).
        // Routing 404 / 405 fall through to Spring's default handling: under MockMvc the body is
        // empty (no container error dispatch); live Tomcat returns Boot's {timestamp,status,error,path}.
        String routingBody = mvc.perform(get("/no-such-route"))
                .andExpect(status().isNotFound()).andReturn().getResponse().getContentAsString();
        assertThat(routingBody).doesNotContain("\"message\"").doesNotContain("\"fieldErrors\"");

        String methodBody = mvc.perform(patch("/shorten/abc123").contentType(MediaType.APPLICATION_JSON).content("{}"))
                .andExpect(status().isMethodNotAllowed()).andReturn().getResponse().getContentAsString();
        assertThat(methodBody).doesNotContain("\"fieldErrors\"");

        String apiBody = mvc.perform(get("/shorten/nope99/stats"))
                .andExpect(status().isNotFound()).andReturn().getResponse().getContentAsString();
        assertThat(apiBody).contains("\"message\"").contains("\"timestamp\"");
    }

    @Test
    void ce_collisionExhaustionThrowsIllegalState() {
        // CE-7: exhausting retries throws IllegalStateException; GlobalExceptionHandler has no
        // handler for it, so HTTP callers get Spring's default 500 shape, not ErrorResponse.
        PlatformTransactionManager tm = new PlatformTransactionManager() {
            @Override public org.springframework.transaction.TransactionStatus getTransaction(TransactionDefinition d) {
                return new SimpleTransactionStatus();
            }
            @Override public void commit(org.springframework.transaction.TransactionStatus s) { }
            @Override public void rollback(org.springframework.transaction.TransactionStatus s) { }
        };
        ShortUrlRepository failingRepo = Mockito.mock(ShortUrlRepository.class);
        Mockito.when(failingRepo.saveAndFlush(Mockito.any())).thenThrow(
                new DataIntegrityViolationException("dup", new SQLException("unique")));

        ShortCodeGenerator fixed = new ShortCodeGenerator() {
            @Override public String generate(int length) { return "AAAAAA"; }
        };
        ShortUrlService svc = new ShortUrlService(failingRepo, fixed, new ShortenerProperties(6, 2), new TransactionTemplate(tm));
        assertThatThrownBy(() -> svc.create("https://example.com/x"))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("2 attempts");
        Mockito.verify(failingRepo, Mockito.times(2)).saveAndFlush(Mockito.any());
    }
}
