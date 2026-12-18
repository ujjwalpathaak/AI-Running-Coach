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

`GET /api/health` reports whether the Spring Boot application is running. It does
not check Node.js or other dependencies.

## Test

```bash
./mvnw test
```
