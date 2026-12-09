# URL Shortening Service

Spring Boot implementation of the [roadmap.sh URL Shortening Service project](https://roadmap.sh/projects/url-shortening-service): create short codes for long URLs, manage them via a web UI or REST API, and track click counts.

**Stack:** Java 21 · Spring Boot 3.4.4 (Web, Data JPA, Validation) · H2 (file-backed, `./data/shortener`) · HTML + Tailwind CSS + Vanilla JS · Docker · GitHub Actions CI

---

## Run Locally

```bash
mvn spring-boot:run   # http://localhost:8080 (Web UI + REST API)
mvn test              # Run all 10 integration & configuration tests
```

## Run with Docker

```bash
docker compose up --build
```

Open `http://localhost:8080`. Both the web UI and API run together in the Spring Boot container on port `8080`.  
The Compose port is bound to `127.0.0.1` so the unauthenticated API is only reachable locally, and the H2 database is persisted in the `h2-data` named volume (`/app/data/shortener`).

Override H2 or short-code settings at startup:

```bash
H2_PASSWORD=change-me \
APP_SHORTENER_CODE_LENGTH=8 \
APP_SHORTENER_MAX_COLLISION_RETRIES=20 \
docker compose up --build
```

---

## Web UI

Served directly from `src/main/resources/static/` at `http://localhost:8080`:

- **Shorten links:** Validate `http`/`https` URLs, copy generated short links in one click, and view API validation errors inline.
- **Link Inspector:** Look up any short code to view total clicks (`accessCount`), creation/update timestamps, update the destination URL, or delete the link.
- **Recent Links:** Stores up to the last 10 links created/updated in browser `localStorage` (`url_shortener_recent_v1`) for quick access (all permanent link data lives in the H2 database).

---

## REST API

| Method | Route | Success | Errors |
|--------|-------|---------|--------|
| `POST` | `/shorten` | `201` created link | `400` invalid URL / malformed JSON |
| `GET` | `/shorten/{code}` | `302` redirect (increments access count) | `404` unknown code |
| `PUT` | `/shorten/{code}` | `200` updated link | `400` / `404` |
| `DELETE` | `/shorten/{code}` | `204` | `404` unknown code |
| `GET` | `/shorten/{code}/stats` | `200` link + `accessCount` | `404` unknown code |

```bash
curl -i -X POST localhost:8080/shorten -H 'Content-Type: application/json' \
  -d '{"url":"https://example.com/some/long/url"}'
# 201 {"id":"1","url":"...","shortCode":"abc123","createdAt":"...","updatedAt":"..."}

curl -i localhost:8080/shorten/abc123       # 302 Location: https://example.com/some/long/url
curl localhost:8080/shorten/abc123/stats   # {"...","accessCount":1}
```

### Behavior & Configuration

- **URL validation:** Only absolute `http` / `https` URLs with a host (max 2048 characters).
- **Short codes:** Random alphanumeric codes (default length `6`, valid range `4`–`32`), retried up to `10` times on collision—tunable via `app.shortener.code-length` and `app.shortener.max-collision-retries` in [application.properties](src/main/resources/application.properties) or environment variables.
- **Access tracking:** New links start with `accessCount: 0`; each successful `GET /shorten/{code}` increments it atomically by `1`.
- **Database security:** The default H2 database is file-backed without mixed/network mode (`AUTO_SERVER` disabled). Set `H2_PASSWORD` when initializing a new secured database; existing local databases keep the blank password for compatibility. Use an external datasource (e.g. PostgreSQL) for production deployments.

---

## CI/CD

GitHub Actions ([.github/workflows/ci.yml](.github/workflows/ci.yml)) runs `mvn -B verify` on Java 21 (Temurin) with Maven caching for every push and pull request targeting `main` or `dev`.

---

## Project Layout

```text
src/main/java/com/example/urlshortener/
├── config/       # ShortenerProperties (validated @ConfigurationProperties)
├── controller/   # ShortUrlController REST endpoints
├── dto/          # Request, response, stats, and error records
├── exception/    # GlobalExceptionHandler & ShortUrlNotFoundException
├── model/        # ShortUrl JPA entity (short_urls table)
├── repository/   # ShortUrlRepository (Spring Data JPA)
├── service/      # ShortUrlService (collision retry, atomic click increment) & ShortCodeGenerator
└── validation/   # @ValidHttpUrl & HttpUrlValidator

src/main/resources/
├── application.properties
└── static/       # Web UI (index.html, app.js, favicon.svg)
```

Branches: `main` (stable) ← PRs from `dev` / feature branches.
