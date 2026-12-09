# Production Hardening Implementation Plan

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** Fix the confirmed review findings and close the highest-risk API, configuration, and test gaps.

**Architecture:** Keep the existing Spring Boot/JPA structure. Add startup validation for short-code configuration, secure the default local H2 configuration, use HTTP redirects for the retrieve endpoint, and expand integration coverage around the API contract.

**Tech Stack:** Java 21, Spring Boot 3.4.4, Spring Data JPA, H2, JUnit 5, MockMvc

**Spec:** The review findings from the 2026-12-09 project review and `PLAN.md`.

## Global Constraints

- Preserve all existing endpoints: `POST /shorten`, `PUT /shorten/{code}`, `DELETE /shorten/{code}`, and `GET /shorten/{code}/stats`.
- Return consistent JSON errors for validation and lookup failures.
- Keep the application runnable locally with H2.
- Use test-first changes.

## Review Focus

- Oversized code length must fail application startup, not request handling.
- Retrieval must redirect and increment access count exactly once.
- Unknown update/delete codes must remain `404`.
- Malformed JSON must remain `400`.
- README examples must match initial access count `0`.

---

### Task 1: Bound short-code configuration

**Files:**
- Modify: `src/main/java/com/example/urlshortener/config/ShortenerProperties.java`
- Test: `src/test/java/com/example/urlshortener/ShortenerPropertiesTest.java`

- [ ] Add a failing context test proving `app.shortener.code-length=33` is rejected.
- [ ] Run `mvn -Dtest=ShortenerPropertiesTest test`; expect failure before implementation.
- [ ] Add `@Max(32)` to `codeLength`.
- [ ] Run `mvn -Dtest=ShortenerPropertiesTest test`; expect pass.

### Task 2: Harden the default datasource and redirect retrieval

**Files:**
- Modify: `src/main/resources/application.properties`
- Modify: `src/main/java/com/example/urlshortener/controller/ShortUrlController.java`
- Test: `src/test/java/com/example/urlshortener/ShortUrlControllerTest.java`

- [ ] Add/modify failing tests for H2 AUTO_SERVER removal and for a `302` redirect with `Location` and access-count increment.
- [ ] Run `mvn -Dtest=ShortUrlControllerTest test`; expect failure before implementation.
- [ ] Remove `AUTO_SERVER=TRUE` and use an environment-overridden local H2 password.
- [ ] Change `GET /shorten/{code}` to call the service and return `302 Location: <URL>`.
- [ ] Run `mvn -Dtest=ShortUrlControllerTest test`; expect pass.

### Task 3: Close API test gaps and documentation

**Files:**
- Modify: `src/test/java/com/example/urlshortener/ShortUrlControllerTest.java`
- Modify: `README.md`

- [ ] Add failing tests for malformed JSON, unknown PUT, and zero initial access count.
- [ ] Run `mvn test`; expect failure before implementation.
- [ ] Implement only any missing handlers needed for the test contract.
- [ ] Update README retrieval semantics and access-count example.
- [ ] Run `mvn test`; expect 0 failures.
