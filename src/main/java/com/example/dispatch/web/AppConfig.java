package com.example.dispatch.web;

import com.example.dispatch.DispatchSystem;
import com.example.dispatch.SystemConfig;
import com.example.dispatch.persistence.DbConfig;
import com.example.dispatch.sim.EngineConfig;
import com.example.dispatch.sim.ScenarioRunner;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

import java.time.Duration;

/** Spring only reads configuration and exposes the plain-Java system as beans. */
@Configuration
public class AppConfig {

    @Bean(destroyMethod = "close")
    public DispatchSystem dispatchSystem(
            @Value("${dispatch.db.url}") String url,
            @Value("${dispatch.db.user}") String user,
            @Value("${dispatch.db.password}") String password,
            @Value("${dispatch.db.pool-size}") int pool,
            @Value("${dispatch.strategy}") String strategy,
            @Value("${dispatch.routing}") String routing,
            @Value("${dispatch.osrm.url}") String osrmUrl,
            @Value("${dispatch.osrm.timeout-ms}") long osrmTimeout,
            @Value("${dispatch.extractor}") String extractor,
            @Value("${dispatch.llm.api-key:${ANTHROPIC_API_KEY:}}") String apiKey,
            @Value("${dispatch.llm.model}") String model,
            @Value("${dispatch.llm.base-url}") String llmUrl,
            @Value("${dispatch.llm.timeout-ms}") long llmTimeout,
            @Value("${dispatch.ml.onnx}") boolean onnx,
            @Value("${dispatch.auto-approve}") boolean autoApprove,
            @Value("${dispatch.preemption}") boolean preemption,
            @Value("${dispatch.prepositioning}") boolean prepositioning,
            @Value("${dispatch.surge-detection}") boolean surge,
            @Value("${dispatch.sim.speed}") double speed,
            @Value("${dispatch.sim.start-hour}") int startHour,
            @Value("${dispatch.sim.seed}") long seed,
            @Value("${dispatch.history.count}") int historyCount,
            @Value("${dispatch.fleet:metro}") String fleet) {
        EngineConfig d = EngineConfig.defaults();
        EngineConfig ec = new EngineConfig(autoApprove, preemption, d.preemptMargin(), d.dedupRadiusM(), d.dedupWindowMs(),
                prepositioning, d.repositionEveryMs(), surge, d.mutualAidUnits(), d.mutualAidDelayMs(), d.snapshotEveryMs(), seed);
        SystemConfig cfg = new SystemConfig(new DbConfig(url, user, password, pool), strategy, routing, osrmUrl,
                Duration.ofMillis(osrmTimeout), extractor, apiKey, model, llmUrl, Duration.ofMillis(llmTimeout), onnx, ec,
                speed, startHour, historyCount > 0, historyCount, true, fleet);
        return new DispatchSystem(cfg);
    }

    @Bean
    public ScenarioRunner scenarioRunner(DispatchSystem sys) { return new ScenarioRunner(sys.pipeline); }
}
