# URL Shortening Service

Spring Boot implementation of the [roadmap.sh URL Shortening Service project](https://roadmap.sh/projects/url-shortening-service): create short codes for long URLs, manage them via REST, and track access counts.

**Stack:** Java 21 · Spring Boot 3.4.4 (Web, Data JPA, Validation) · H2 (file-backed, `./data/shortener`)

## Run

```bash
mvn spring-boot:run   # http://localhost:8080
mvn test              # 5 integration tests
```

## API

| Method | Route | Success | Errors |
|--------|-------|---------|--------|
| `POST` | `/shorten` | `201` created link | `400` invalid URL |
| `GET` | `/shorten/{code}` | `200` link (increments access count) | `404` unknown code |
| `PUT` | `/shorten/{code}` | `200` updated link | `400` / `404` |
| `DELETE` | `/shorten/{code}` | `204` | `404` unknown code |
| `GET` | `/shorten/{code}/stats` | `200` link + `accessCount` | `404` unknown code |

```bash
curl -i -X POST localhost:8080/shorten -H 'Content-Type: application/json' \
  -d '{"url":"https://example.com/some/long/url"}'
# 201 {"id":"1","url":"...","shortCode":"abc123","createdAt":"...","updatedAt":"..."}

curl localhost:8080/shorten/abc123/stats   # {"...","accessCount":1}
```

Notes: only absolute `http`/`https` URLs with a host (max 2048 chars). Short codes are random 6-char alphanumeric, retried on collision — tunable via `app.shortener.*` in `application.properties`.

## Layout

`controller/` REST endpoints · `service/` creation (collision retry) & access counting · `repository/` Spring Data JPA · `model/` `ShortUrl` entity · `dto/`, `validation/`, `exception/` request/response and error handling.

Branches: `main` (stable) ← PRs from `dev` (integration).
