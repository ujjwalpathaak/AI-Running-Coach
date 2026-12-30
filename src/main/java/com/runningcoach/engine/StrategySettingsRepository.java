package com.runningcoach.engine;

import java.util.EnumMap;
import java.util.Map;
import java.util.UUID;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;
import org.springframework.transaction.annotation.Transactional;

@Repository
public class StrategySettingsRepository {
	private final JdbcTemplate jdbc;

	public StrategySettingsRepository(JdbcTemplate jdbc) {
		this.jdbc = jdbc;
	}

	public Map<EngineStage, String> find(UUID athleteId) {
		Map<EngineStage, String> selections = new EnumMap<>(EngineStage.class);
		jdbc.query("SELECT stage, strategy_id FROM engine_strategy_settings WHERE athlete_id = ?",
				row -> { selections.put(EngineStage.valueOf(row.getString("stage")), row.getString("strategy_id")); }, athleteId);
		return selections;
	}

	@Transactional
	public void save(UUID athleteId, Map<EngineStage, String> selections) {
		for (Map.Entry<EngineStage, String> entry : selections.entrySet()) {
			jdbc.update("""
					INSERT INTO engine_strategy_settings (athlete_id, stage, strategy_id)
					VALUES (?, ?, ?)
					ON CONFLICT (athlete_id, stage) DO UPDATE SET strategy_id = EXCLUDED.strategy_id
					""", athleteId, entry.getKey().name(), entry.getValue());
		}
	}
}
