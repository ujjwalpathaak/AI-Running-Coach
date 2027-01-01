package com.runningcoach;

import java.sql.Connection;
import java.util.List;
import java.util.UUID;

import javax.sql.DataSource;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.WebApplicationType;
import org.springframework.boot.builder.SpringApplicationBuilder;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.ConfigurableApplicationContext;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.DataSourceUtils;
import org.springframework.jdbc.datasource.SingleConnectionDataSource;
import org.springframework.transaction.annotation.Transactional;

import static org.junit.jupiter.api.Assertions.assertEquals;

@EnabledIfEnvironmentVariable(named = "GARMIN_INTEGRATION_TEST", matches = "true")
@SpringBootTest(properties = "spring.sql.init.mode=never")
@Transactional
class PostgresSchemaIntegrationTests {
	@Autowired JdbcTemplate jdbc;
	@Autowired DataSource dataSource;

	@Test
	void initializesSchemaOnStartupWithoutRemovingExistingData() {
		String schema = "test_schema_" + UUID.randomUUID().toString().replace("-", "");
		jdbc.execute("CREATE SCHEMA " + schema);
		jdbc.execute("SET LOCAL search_path TO " + schema + ", public");
		Connection connection = DataSourceUtils.getConnection(dataSource);
		SingleConnectionDataSource testDataSource = new SingleConnectionDataSource(connection, true);

		startWithSchema(testDataSource);
		List<String> tables = jdbc.queryForList("""
				SELECT table_name FROM information_schema.tables
				WHERE table_schema = ? AND table_type = 'BASE TABLE'
				ORDER BY table_name
				""", String.class, schema);
		assertEquals(List.of("athletes", "auth_sessions", "engine_fitness_profiles",
				"engine_fitness_race_timings", "engine_plan_resync_changes", "engine_plan_resyncs",
				"engine_plan_sessions", "engine_plan_weeks",
				"engine_plans", "engine_run_efforts", "engine_strategy_settings", "garmin_connections",
				"gemini_connections", "run_activities"), tables);
		assertEquals(0, jdbc.queryForObject("""
				SELECT COUNT(*) FROM information_schema.columns
				WHERE table_schema = ? AND table_name = 'run_activities' AND column_name = 'source'
				""", Integer.class, schema));

		jdbc.update("INSERT INTO athletes (google_subject, name) VALUES (?, ?)", "test-subject", "Test");
		jdbc.update("""
				INSERT INTO engine_fitness_profiles (athlete_id)
				SELECT id FROM athletes WHERE google_subject = 'test-subject'
				""");
		UUID planId = jdbc.queryForObject("""
				INSERT INTO engine_plans (athlete_id, title, race_distance_km, target_time_sec, race_date,
				  running_days_per_week, target_pace_sec_per_km, distance_gap_km, pace_gap_sec_per_km,
				  weeks_available, starting_profile, strategies)
				SELECT id, 'Race', 10, 3000, CURRENT_DATE, 3, 300, 0, 0, 4, '{}'::jsonb, '{}'::jsonb
				FROM athletes WHERE google_subject = 'test-subject' RETURNING id
				""", UUID.class);
		jdbc.update("INSERT INTO engine_plan_resyncs (plan_id, week_start, placeholder) VALUES (?, CURRENT_DATE, 'kept')",
				planId);
		jdbc.execute("""
				ALTER TABLE engine_plan_resyncs DROP COLUMN planned_distance_km,
				  DROP COLUMN actual_distance_km, DROP COLUMN reduction_percent
				""");
		jdbc.execute("ALTER TABLE engine_fitness_profiles DROP COLUMN last_successful_refresh_date");
		startWithSchema(testDataSource);
		assertEquals(1, jdbc.queryForObject("SELECT COUNT(*) FROM athletes", Integer.class));
		assertEquals(1, jdbc.queryForObject("SELECT COUNT(*) FROM engine_fitness_profiles", Integer.class));
		assertEquals(1, jdbc.queryForObject("""
				SELECT COUNT(*) FROM information_schema.columns WHERE table_schema = ?
				  AND table_name = 'engine_fitness_profiles' AND column_name = 'last_successful_refresh_date'
				""", Integer.class, schema));
		assertEquals("kept", jdbc.queryForObject(
				"SELECT placeholder FROM engine_plan_resyncs WHERE plan_id = ?", String.class, planId));
		assertEquals(3, jdbc.queryForObject("""
				SELECT COUNT(*) FROM information_schema.columns WHERE table_schema = ?
				  AND table_name = 'engine_plan_resyncs'
				  AND column_name IN ('planned_distance_km', 'actual_distance_km', 'reduction_percent')
				""", Integer.class, schema));
	}

	private void startWithSchema(DataSource source) {
		try (ConfigurableApplicationContext app = new SpringApplicationBuilder(RunningCoachApplication.class)
				.web(WebApplicationType.NONE)
				.properties("spring.main.banner-mode=off")
				.initializers(context -> context.getBeanFactory().registerSingleton("dataSource", source))
				.run()) {
			assertEquals("always", app.getEnvironment().getProperty("spring.sql.init.mode"));
		}
	}
}
