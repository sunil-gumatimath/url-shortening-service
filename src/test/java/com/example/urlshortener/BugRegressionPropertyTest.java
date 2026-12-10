package com.example.urlshortener;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.example.urlshortener.service.ShortUrlService;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Random;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;

/**
 * Regression properties for bug d7c226f (URL update overwriting access-count increments).
 * Seeded loops instead of jqwik Spring properties: explicit trial counts keep DB tests fast/stable.
 */
@SpringBootTest
@AutoConfigureMockMvc
class BugRegressionPropertyTest {

    @Autowired
    private MockMvc mvc;

    @Autowired
    private ObjectMapper mapper;

    @Autowired
    private ShortUrlService service;

    private static String randomUrl(Random rng) {
        StringBuilder sb = new StringBuilder("https://example.com/");
        for (int i = 0; i < 8; i++) {
            sb.append((char) ('a' + rng.nextInt(26)));
        }
        return sb.toString();
    }

    private JsonNode create(String url) throws Exception {
        MvcResult result = mvc.perform(post("/shorten")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"url\":\"" + url + "\"}"))
                .andExpect(status().isCreated())
                .andReturn();
        return mapper.readTree(result.getResponse().getContentAsString());
    }

    @Test
    void updatePreservesAccessCountForAnyHopCountAndUrls() throws Exception {
        Random rng = new Random(20261210L);
        for (int trial = 0; trial < 25; trial++) {
            int hops = rng.nextInt(0, 21);
            String before = randomUrl(rng);
            String after = randomUrl(rng);
            JsonNode created = create(before);
            String code = created.get("shortCode").asText();

            for (int i = 0; i < hops; i++) {
                mvc.perform(get("/shorten/" + code))
                        .andExpect(status().isFound())
                        .andExpect(org.springframework.test.web.servlet.result.MockMvcResultMatchers.header()
                                .string("Location", before));
            }
            Instant createdAtBefore = Instant.parse(mapper.readTree(mvc.perform(get("/shorten/" + code + "/stats"))
                    .andExpect(status().isOk()).andReturn().getResponse().getContentAsString())
                    .get("createdAt").asText());

            mvc.perform(put("/shorten/" + code)
                            .contentType(MediaType.APPLICATION_JSON)
                            .content("{\"url\":\"" + after + "\"}"))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.url").value(after))
                    .andExpect(jsonPath("$.shortCode").value(code));

            JsonNode stats = mapper.readTree(mvc.perform(get("/shorten/" + code + "/stats"))
                    .andExpect(status().isOk()).andReturn().getResponse().getContentAsString());
            assertThat(stats.get("accessCount").asLong()).isEqualTo(hops);
            assertThat(Instant.parse(stats.get("createdAt").asText())).isEqualTo(createdAtBefore);
            mvc.perform(get("/shorten/" + code))
                    .andExpect(status().isFound())
                    .andExpect(org.springframework.test.web.servlet.result.MockMvcResultMatchers.header()
                            .string("Location", after));
        }
    }

    @Test
    void concurrentUpdatesNeverLoseIncrements() throws Exception {
        // The actual d7c226f race: PUT loads the entity, increments commit underneath,
        // PUT flushes. @DynamicUpdate must flush only url/updatedAt, never a stale accessCount.
        for (int round = 0; round < 3; round++) {
            String code = service.create("https://example.com/race").shortCode();
            int increments = 60;
            int updates = 15;
            List<String> updateUrls = new ArrayList<>();
            for (int i = 0; i < updates; i++) {
                updateUrls.add("https://example.com/race/" + round + "/" + i);
            }
            ExecutorService pool = Executors.newFixedThreadPool(8);
            List<Future<?>> futures = new ArrayList<>();
            for (int i = 0; i < increments; i++) {
                futures.add(pool.submit(() -> service.getAndIncrementAccess(code)));
            }
            for (String u : updateUrls) {
                futures.add(pool.submit(() -> service.update(code, u)));
            }
            try {
                for (Future<?> f : futures) {
                    f.get();
                }
            } finally {
                pool.shutdownNow();
            }
            assertThat(service.getStats(code).accessCount()).isEqualTo(increments);
            assertThat(service.getStats(code).url()).isIn(updateUrls);
        }
    }
}
