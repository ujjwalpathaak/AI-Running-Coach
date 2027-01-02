# Running Coach

Running Coach contains the Spring Boot backend and React dashboard. The legacy
Node.js backend remains in the separate Adaptive-Running-Coach repository.

## Requirements

- Java 21
- Node.js and npm for the dashboard
- PostgreSQL and Redis for the backend

## Run

Start the backend from the repository root:

```bash
./mvnw spring-boot:run
```

In another terminal, install the dashboard dependencies once and start Vite:

```bash
npm run install:all
npm run dev
```

The backend runs at http://localhost:8080 and the dashboard at
http://localhost:5173. Configure `client/.env.local` as described in
`client/README.md`, and configure the backend environment as described below.
Vite proxies `/api` to Spring Boot. The legacy Node.js backend is not needed
for the dashboard; legacy Node-only API endpoints are not migrated.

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
`GET /api/garmin/runs/{id}` fetches the signed-in athlete's run details,
including FIT laps when available and derived kilometre splits otherwise.
Complete details are cached in Redis for one hour per athlete and connection;
temporary upstream failures are not cached. If Redis is unavailable, the endpoint
logs the cache failure and fetches without caching. Cached details can remain in
Redis until expiry after disconnecting, but cannot be accessed through the API
without that connection.
Garmin's GMT timestamp or an offset-bearing timestamp is converted to UTC. If a
running activity has only an ambiguous local timestamp, the sync reports an
error and retains the previously saved runs instead of guessing its UTC day.
Previously saved timestamps are not rewritten.
Garmin endpoints use `@RequireSession`; `/api/health` remains public. The session
interceptor supplies the authenticated athlete to annotated endpoints. New
endpoints must also use `@RequireSession` when they require authentication.
Garmin request and response DTOs are in `src/main/java/com/runningcoach/dto/garmin`.

Spring verifies the Garmin key and stores it using the same AES-256-GCM format
as Node.js. Configure the same `GARMIN_KEY_ENCRYPTION_KEY` for both applications.
The shared `SecretEncryptionService` can also encrypt other application secrets;
Gemini uses the same encryption mechanism with its own separate key configuration.
Redis must be available to connect, disconnect, or sync fetched runs,
so shared caches can be invalidated; otherwise the operation returns HTTP 503.
`CacheService` provides reusable deletion of exact Redis keys. Garmin run keys
are not cleared by prefix when connecting or disconnecting.

For development, Spring's Garmin endpoints allow credentialed requests from any
origin. This is unsafe for production: restrict origins and restore CSRF
protection before deploying. Node.js continues to use `CLIENT_ORIGINS`.

## Read-only AI coach

Set a separate 32-byte hexadecimal secret in the Spring process environment:

```bash
export GEMINI_KEY_ENCRYPTION_KEY=replace_with_64_hex_characters
# Optional; use a Gemini model available to the user's API key.
export GEMINI_MODEL=gemini-helium
```

Keep the encryption key in a secret manager and do not commit it. Changing or
losing it makes previously stored Gemini keys unreadable; users must reconnect.
Spring creates the `gemini_connections` table when initializing its schema.
The AI Coach page lets each signed-in athlete verify, replace, or remove their
own Gemini API key. Verification sends Google a short test request and may incur
charges. Disconnecting removes the local encrypted key but does not revoke it
at Google.

The chat uses the Gemini Developer API and reads only the signed-in athlete's
saved training data. It does not sync Garmin, resync a plan, or modify workouts.
The UI requires consent to send the question, selected context (which may
include heart rate), and up to six previous chat messages (each limited to
3,000 characters) to Google. Google's
[Gemini API terms](https://ai.google.dev/gemini-api/terms) and the user's
account determine data handling and charges. The app does not save conversations.
Answers can be wrong and are not medical advice.

General questions include the saved goal and fitness profile, up to three
recent resyncs, runs from the past 28 days, and workouts for the next 14 days.
The user may select a UTC date range of at most 366 days instead. At most 100
individual runs and 100 sessions are sent; a run count and total distance cover
the whole selected run range. Workout, resync, and run shortcuts send only the
selected relevant records. The response identifies the records supplied.
Large requests are rejected rather than silently truncating context beyond
these stated limits. Stored data may be stale.

`GET`, `PUT`, and `DELETE /api/engine/ai/connection` manage the connection;
`POST /api/engine/ai/chat` requires explicit consent. Gemini requests time out
after 30 seconds; key verification and chat each have a five-second per-athlete,
per-process cooldown. A shared limiter is needed for multi-instance deployments.
The client does not retry failed Gemini requests automatically.

To run the AI PostgreSQL integration test against the configured test database:

```bash
AI_INTEGRATION_TEST=true ./mvnw -Dtest=AiCoachIntegrationTests test
```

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
database must already exist and be reachable. Existing tables are not deleted;
the resync history columns are added to existing resync tables at startup.
An existing `run_activities` table from the earlier schema must be
updated or recreated before using the runs endpoint; it still has `source` and
the old uniqueness constraint. Legacy Node.js endpoints that query this table
still expect `source` and are incompatible with the new schema. On a new
database, initialize the additional tables needed by Node.js using
`server/sql/schema.sql` in the legacy repository, as documented in its README. For older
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

The standard goal-feasibility, initial-plan, resync, and completion strategies
are implemented. The alternative initial-plan strategy is a placeholder; running
it returns HTTP 501.
To implement a placeholder, replace
`extends UnimplementedStrategy<...>` with the stage interface.
`Outcome.rejected` messages are shown to the user.

| Stage | Trigger | Endpoint |
| --- | --- | --- |
| Fitness profile (no strategy) | First dashboard load of the day, or "Update profile" | `POST /api/engine/fitness-profile` (`GET` reads the saved profile) |
| Goal feasibility | Preview, and again when creating a plan | `POST /api/engine/goals/assessment`, `POST /api/engine/goals` |
| Initial plan | Valid goal submitted | `POST /api/engine/goals` |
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

The dashboard checks `GET /api/engine/fitness-profile` for the saved profile and
its `refreshDue` status. The last successful refresh date is stored per athlete
in PostgreSQL and evaluated using the server's UTC date, not browser storage or
the browser clock. A missing profile, disconnected Garmin, or failed refresh is
retried on a later dashboard load. Connecting or disconnecting Garmin marks the
profile for refresh; the manual update button always requests a fresh update.
Existing databases receive the nullable refresh-date column during schema
initialization and refresh their profiles once under the new rule.

### Goal feasibility

The preview validates a nonempty title, positive distance and time, 1–7 running
days per week, and a race date at least 7 days away in UTC. It needs a profile
with at least one best effort. It uses the best effort at the closest available
distance (by distance ratio); if different, it estimates the goal-distance time
with `best time * (goal distance / best distance)^1.06`. This estimate may be
inaccurate, particularly for a marathon or a very different distance.

Required improvement is `max(0, (baseline time - goal time) / baseline time) /
(days to race / 7) * 100` percent per week. The preview labels the goal as at
or slower than the baseline (0%), within the benchmark (up to 0.2%), or
ambitious (over 0.2%). These levels do not reject goals. The 0.2% benchmark is
a provisional heuristic, not a validated prediction: an
[8-week study of experienced 5K runners](https://doi.org/10.1016/j.jesf.2026.200460)
reported average improvements of about 17–20 seconds from a baseline near 18
minutes. Results vary between runners and do not establish a universal weekly
rate. The [Riegel formula can underestimate marathon times](https://doi.org/10.1186/s13102-016-0052-y).

### Initial plan: Progressive Distance and Pace

The initial-plan contract receives the goal, its targets, the fitness profile,
stored runs, and the UTC start date. Each strategy chooses its own recency
window. This strategy needs at least one
stored run from the past 28 days; refresh the fitness profile to sync Garmin
first. It uses up to the three newest runs in that window to estimate typical
distance, longest distance, and current pace. Starting weekly distance is the
sum of those 28 days divided by four; short histories therefore start with a
smaller weekly budget.

The strategy supports 1–7 running days per week and schedules easy, long, and
alternating interval/tempo sessions, with rest on other days. Short quality
sessions become easy runs. Every third week is a deload (20% less than the
current build budget), and the last training week is a taper (35% less); the
day before the race is rest. Partial weeks can be shorter. The race itself is
not a scheduled session.

On distance-focus weeks, the full-week build budget and starting distances grow
by at most 10% from the previous build level. On pace-focus weeks, the estimated
pace improves by at most 0.2%. These are conservative planning heuristics, not
guarantees of safe or achievable training; the plan may remain below the goal
distance or pace. If seven running days are requested, full build weeks have no
scheduled rest day. Plans are limited to 520 calendar weeks.

### Plans

`POST /api/engine/plan/end` ends the current plan. A goal requires a saved
fitness profile. An athlete has one active plan, and it keeps the strategy
selections made when it was created. Resync and completion first sync Garmin. A
failed resync or completion is not recorded, so the next load retries it.

### Weekly resync: Weekly Consistency

The resync contract supplies both all stored running activities and the subset
since plan creation, so a strategy can reuse the selected initial-plan strategy
with its own history window.

The first dashboard load in a UTC week after the plan's creation week syncs
Garmin and compares the previous Monday–Sunday's recorded running distance
with its scheduled distance. Every recorded run counts, including runs on rest
days; the comparison does not verify individual workouts or intensity. A partial
creation week uses only its scheduled sessions. If there was no planned
distance, the schedule is unchanged. Skipped weeks are not replayed; the latest
completed calendar week is used.

At least 80% of planned distance leaves the plan unchanged; 50% to below 80%
reduces future distances by 20%; below 50% reduces them by 35%. Only sessions
after today are changed. All remaining distances, including taper sessions, are
scaled together, preserving their existing relative taper; the taper is not
reapplied. Rest days and past sessions are unchanged. A quality session that
would be shorter than 35 minutes at its target pace becomes an easy run with no
prescribed pace. These thresholds are planning heuristics, not safety guarantees.
A disconnected or failed Garmin sync does not resync the plan.

The schedule and structured resync record are committed together, once per week.
The history shows the previous week's totals and each changed session. The
dashboard also suggests a match when exactly one recorded run and one planned
run occur on the same UTC day; other runs are shown separately. A same-day
match is not proof that the planned workout was completed.

### Plan completion

The standard completion strategy, Fitness Comparison, compares the starting
profile with a freshly calculated profile for best and median results at each
distance. The dashboard shows time, pace, and available heart rate, including
new or unavailable results. Both snapshots use all stored runs, not only runs
during the plan; differences are not proof that the plan caused them. The
assessment is saved once on the first dashboard load from race eve onward. Only
runs starting before race day at 00:00 UTC are included, even if the assessment
is generated later. An assessment generated during race eve uses the runs
available at that moment, not runs recorded later that day. Previously saved
assessments are not recalculated.

Data is stored in `engine_fitness_profiles` (with one row per distance in
`engine_fitness_race_timings`), `engine_plans` (with its schedule in
`engine_plan_weeks` and `engine_plan_sessions`), and
`engine_plan_resyncs` and `engine_plan_resync_changes` for resync history.
These plans are separate from Node.js plans, which the
dashboard no longer shows.

## Test

```bash
./mvnw test
```

To additionally run the PostgreSQL/Redis integration test against the configured
local services, use `GARMIN_INTEGRATION_TEST=true ./mvnw test`. These tests use
temporary database objects and Redis keys, and mock the Garmin API.
