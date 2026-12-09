package com.example.urlshortener;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import java.nio.file.Files;
import java.nio.file.Path;

@SpringBootTest
@AutoConfigureMockMvc
class ShortUrlControllerTest {

    @Autowired
    private MockMvc mvc;

    @Autowired
    private ObjectMapper mapper;

    private String createCode(String url) throws Exception {
        MvcResult result = mvc.perform(post("/shorten")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"url\":\"" + url + "\"}"))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.url").value(url))
                .andExpect(jsonPath("$.shortCode").isNotEmpty())
                .andExpect(jsonPath("$.createdAt").exists())
                .andReturn();
        JsonNode body = mapper.readTree(result.getResponse().getContentAsString());
        return body.get("shortCode").asText();
    }

    @Test
    void defaultDatasourceDoesNotEnableH2MixedMode() throws Exception {
        String properties = Files.readString(Path.of("src/main/resources/application.properties"));

        org.assertj.core.api.Assertions.assertThat(properties).doesNotContain("AUTO_SERVER");
        org.assertj.core.api.Assertions.assertThat(properties).contains("spring.datasource.password=${H2_PASSWORD:}");
    }

    @Test
    void createStartsWithZeroAccessCount() throws Exception {
        String code = createCode("https://example.com/initial");
        mvc.perform(get("/shorten/" + code + "/stats")).andExpect(status().isOk())
                .andExpect(jsonPath("$.accessCount").value(0));
    }

    @Test
    void createRejectsInvalidUrl() throws Exception {
        mvc.perform(post("/shorten")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"url\":\"not-a-url\"}"))
                .andExpect(status().isBadRequest());
    }

    @Test
    void getIncrementsAccessCountVisibleInStats() throws Exception {
        String code = createCode("https://example.com/a/long/path");
        mvc.perform(get("/shorten/" + code)).andExpect(status().isFound())
                .andExpect(org.springframework.test.web.servlet.result.MockMvcResultMatchers.header()
                        .string("Location", "https://example.com/a/long/path"));
        mvc.perform(get("/shorten/" + code)).andExpect(status().isFound())
                .andExpect(org.springframework.test.web.servlet.result.MockMvcResultMatchers.header()
                        .string("Location", "https://example.com/a/long/path"));
        mvc.perform(get("/shorten/" + code + "/stats")).andExpect(status().isOk())
                .andExpect(jsonPath("$.accessCount").value(2));
    }

    @Test
    void updateChangesUrl() throws Exception {
        String code = createCode("https://example.com/old");
        mvc.perform(get("/shorten/" + code)).andExpect(status().isFound());
        mvc.perform(put("/shorten/" + code)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"url\":\"https://example.com/new\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.url").value("https://example.com/new"));
        mvc.perform(get("/shorten/" + code + "/stats")).andExpect(status().isOk())
                .andExpect(jsonPath("$.accessCount").value(1));
    }

    @Test
    void deleteRemovesLink() throws Exception {
        String code = createCode("https://example.com/gone");
        mvc.perform(delete("/shorten/" + code)).andExpect(status().isNoContent());
        mvc.perform(get("/shorten/" + code)).andExpect(status().isNotFound());
    }

    @Test
    void malformedJsonReturns400() throws Exception {
        mvc.perform(post("/shorten")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{"))
                .andExpect(status().isBadRequest());
    }

    @Test
    void unknownCodeUpdateReturns404() throws Exception {
        mvc.perform(put("/shorten/nope99")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"url\":\"https://example.com/new\"}"))
                .andExpect(status().isNotFound());
    }

    @Test
    void unknownCodeReturns404() throws Exception {
        mvc.perform(get("/shorten/nope99")).andExpect(status().isNotFound());
        mvc.perform(get("/shorten/nope99/stats")).andExpect(status().isNotFound());
        mvc.perform(delete("/shorten/nope99")).andExpect(status().isNotFound());
    }
}
