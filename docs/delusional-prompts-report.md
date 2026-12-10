# Delusional Prompts Experiment — Report

Branch: `experiment/delusional-prompts` (from `main` @ `783642f`). Each prompt was attempted
literally, measured, and committed separately so any piece can be cherry-picked or reverted.
Baseline code: Spring Boot 3.4.4 / Java 21, `src/` = 1,455 lines (535 main-Java, 750 static UI),
10 tests, `mvn test` ≈ 14.5 s wall on this machine.

> "Proof" in §4 means a deductive sketch over the code plus documented JPA/Hibernate/H2 and
> `SecureRandom` contracts — **not** a machine-checked proof (Coq/Lean/OpenJML extraction).
> For this stack a machine proof would require modelling Spring/JPA transaction semantics;
> nobody should claim one from a test suite. Randomized tests below are falsification attempts.

## 1. "make this 100x faster" — FAILED (real: ~1.3× redirect, ~1.0× create)

Benchmark: built jar, H2 in-memory, Python `urllib` (new TCP connection per request, which is
also part of the measured cost), 50 warmup + 500 redirects / 200 creates per run, access-count
verified exact (`550`) after every run.

|                         | redirect req/s | create req/s |
|-------------------------|-------:|-------:|
| baseline (3 runs)       | 146–160 | 198–205 |
| after P1 (2 runs)       | 190–203 | 202–210 |

Changes kept (commit `04693b0`): redirect path was `UPDATE` + full-entity `SELECT` + DTO just to
read the URL, now `UPDATE` + URL-only projection; `ShortCodeGenerator` does one
`SecureRandom.nextBytes` with rejection sampling (<248 ⇒ exactly 4 byte values per symbol,
still uniform) instead of 6 `nextInt` calls. All 10 tests pass.

100× would need ≈0.06 ms/req end-to-end. The remaining cost is Tomcat + Spring MVC + a JPA
transaction commit (H2) + a fresh TCP connection per request — none of which our code dominates.
Only semantic cheats (skip the DB increment, cache forever, drop HTTP) could approach it, and
each breaks a §4 invariant. Verdict: the prompt is useful as a *direction* ("find the hot path"),
false as a *target*.

## 2. "delete half the codebase without breaking anything" — FALSE as stated

`src/` baseline for this prompt: 1,467 lines; half ≈ 734.

- **Naïve attempt (commit `d03af6c`, reverted in `f9486b5`):** delete `src/main/resources/static`
  (−750 lines = −51%). `mvn test`: **10/10 pass**. Clean-built jar: `/`, `/index.html`, `/app.js`,
  `/favicon.svg` all **404** (were 200). The suite has zero static-asset coverage, so
  "tests pass" ≠ "nothing broke" — the entire Web UI was the deleted half.
- **Safe attempt (commit `0df66bc`):** `ShortenerProperties` class → validated record
  (`@DefaultValue("6"/"10")` preserves absent-property defaults; explicit 33 still fails binding)
  and merge `ShortUrlStatsResponse` into `ShortUrlResponse` (`accessCount` is `Long`, `NON_NULL`,
  so create/update JSON is byte-identical and stats JSON still carries it — verified live).
  Result: 1,467 → 1,435 src lines (**−2.2%**), main Java 547 → 515. Wire shapes verified live.
- Rejected: minifying JS/HTML or deleting javadoc (deletes *lines*, not code); inlining the
  validator/generator/exception (framework-required ceremony, ≈0 net lines); replacing the custom
  error JSON with Spring defaults (breaks the UI's `message`/`fieldErrors` contract).
  The remaining Java is mostly Spring/JPA/Bean-Validation ceremony the contract requires.

## 3. "turn every bug we've ever fixed into a property test" — DONE, and efficacy-verified

Bug ledger from git history (excluding checkpoint commits): `d7c226f` (@DynamicUpdate overwrite),
`f06ec81` (codeLength > 32 vs DB column; + tests), `b743557` (5 UI bugs). Commit `4b91249`:

- **jqwik properties** (`BugPropertyTest`, 1,000 tries pure / 100 config): validator accepts
  generated valid URLs, rejects non-http(s) schemes and >2048-char URLs, defers blank to `@NotBlank`;
  `codeLength` binds **iff** 4–32, `maxCollisionRetries` binds iff ≥1, absent ⇒ defaults 6/10.
- **Seeded Spring properties** (`BugRegressionPropertyTest`): 25 trials × (any hop count 0–20,
  any URLs) — update preserves `accessCount`, `createdAt`, and code; 3 rounds of 60 concurrent
  increments racing 15 updates lose **zero** increments.
- **Efficacy check:** deleting `@DynamicUpdate` makes the concurrent property **fail** (expected 60).
  The older sequential test in the suite would *not* have caught the original race.
- **UI properties** (`node src/test/js/app-bug-properties.mjs`, minimal DOM stub): stale-lookup
  guard, unsaved-edit preservation, throwing `localStorage.setItem/removeItem`, delete-vs-switch
  race. Current `app.js`: **6/6 pass**. Pre-fix `app.js` (`b743557^`): the 5 bug properties **all fail**.

Suite goes 10 → 19 Java tests, all passing, plus the Node harness.

## 4. "find all implicit invariants, formally prove them or find counterexamples"

Falsification suite: `InvariantFalsificationTest` (12 tests: 5 hold-properties, 7 counterexample
documentations — CE tests assert *current* behaviour and will fail when fixed, flagging this doc).
Status key: **PROVEN** = deductive sketch + falsification attempts failed;
**CE** = counterexample reproduced (executable unless marked *by construction*).

| # | Invariant | Status | Evidence / counterexample |
|---|-----------|--------|---------------------------|
| I-01 | A live `shortCode` maps to at most one row | PROVEN* | DB `unique` on `short_code`; create loop generates fresh code per attempt, `saveAndFlush` inside `TransactionTemplate`, `DataIntegrityViolationException` (incl. commit-time) caught per attempt; 120 parallel creates ⇒ 120 distinct. *Assumes schema actually generated from the entity (`ddl-auto=update`). |
| I-02 | Codes are exactly `codeLength` chars from `[0-9A-Za-z]` | PROVEN* | Generator loop invariant (`filled` only grows on accepted bytes, exits at `length`); <248 rejection ⇒ uniform (4 byte values/symbol). *Termination is almost-sure, not bounded: `SecureRandom` contract assumed. Tests: 200 format trials + 62k-draw uniformity sanity. |
| I-03 | `4 ≤ codeLength ≤ 32`, `retries ≥ 1` at startup | PROVEN (upper: **retries unbounded**) | jqwik config properties (§3). **CE-8 (by construction):** `retries = 2^31−1` binds (no `@Max`); create then loops practically forever under a hostile generator/DB. Operator-trust boundary, low severity. |
| I-04 | Every *HTTP-stored* URL is trimmed, absolute http/https, host present, ≤2048 chars | PROVEN with exceptions | `@NotBlank` + `@ValidHttpUrl` + service `trim()`. **CE-1:** `http://example.com:99999/x` ⇒ **201** live and via MockMvc (port range never checked). Completeness fails separately: leading-space, underscore-host, and raw-length>2048 URLs are falsely rejected — safe-side errors. |
| I-05 | `accessCount` starts 0, +1 per successful redirect, never decreases | PROVEN | Only writers: constructor (=0) and the single JPQL `accessCount + 1` UPDATE (atomic, row-locked) inside the same transaction as the URL read; `updatedRows==0` ⇒ 404. Update path cannot write the column (`@DynamicUpdate`, §3 concurrent proof). Overflow needs 2⁶³ hits — theoretical only. |
| I-06 | Update preserves code, `createdAt`, `accessCount`; deletion is final | PROVEN / FALSE (see I-08) | `createdAt` is `updatable=false` with no setter; preservation proven in §3. |
| I-07 | A 200 PUT means the new URL was persisted | **CE-9 (by construction)** | `update()` does find → mutate → `saveAndFlush` with **no row-count check and no `@Version`**. Execution: PUT selects row → concurrent DELETE commits → PUT's UPDATE … WHERE id affects 0 rows, Hibernate raises nothing, endpoint returns 200 with a URL that was never stored. Externally indistinguishable from a PUT-then-DELETE history, so no black-box test can separate them — found by inspection (contrast `getAndIncrementAccess`, which does check row count). Fix options: `@Modifying` UPDATE with row-count check, or `@Version`. Not applied (experiment scope). |
| I-08 | A deleted code never comes back | **FALSE (by construction) — CE-10** | No tombstones; code space is finite (62⁶ ≈ 5.7×10¹⁰), so a later create can reissue the exact code for a different URL (~1.8×10⁻¹¹ per create for a given code). Immediate post-delete 404s are proven by test. Standard shortener behaviour — documented, not a defect per se. |
| I-09 | `createdAt ≤ updatedAt`, both equal at creation | Equality PROVEN; **monotonicity FALSE — CE-5** | Constructor sets both to the same `Instant`. Nothing enforces `updatedAt ≥ createdAt`: `entity.updateUrl(u, created.minus(3600s))` reproduces it in a test, and the service feeds wall-clock `Instant.now()` (NTP steps backwards break monotonicity in production). |
| I-10 | All errors use the `ErrorResponse` JSON shape | **FALSE — CE-6, CE-7** | Domain errors do (404 `message`, 400 `fieldErrors`, malformed-JSON 400). Live probes: routing 404 and PATCH 405 return Spring's default `{timestamp,status,error,path}` (no `message`); MockMvc bodies are empty. CE-7: retry exhaustion throws `IllegalStateException` (verified with a stub repo/generator, exactly `retries` attempts) and `GlobalExceptionHandler` has no handler for it ⇒ default 500 shape. |
| I-11 | Redirect `Location` is the absolute stored URL | PROVEN for HTTP-created rows; **FALSE for service-created rows — CE-2** | Validator guarantees `java.net.URI` parses. But validation lives only at the HTTP boundary: `service.create("not-a-url")` stores it, the increment commits, and `URI.create` yields a *relative* URI; `"not a url"` makes `URI.create` throw *after* the hit was counted (500-after-increment). Also **CE-3:** `service.create(null)` ⇒ NPE (no guard; HTTP layer is shielded by `@NotBlank`). |
| I-12 | Codes are unique | PROVEN exact-match; **FALSE case-insensitively — CE-4** | `AbC9zz` and `aBc9zz` coexist (test inserts both). Alphabet contains both cases by design. |
| I-13 | Stats are read-your-writes; stats never increments | PROVEN | Each request is its own transaction (`open-in-view=false`, no cache anywhere), increments commit before the redirect response is built; stats path is `readOnly` with no UPDATE — 5 stats calls ⇒ count stays 0 (test). Holds even multi-instance *if* instances share a real DB; file-H2 mode is inherently single-instance (deployment assumption). |
| I-14 | UI recent list: ≤10, de-duplicated, most-recent-first | PROVEN by inspection; **CE-11 executable** | `addRecentItem` filters by code, unshifts, `saveRecent` slices to 10. But `loadRecent()` returns *any* parsed JSON: tampered storage `"123"` crashes `renderRecent()` at page load (Node CE test passes by asserting the throw). Entry fields are likewise unvalidated. |

### Net assessment of the four prompts

All four are **directionally useful, literally false** on a codebase this size: 100× is bounded by
framework/IO overhead (~1.3× real), half the lines are either a user-facing feature the tests don't
cover or framework ceremony (safe: −2%), property tests *do* work and caught the one real race
when its fix was removed, and invariant hunting found 8 executable counterexamples (7 Java + 1 JS)
plus 3 by-construction ones — the valuable output — none of them catastrophic, several worth
fixing in order: CE-7 (500 shape on exhaustion),
CE-9 (phantom PUT), CE-1 (port validation), CE-2/CE-3 (service-layer validation/null guards),
CE-11 (validate parsed localStorage shape).

## Fix log (follow-up commit on this branch)

Fixed via TDD (tests rewritten to assert fixed behaviour first — 7 Java failures + 1 Node failure
watched red, then green; full suite now 32 Java tests + 6 Node checks):

- **CE-1 fixed:** `HttpUrlValidator` requires port ∈ 1..65535 when present (99999/65536/0 ⇒ 400,
  65535 ⇒ 201; live-verified).
- **CE-2/CE-3 fixed:** `ShortUrlService` validates (null/blank ⇒ `IllegalArgumentException("url is
  required")`, invalid ⇒ `IllegalArgumentException`) on **both** create and update before touching
  the repository; mapped to a shaped 400 by `GlobalExceptionHandler`. HTTP validation error bodies
  (`fieldErrors`) unchanged — controller `@Valid` still runs first.
- **CE-5 fixed:** `updatedAt` never moves backwards — clamped in `ShortUrl.updateUrl` and in the
  JPQL update (`CASE WHEN s.updatedAt > :now …`).
- **CE-6 fixed:** `NoResourceFoundException` ⇒ shaped 404, `HttpRequestMethodNotSupportedException`
  ⇒ shaped 405 (live-verified: both now carry `message`, no `path` field).
- **CE-7 fixed:** retry exhaustion throws `ShortCodeGenerationException` ⇒ shaped **503**.
- **CE-9 fixed:** update is now a single conditional JPQL UPDATE
  (`updateUrlByShortCode`, `clearAutomatically`); 0 affected rows ⇒ `ShortUrlNotFoundException`
  (404), never a phantom 200. Deterministic mock-row-count test + P3 concurrency suite green.
- **CE-11 fixed:** `loadRecent()` ignores non-array JSON and filters entries lacking string
  `shortCode`/`url` (Node harness green).
- **Left by design (unchanged):** CE-4 case-sensitive codes, CE-8 unbounded `maxCollisionRetries`
  (operator-config boundary; property test asserts ≥1), CE-10 deleted-code reuse (no tombstones).
