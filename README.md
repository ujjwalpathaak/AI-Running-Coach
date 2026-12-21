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
backend on port 4000 as well. The frontend routes `/api/health`,
`/api/garmin/status`, and `/api/garmin/connection` to Spring Boot and all other
API routes to Node.js.

`GET /api/health` reports whether the Spring Boot application is running. It does
not check Node.js or other dependencies.

## Garmin migration

`GET /api/garmin/status` validates the existing Node.js session and returns
`{"connected": true}` when the signed-in athlete has a saved Garmin key, or
`{"connected": false}` otherwise. It checks PostgreSQL, not Redis or Garmin's
live availability. Connecting and disconnecting Garmin are also implemented in
Spring Boot. Run syncing, run details, and cache operations still use Node.js.
Spring's session filter protects `/api/garmin` routes; `/api/health` remains
public. The controller receives the authenticated athlete from the filter.
Garmin request and response DTOs are in `src/main/java/com/runningcoach/dto/garmin`.

Spring verifies the Garmin key and stores it using the same AES-256-GCM format
as Node.js. Configure the same `GARMIN_KEY_ENCRYPTION_KEY` for both applications.
The shared `SecretEncryptionService` can also encrypt other application secrets;
it currently uses the same `GARMIN_KEY_ENCRYPTION_KEY` configuration.
Redis must be available to connect or disconnect,
so shared caches can be invalidated; otherwise the operation returns HTTP 503.
`CacheService` provides reusable Redis key and prefix deletion.

For development, Spring's Garmin endpoints allow credentialed requests from any
origin. This is unsafe for production: restrict origins and restore CSRF
protection before deploying. Node.js continues to use `CLIENT_ORIGINS`.

The Spring project uses the existing PostgreSQL schema; it does not create or
modify tables at startup. Configure a JDBC URL, database credentials, and Redis
as needed:

```bash
export SPRING_DATASOURCE_URL=jdbc:postgresql://localhost:5432/adaptive_running_coach
export SPRING_DATASOURCE_USERNAME=your_database_user
export SPRING_DATASOURCE_PASSWORD=your_database_password
export REDIS_URL=redis://localhost:6379
```

By default, the database URL above, the current OS username, an empty password,
and the Redis URL above are used. See the Node.js backend's README for schema
setup and migrations. Do not commit credentials.

## Test

```bash
./mvnw test
```

To additionally run the PostgreSQL/Redis integration test against the configured
local services, use `GARMIN_INTEGRATION_TEST=true ./mvnw test`. It uses temporary
database tables and temporary Redis keys, and mocks the Garmin API.
