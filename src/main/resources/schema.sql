CREATE TABLE IF NOT EXISTS athletes (
  id UUID PRIMARY KEY DEFAULT gen_random_uuid(),
  google_subject TEXT NOT NULL UNIQUE,
  name TEXT NOT NULL,
  created_at TIMESTAMPTZ NOT NULL DEFAULT NOW(),
  updated_at TIMESTAMPTZ NOT NULL DEFAULT NOW()
);

CREATE TABLE IF NOT EXISTS auth_sessions (
  token_hash CHAR(64) PRIMARY KEY,
  athlete_id UUID NOT NULL REFERENCES athletes(id) ON DELETE CASCADE,
  expires_at TIMESTAMPTZ NOT NULL,
  created_at TIMESTAMPTZ NOT NULL DEFAULT NOW()
);

CREATE INDEX IF NOT EXISTS auth_sessions_athlete_expires_at_idx
  ON auth_sessions (athlete_id, expires_at);

CREATE TABLE IF NOT EXISTS garmin_connections (
  athlete_id UUID PRIMARY KEY REFERENCES athletes(id) ON DELETE CASCADE,
  encrypted_api_key TEXT NOT NULL,
  connected_at TIMESTAMPTZ NOT NULL DEFAULT NOW(),
  updated_at TIMESTAMPTZ NOT NULL DEFAULT NOW()
);

CREATE TABLE IF NOT EXISTS gemini_connections (
  athlete_id UUID PRIMARY KEY REFERENCES athletes(id) ON DELETE CASCADE,
  encrypted_api_key TEXT NOT NULL,
  connected_at TIMESTAMPTZ NOT NULL DEFAULT NOW()
);

CREATE TABLE IF NOT EXISTS engine_strategy_settings (
  athlete_id UUID NOT NULL REFERENCES athletes(id) ON DELETE CASCADE,
  stage TEXT NOT NULL,
  strategy_id TEXT NOT NULL,
  PRIMARY KEY (athlete_id, stage)
);

CREATE TABLE IF NOT EXISTS engine_fitness_profiles (
  athlete_id UUID PRIMARY KEY REFERENCES athletes(id) ON DELETE CASCADE,
  updated_at TIMESTAMPTZ NOT NULL DEFAULT NOW(),
  last_successful_refresh_date DATE
);

ALTER TABLE engine_fitness_profiles ADD COLUMN IF NOT EXISTS last_successful_refresh_date DATE;

-- One row per distance bucket; the columns are empty until a run is long enough.
CREATE TABLE IF NOT EXISTS engine_fitness_race_timings (
  athlete_id UUID NOT NULL REFERENCES engine_fitness_profiles(athlete_id) ON DELETE CASCADE,
  label TEXT NOT NULL,
  best_time_sec INTEGER,
  best_avg_hr SMALLINT,
  median_time_sec INTEGER,
  median_avg_hr SMALLINT,
  PRIMARY KEY (athlete_id, label)
);

-- The fastest stretch of each distance within each run, so a run is only fetched from Garmin once.
CREATE TABLE IF NOT EXISTS engine_run_efforts (
  athlete_id UUID NOT NULL REFERENCES athletes(id) ON DELETE CASCADE,
  run_id TEXT NOT NULL,
  distance TEXT NOT NULL,
  time_sec INTEGER,
  avg_hr SMALLINT,
  PRIMARY KEY (athlete_id, run_id, distance)
);

CREATE TABLE IF NOT EXISTS engine_plans (
  id UUID PRIMARY KEY DEFAULT gen_random_uuid(),
  athlete_id UUID NOT NULL REFERENCES athletes(id) ON DELETE CASCADE,
  title TEXT NOT NULL,
  race_distance_km DOUBLE PRECISION NOT NULL,
  target_time_sec INTEGER NOT NULL,
  race_date DATE NOT NULL,
  running_days_per_week SMALLINT NOT NULL,
  target_pace_sec_per_km INTEGER NOT NULL,
  distance_gap_km DOUBLE PRECISION NOT NULL,
  pace_gap_sec_per_km INTEGER NOT NULL,
  weeks_available INTEGER NOT NULL,
  starting_profile JSONB NOT NULL,
  strategies JSONB NOT NULL,
  completion JSONB,
  created_at TIMESTAMPTZ NOT NULL DEFAULT NOW(),
  ended_at TIMESTAMPTZ
);

CREATE UNIQUE INDEX IF NOT EXISTS engine_plans_one_open_per_athlete_idx
  ON engine_plans (athlete_id) WHERE ended_at IS NULL;

CREATE TABLE IF NOT EXISTS engine_plan_weeks (
  plan_id UUID NOT NULL REFERENCES engine_plans(id) ON DELETE CASCADE,
  week_number INTEGER NOT NULL,
  start_date DATE NOT NULL,
  focus TEXT NOT NULL,
  PRIMARY KEY (plan_id, week_number)
);

CREATE TABLE IF NOT EXISTS engine_plan_sessions (
  plan_id UUID NOT NULL,
  week_number INTEGER NOT NULL,
  position INTEGER NOT NULL,
  session_date DATE NOT NULL,
  type TEXT NOT NULL,
  title TEXT NOT NULL,
  description TEXT NOT NULL,
  distance_km DOUBLE PRECISION,
  target_pace_sec_per_km INTEGER,
  PRIMARY KEY (plan_id, week_number, position),
  FOREIGN KEY (plan_id, week_number) REFERENCES engine_plan_weeks(plan_id, week_number) ON DELETE CASCADE
);

CREATE TABLE IF NOT EXISTS engine_plan_resyncs (
  plan_id UUID NOT NULL REFERENCES engine_plans(id) ON DELETE CASCADE,
  week_start DATE NOT NULL,
  placeholder TEXT,
  planned_distance_km DOUBLE PRECISION,
  actual_distance_km DOUBLE PRECISION,
  reduction_percent INTEGER,
  created_at TIMESTAMPTZ NOT NULL DEFAULT NOW(),
  PRIMARY KEY (plan_id, week_start)
);

ALTER TABLE engine_plan_resyncs ADD COLUMN IF NOT EXISTS planned_distance_km DOUBLE PRECISION;
ALTER TABLE engine_plan_resyncs ADD COLUMN IF NOT EXISTS actual_distance_km DOUBLE PRECISION;
ALTER TABLE engine_plan_resyncs ADD COLUMN IF NOT EXISTS reduction_percent INTEGER;

CREATE TABLE IF NOT EXISTS engine_plan_resync_changes (
  plan_id UUID NOT NULL,
  week_start DATE NOT NULL,
  position INTEGER NOT NULL,
  session_date DATE NOT NULL,
  previous_distance_km DOUBLE PRECISION,
  new_distance_km DOUBLE PRECISION,
  reason TEXT NOT NULL,
  PRIMARY KEY (plan_id, week_start, position),
  FOREIGN KEY (plan_id, week_start) REFERENCES engine_plan_resyncs(plan_id, week_start) ON DELETE CASCADE
);

CREATE TABLE IF NOT EXISTS run_activities (
  id TEXT PRIMARY KEY DEFAULT gen_random_uuid()::text,
  athlete_id UUID NOT NULL REFERENCES athletes(id) ON DELETE CASCADE,
  external_activity_id TEXT NOT NULL,
  name TEXT NOT NULL,
  activity_type TEXT NOT NULL DEFAULT 'running',
  start_time TIMESTAMPTZ NOT NULL,
  distance_km NUMERIC(8, 3) NOT NULL CHECK (distance_km > 0),
  duration_sec INTEGER NOT NULL CHECK (duration_sec > 0),
  avg_pace_sec_per_km NUMERIC(8, 2),
  avg_hr SMALLINT,
  created_at TIMESTAMPTZ NOT NULL DEFAULT NOW(),
  updated_at TIMESTAMPTZ NOT NULL DEFAULT NOW(),
  UNIQUE (athlete_id, external_activity_id)
);

