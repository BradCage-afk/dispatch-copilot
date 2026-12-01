package com.example.dispatch;

import com.example.dispatch.persistence.DbConfig;
import com.example.dispatch.sim.EngineConfig;

import java.time.Duration;

/** Everything needed to assemble the dispatch system. Spring fills it from application.properties. */
public record SystemConfig(
        DbConfig db,
        String strategy,
        String routing,              // "auto" (OSRM, then graph, then haversine) or "offline"
        String osrmUrl,
        Duration osrmTimeout,
        String extractor,            // "auto", "rules", "ml" or "llm"
        String llmApiKey,
        String llmModel,
        String llmBaseUrl,
        Duration llmTimeout,
        boolean useOnnx,
        EngineConfig engine,
        double speed,
        int startHour,
        boolean seedHistory,
        int historyCount,
        boolean ticker,
        String fleet) {

    /** Zero-configuration defaults: embedded H2 file, offline-capable, demo mode. */
    public static SystemConfig defaults(DbConfig db) {
        return new SystemConfig(db, "hungarian-batch", "auto", "https://router.project-osrm.org",
                Duration.ofMillis(1500), "auto", System.getenv("ANTHROPIC_API_KEY"), "claude-opus-5-5",
                "https://api.anthropic.com", Duration.ofSeconds(8), true, EngineConfig.defaults(), 20, 9, true, 1500,
                true, "metro");
    }

    /** For tests: no network, no LLM, no ticker thread, rule-based extraction. */
    public static SystemConfig offlineTest(DbConfig db) {
        return new SystemConfig(db, "hungarian-batch", "offline", "", Duration.ofMillis(100), "rules", null,
                "claude-opus-5-5", "https://api.anthropic.com", Duration.ofSeconds(1), false, EngineConfig.defaults(),
                20, 9, true, 300, false, "compact");
    }

    public SystemConfig withExtractor(String e) {
        return new SystemConfig(db, strategy, routing, osrmUrl, osrmTimeout, e, llmApiKey, llmModel, llmBaseUrl,
                llmTimeout, useOnnx, engine, speed, startHour, seedHistory, historyCount, ticker, fleet);
    }

    public SystemConfig withEngine(EngineConfig e) {
        return new SystemConfig(db, strategy, routing, osrmUrl, osrmTimeout, extractor, llmApiKey, llmModel, llmBaseUrl,
                llmTimeout, useOnnx, e, speed, startHour, seedHistory, historyCount, ticker, fleet);
    }
}
