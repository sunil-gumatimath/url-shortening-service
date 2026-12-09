# Docker UI Deployment Design

## Intent

Run the complete URL shortener stack locally from Docker with the existing browser UI and Spring Boot API on one origin.

## Goals

- Build the Java application with a repeatable multi-stage Dockerfile.
- Serve the existing static UI and REST API from Spring Boot.
- Persist the H2 database across container recreation.
- Allow the H2 password and shortener settings to be overridden by environment variables.
- Start the full stack with `docker compose up --build`.

## Non-goals

- PostgreSQL or another external database.
- Authentication, TLS termination, or an external reverse proxy.
- A separate Node.js frontend build.

## Approaches

Use one Spring Boot container for both UI and API, instead of separate frontend/backend containers. This is the smallest deployment, avoids CORS, and reuses the UI already in `src/main/resources/static`.

## Implementation

- Add a multi-stage `Dockerfile`: Maven build stage and Java runtime stage.
- Add `docker-compose.yml` with a non-root runtime, health check, port `8080:8080`, and a named `h2-data` volume mounted at `/app/data`.
- Configure H2 with `spring.datasource.url=jdbc:h2:file:/app/data/shortener`.
- Support `H2_PASSWORD`, `APP_SHORTENER_CODE_LENGTH`, and `APP_SHORTENER_MAX_COLLISION_RETRIES` environment variables.
- Add `.dockerignore` for build output, IDE files, local data, and Git metadata.
