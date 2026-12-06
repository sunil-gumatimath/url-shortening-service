# URL Shortening Service

Spring Boot implementation of the [roadmap.sh URL Shortening Service project](https://roadmap.sh/projects/url-shortening-service).

Creates short codes for long URLs, retrieves/updates/deletes them, and counts how many times each short link was retrieved via `GET /shorten/{code}`.

## Run

Requires Java 21 and Maven.

```bash
mvn spring-boot:run
# or: mvn package && java -jar target/url-shortener-0.1.0-SNAPSHOT.jar
```

Runs on `http://localhost:8080`. Data persists in a file-backed H2 database at `./data/shortener` (see `src/main/resources/application.properties`).

## Tests

```bash
mvn test
```

## API

| Method | Route | Success | Errors |
|--------|-------|---------|--------|
| `POST` | `/shorten` | `201` created link | `400` invalid URL |
| `GET` | `/shorten/{code}` | `200` link (increments access count) | `404` unknown code |
| `PUT` | `/shorten/{code}` | `200` updated link | `400` invalid URL, `404` unknown code |
| `DELETE` | `/shorten/{code}` | `204` | `404` unknown code |
| `GET` | `/shorten/{code}/stats` | `200` link + `accessCount` | `404` unknown code |

```bash
curl -i -X POST http://localhost:8080/shorten \
  -H 'Content-Type: application/json' \
  -d '{"url":"https://example.com/some/long/url"}'
# HTTP/1.1 201
# {"id":"1","url":"https://example.com/some/long/url","shortCode":"abc123","createdAt":"...","updatedAt":"..."}

curl http://localhost:8080/shorten/abc123
curl http://localhost:8080/shorten/abc123/stats   # {"...","accessCount":1}
curl -i -X PUT http://localhost:8080/shorten/abc123 -H 'Content-Type: application/json' -d '{"url":"https://example.com/new"}'
curl -i -X DELETE http://localhost:8080/shorten/abc123
```

Notes: only absolute `http`/`https` URLs with a host are accepted (max 2048 chars). Short codes are random 6-char alphanumeric, retried on DB uniqueness collision (`app.shortener.code-length` / `max-collision-retries` in `application.properties`).
