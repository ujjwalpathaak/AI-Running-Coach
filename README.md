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
`/api/auth/session`, `/api/garmin/status`, `/api/garmin/connection`, the
exact `/api/garmin/runs` path, and `/api/engine/*` to Spring Boot;
other API routes use Node.js.

`GET /api/health` reports whether the Spring Boot application is running. It does
not check Node.js or other dependencies.

## Garmin migration

`GET /api/garmin/status` validates the shared PostgreSQL session and returns
`{"connected": true}` when the signed-in athlete has a saved Garmin key, or
`{"connected": false}` otherwise. It checks PostgreSQL, not Redis or Garmin's
live availability. Connecting, disconnecting, and listing/syncing Garmin runs are
implemented in Spring Boot. The runs endpoint accepts optional `startDate`,
`endDate` (YYYY-MM-DD), and `limit` filters. It retains saved runs when Garmin
is disconnected or a sync fails, and reports sync failures in `syncError`.
It requests Garmin's running category and shows running and treadmill
activities; previously saved activities of other types remain stored but hidden.
Run details and cache operations still use Node.js.
Garmin endpoints use `@RequireSession`; `/api/health` remains public. The session
interceptor supplies the authenticated athlete to annotated endpoints. New
endpoints must also use `@RequireSession` when they require authentication.
Garmin request and response DTOs are in `src/main/java/com/runningcoach/dto/garmin`.

Spring verifies the Garmin key and stores it using the same AES-256-GCM format
as Node.js. Configure the same `GARMIN_KEY_ENCRYPTION_KEY` for both applications.
The shared `SecretEncryptionService` can also encrypt other application secrets;
it currently uses the same `GARMIN_KEY_ENCRYPTION_KEY` configuration.
Redis must be available to connect, disconnect, or sync fetched runs,
so shared caches can be invalidated; otherwise the operation returns HTTP 503.
`CacheService` provides reusable deletion of exact Redis keys. Garmin run keys
are not cleared by prefix when connecting or disconnecting.

For development, Spring's Garmin endpoints allow credentialed requests from any
origin. This is unsafe for production: restrict origins and restore CSRF
protection before deploying. Node.js continues to use `CLIENT_ORIGINS`.

## Google sign-in

Spring handles `POST`, `GET`, and `DELETE /api/auth/session`. Set the same
Google OAuth web client ID used by `VITE_GOOGLE_CLIENT_ID` in the frontend:

```bash
export GOOGLE_CLIENT_ID=your-web-client-id
export CLIENT_ORIGINS=http://localhost:5173
```

`CLIENT_ORIGINS` is a comma-separated list of exact browser origins, matching
the Node.js setting. Sign-in and sign-out reject missing or unlisted origins.
Sessions use the shared PostgreSQL database and remain compatible with Node.js
endpoints. Configure the Spring variables in its process environment; Node's
`.env` file is not automatically loaded by Spring.

Spring initializes its currently used authentication, connection, run,
strategy-settings, and training engine tables from `src/main/resources/schema.sql` at startup. The
database must already exist and be reachable. Existing tables are not deleted
or upgraded. An existing `run_activities` table from the earlier schema must be
updated or recreated before using the runs endpoint; it still has `source` and
the old uniqueness constraint. Legacy Node.js endpoints that query this table
still expect `source` and are incompatible with the new schema. On a new
database, initialize the additional tables needed by Node.js using its
`server/sql/schema.sql` as documented in the Node backend's README. For older
databases, review the applicable Node.js schema migrations.
Configure a JDBC URL, database credentials, and Redis as needed:

```bash
export SPRING_DATASOURCE_URL=jdbc:postgresql://localhost:5432/adaptive_running_coach
export SPRING_DATASOURCE_USERNAME=your_database_user
export SPRING_DATASOURCE_PASSWORD=your_database_password
export REDIS_URL=redis://localhost:6379
```

By default, the database URL above, the current OS username, an empty password,
and the Redis URL above are used. The Node.js schema remains available during the
backend migration. Do not commit credentials.

## Training engine

The `com.runningcoach.engine` package separates goal feasibility, initial plan,
resync, and completion strategies. Spring discovers strategy implementations by
their stage and ID. Each stage interface declares its input and output types;
`EngineOrchestrator` gathers the input, runs the selected strategy, and saves
the result. All training calculations and accept/reject rules belong in the
strategies.

The current strategies are placeholders without training logic. Running one
returns HTTP 501, so no plan can be created yet. To implement a stage, replace
`extends UnimplementedStrategy<...>` with the stage interface.
`Outcome.rejected` messages are shown to the user.

| Stage | Trigger | Endpoint |
| --- | --- | --- |
| Fitness profile (no strategy) | First dashboard load of the day, or "Update profile" | `POST /api/engine/fitness-profile` (`GET` reads the saved profile) |
| Goal feasibility | New goal submitted | `POST /api/engine/goals` |
| Initial plan | Goal accepted | Same request |
| Resync | First dashboard load on or after Monday, once per week after the creation week | `POST /api/engine/plan/sync` |
| Completion | First dashboard load from the day before the race, once | `POST /api/engine/plan/sync` |

All dates and triggers use UTC, so a new day or week starts at 00:00 UTC.

### Fitness profile

The profile is calculated the same way for every athlete. It holds the best and
median time, pace, and heart rate for 5K, 10K, 15K, 21K, and 42K, using all stored
runs. Each run contributes its fastest continuous stretch of every distance it
covers, found in its Garmin time series, so a 6 km run also gives a 5K effort. A
run within 0.1 km of a distance can count as a whole. A distance no run is long
enough for stays empty. For a longer run without a usable time series, the
shorter-distance effort is unavailable. Median heart rate uses the available
heart rates of the individual runs' fastest efforts.

A run's details are fetched from Garmin once and its efforts are kept in
`engine_run_efforts`, so the first update makes one request for each run of
about 5 km or more. Runs that fail are retried on the next update.

### Plans

`POST /api/engine/plan/end` ends the current plan. A goal requires a saved
fitness profile. An athlete has one active plan, and it keeps the strategy
selections made when it was created. Resync and completion first sync Garmin. A
failed resync is not recorded, so the next load retries it.

Data is stored in `engine_fitness_profiles` (with one row per distance in
`engine_fitness_race_timings`), `engine_plans` (with its schedule in
`engine_plan_weeks` and `engine_plan_sessions`), and
`engine_plan_resyncs`, which only records the weeks already resynced; resync
history is not designed yet. These plans are separate from Node.js plans, which the
dashboard no longer shows.

## Test

```bash
./mvnw test
```

To additionally run the PostgreSQL/Redis integration test against the configured
local services, use `GARMIN_INTEGRATION_TEST=true ./mvnw test`. These tests use
temporary database objects and Redis keys, and mock the Garmin API.
