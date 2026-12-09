# URL Shortening Service

Spring Boot implementation of the [roadmap.sh URL Shortening Service project](https://roadmap.sh/projects/url-shortening-service): create short codes for long URLs, manage them via REST, and track access counts.

**Stack:** Java 21 · Spring Boot 3.4.4 (Web, Data JPA, Validation) · H2 (file-backed, `./data/shortener`)

## Run

```bash
mvn spring-boot:run   # http://localhost:8080
mvn test              # 10 tests
```

## Docker

```bash
docker compose up --build
```

Open `http://localhost:8080`. The UI and API run together in the Spring Boot container on port `8080`.
The Compose port is bound to `127.0.0.1` so the unauthenticated API is only reachable locally.

The H2 database is stored in the `h2-data` named volume. Override H2 or short-code settings at startup:

```bash
H2_PASSWORD=change-me \
APP_SHORTENER_CODE_LENGTH=8 \
APP_SHORTENER_MAX_COLLISION_RETRIES=20 \
docker compose up --build
```

## API

| Method | Route | Success | Errors |
|--------|-------|---------|--------|
| `POST` | `/shorten` | `201` created link | `400` invalid URL |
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

Notes: only absolute `http`/`https` URLs with a host (max 2048 chars). Short codes are random 6-char alphanumeric, retried on collision — tunable via `app.shortener.*` in `application.properties`.
New links start with `accessCount:0`; each successful `GET /shorten/{code}` increments it once.

The default H2 database is file-backed and does not enable mixed/network mode. Set `H2_PASSWORD` when deploying a new secured database; existing local databases keep the legacy blank password for compatibility. Deploy with an external datasource for production.

## Layout

`controller/` REST endpoints · `service/` creation (collision retry) & access counting · `repository/` Spring Data JPA · `model/` `ShortUrl` entity · `dto/`, `validation/`, `exception/` request/response and error handling.

Branches: `main` (stable) ← PRs from `dev` (integration).
