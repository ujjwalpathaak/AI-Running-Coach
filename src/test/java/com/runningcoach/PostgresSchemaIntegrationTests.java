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
				"engine_fitness_race_timings", "engine_plan_resyncs",
				"engine_plan_sessions", "engine_plan_weeks",
				"engine_plans", "engine_run_efforts", "engine_strategy_settings", "garmin_connections",
				"run_activities"), tables);
		assertEquals(0, jdbc.queryForObject("""
				SELECT COUNT(*) FROM information_schema.columns
				WHERE table_schema = ? AND table_name = 'run_activities' AND column_name = 'source'
				""", Integer.class, schema));

		jdbc.update("INSERT INTO athletes (google_subject, name) VALUES (?, ?)", "test-subject", "Test");
		startWithSchema(testDataSource);
		assertEquals(1, jdbc.queryForObject("SELECT COUNT(*) FROM athletes", Integer.class));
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
