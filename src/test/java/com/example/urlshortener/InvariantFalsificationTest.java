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
import com.example.urlshortener.exception.GlobalExceptionHandler;
import com.example.urlshortener.exception.ShortCodeGenerationException;
import com.example.urlshortener.exception.ShortUrlNotFoundException;
import com.example.urlshortener.model.ShortUrl;
import com.example.urlshortener.repository.ShortUrlRepository;
import com.example.urlshortener.service.ShortCodeGenerator;
import com.example.urlshortener.service.ShortUrlService;
import com.fasterxml.jackson.databind.ObjectMapper;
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
 * Prompt 4 falsification suite. Hold-properties assert invariants that hold;
 * former CE tests now assert the FIXED behaviour (see docs/delusional-prompts-report.md
 * fix log). CE-4 (case-variant codes) remains by design.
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

    // ---------- former counterexamples, now fixed (assert correct behaviour) ----------

    @Test
    void invalidPortsRejectedValidEdgePortAccepted() throws Exception {
        // CE-1 fixed: port must be in 1..65535 when present.
        for (String bad : List.of("http://example.com:99999/x", "http://example.com:65536/x", "http://example.com:0/x")) {
            mvc.perform(post("/shorten").contentType(MediaType.APPLICATION_JSON)
                            .content("{\"url\":\"" + bad + "\"}"))
                    .andExpect(status().isBadRequest());
        }
        mvc.perform(post("/shorten").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"url\":\"http://example.com:65535/x\"}"))
                .andExpect(status().isCreated());
    }

    @Test
    void serviceRejectsInvalidUrls() {
        // CE-2 fixed: validation also lives at the service boundary, so poisoned rows cannot be stored.
        assertThatThrownBy(() -> service.create("not-a-url"))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> service.create("not a url"))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> service.create("http://example.com:99999/x"))
                .isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void serviceRejectsNullUrlWithIllegalArgumentNotNpe() {
        // CE-3 fixed.
        assertThatThrownBy(() -> service.create(null))
                .isInstanceOf(IllegalArgumentException.class).hasMessageContaining("url is required");
        var created = service.create("https://example.com/still-valid");
        assertThatThrownBy(() -> service.update(created.shortCode(), null))
                .isInstanceOf(IllegalArgumentException.class);
        assertThat(service.getStats(created.shortCode()).url()).isEqualTo("https://example.com/still-valid");
    }

    @Test
    void ce_caseVariantCodesCoexist() {
        // CE-4 (by design, unchanged): uniqueness is exact-match, case-sensitive.
        Instant now = Instant.now();
        repository.saveAndFlush(new ShortUrl("https://example.com/upper", "AbC9zz", now));
        repository.saveAndFlush(new ShortUrl("https://example.com/lower", "aBc9zz", now));
        assertThat(repository.findByShortCode("AbC9zz")).isPresent();
        assertThat(repository.findByShortCode("aBc9zz")).isPresent();
    }

    @Test
    void updatedAtNeverMovesBackwards() {
        // CE-5 fixed: updateUrl clamps a backwards instant to the current updatedAt.
        Instant created = Instant.parse("2026-01-01T00:00:00Z");
        ShortUrl entity = new ShortUrl("https://example.com/a", "codeE5", created);
        entity.updateUrl("https://example.com/b", created.minusSeconds(3600));
        assertThat(entity.getUpdatedAt()).isEqualTo(created);
        Instant later = created.plusSeconds(600);
        entity.updateUrl("https://example.com/c", later);
        entity.updateUrl("https://example.com/d", created.plusSeconds(1));
        assertThat(entity.getUpdatedAt()).isEqualTo(later);
        assertThat(entity.getUrl()).isEqualTo("https://example.com/d");
    }

    @Test
    void routingAndMethodErrorsUseErrorResponseShape() throws Exception {
        // CE-6 fixed: routing 404 / 405 return the same ErrorResponse shape as API errors.
        String routingBody = mvc.perform(get("/no-such-route"))
                .andExpect(status().isNotFound()).andReturn().getResponse().getContentAsString();
        assertThat(routingBody).contains("\"message\"").contains("\"timestamp\"").doesNotContain("\"path\"");

        String methodBody = mvc.perform(patch("/shorten/abc123").contentType(MediaType.APPLICATION_JSON).content("{}"))
                .andExpect(status().isMethodNotAllowed()).andReturn().getResponse().getContentAsString();
        assertThat(methodBody).contains("\"message\"").doesNotContain("\"path\"");

        String apiBody = mvc.perform(get("/shorten/nope99/stats"))
                .andExpect(status().isNotFound()).andReturn().getResponse().getContentAsString();
        assertThat(apiBody).contains("\"message\"").contains("\"timestamp\"");
    }

    @Test
    void collisionExhaustionThrowsShortCodeGenerationExceptionMappedTo503() {
        // CE-7 fixed: dedicated exception, GlobalExceptionHandler maps it to a shaped 503.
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
                .isInstanceOf(ShortCodeGenerationException.class)
                .hasMessageContaining("2 attempts");
        Mockito.verify(failingRepo, Mockito.times(2)).saveAndFlush(Mockito.any());

        var response = new GlobalExceptionHandler().onShortCodeGenerationFailure(
                new ShortCodeGenerationException("Unable to generate a unique short code after 2 attempts"));
        assertThat(response.getStatusCode().value()).isEqualTo(503);
        assertThat(response.getBody()).isNotNull();
        assertThat(response.getBody().status()).isEqualTo(503);
        assertThat(response.getBody().message()).contains("2 attempts");
    }

    @Test
    void updateReturns404WhenRowVanishesDuringUpdate() {
        // CE-9 fixed: update is a single conditional UPDATE; 0 affected rows (concurrent DELETE
        // won the race) must surface as 404, never a phantom 200. Mocked row-count is the
        // deterministic stand-in for the race window, which is black-box indistinguishable.
        ShortUrlRepository repo = Mockito.mock(ShortUrlRepository.class);
        Mockito.when(repo.updateUrlByShortCode(Mockito.eq("gone42"), Mockito.anyString(), Mockito.any(Instant.class)))
                .thenReturn(0);
        ShortUrlService svc = new ShortUrlService(repo, new ShortCodeGenerator(),
                new ShortenerProperties(6, 10), new TransactionTemplate(fakeTransactionManager()));
        assertThatThrownBy(() -> svc.update("gone42", "https://example.com/new"))
                .isInstanceOf(ShortUrlNotFoundException.class);
        Mockito.verify(repo).updateUrlByShortCode(Mockito.eq("gone42"),
                Mockito.eq("https://example.com/new"), Mockito.any(Instant.class));
    }

    private static PlatformTransactionManager fakeTransactionManager() {
        return new PlatformTransactionManager() {
            @Override public org.springframework.transaction.TransactionStatus getTransaction(TransactionDefinition d) {
                return new SimpleTransactionStatus();
            }
            @Override public void commit(org.springframework.transaction.TransactionStatus s) { }
            @Override public void rollback(org.springframework.transaction.TransactionStatus s) { }
        };
    }
}
