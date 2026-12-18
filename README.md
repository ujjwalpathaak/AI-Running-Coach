# Running Coach Spring Boot backend

This project incrementally migrates the Adaptive Running Coach backend from
Node.js to Spring Boot.

## Requirements

- Java 21

## Run

```bash
./mvnw spring-boot:run
```

The application starts on http://localhost:8080 by default. Start the Node.js
backend on port 4000 as well. The frontend routes `/api/health` to Spring Boot
and all other API routes to Node.js.

During migration, Spring Boot's `GET /api/health` retrieves the existing health
fields from Node.js so the cache and authentication status remain accurate.
It returns HTTP 503 if Node.js is unavailable or returns an invalid response.
Override the default Node.js address with `LEGACY_API_BASE_URL` if needed.

## Test

```bash
./mvnw test
```
