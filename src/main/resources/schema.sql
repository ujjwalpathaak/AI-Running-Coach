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

CREATE TABLE IF NOT EXISTS engine_strategy_settings (
  athlete_id UUID NOT NULL REFERENCES athletes(id) ON DELETE CASCADE,
  stage TEXT NOT NULL,
  strategy_id TEXT NOT NULL,
  PRIMARY KEY (athlete_id, stage)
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

