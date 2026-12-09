# URL Shortening Service — Rough Plan

> **Status:** Implemented. See [README.md](README.md) for current usage, Docker deployment, Web UI, and API details (note: `GET /shorten/{code}` was updated to return a `302` redirect instead of `200` JSON, and a static Web UI + CI workflow were added).

Based on the [roadmap.sh project brief](https://roadmap.sh/projects/url-shortening-service).

## Goal

Build a small REST API that creates short codes for long URLs, lets clients manage those URLs, and tracks how often each short link is used.

## Suggested first version

- Use a simple web framework and a relational database (SQLite is enough for local development; the database can be changed later).
- Keep the API and data model small. Skip authentication and a frontend in the first pass.
- Generate random short codes and enforce uniqueness in the database, retrying if a collision occurs.

## Build steps

1. **Set up the app** — choose the language/framework, add configuration, and confirm the server starts.
2. **Define URL records** — store an ID, original URL, unique short code, creation/update timestamps, and access count.
3. **Create links** — implement `POST /shorten`; validate an absolute HTTP(S) URL and return `201` with the new record.
4. **Look up links** — implement `GET /shorten/{code}` to return the record or `404` when absent.
5. **Update and delete** — implement `PUT /shorten/{code}` with URL validation and updated timestamp, and `DELETE /shorten/{code}` with `204` on success; return `404` for unknown codes.
6. **Track stats** — implement `GET /shorten/{code}/stats`; increment the access count when a short link is used to retrieve its target.
7. **Polish** — document request/response examples, handle malformed input consistently, and add a minimal frontend or browser redirect only if time allows.

## API checklist

| Method and route | Expected result |
| --- | --- |
| `POST /shorten` | `201` and created link; `400` for invalid input |
| `GET /shorten/{code}` | `200` and link details; `404` if missing |
| `PUT /shorten/{code}` | `200` and updated link; `400` or `404` as appropriate |
| `DELETE /shorten/{code}` | `204`; `404` if missing |
| `GET /shorten/{code}/stats` | `200` and access count; `404` if missing |

## Done when

- All five endpoints work with the documented status codes.
- Codes are unique, URLs are validated, and timestamps/access counts are persisted.
- The app can be started locally using clear setup instructions.
