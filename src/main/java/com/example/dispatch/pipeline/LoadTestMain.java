package com.example.dispatch.pipeline;

import com.example.dispatch.DispatchSystem;
import com.example.dispatch.SystemConfig;
import com.example.dispatch.ml.ExtractorEvaluator;
import com.example.dispatch.persistence.DbConfig;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;

/**
 * Open-loop load generator (no external tools). Sends held-out calls at a fixed rate and reports throughput and
 * p50 / p95 / p99 latency per pipeline stage.
 *
 * In-process (default): boots a fresh system on an H2 file database with offline routing and the bundled ML model.
 *   ./loadtest.sh [messagesPerMinute=600] [seconds=60] [threads=16]
 * HTTP: drives a running server through POST /api/messages and reads the server-side stage timings.
 *   ./loadtest.sh 600 60 16 http://localhost:8080
 */
public final class LoadTestMain {
    public static void main(String[] args) throws Exception {
        int perMinute = args.length > 0 ? Integer.parseInt(args[0]) : 600;
        int seconds = args.length > 1 ? Integer.parseInt(args[1]) : 60;
        int threads = args.length > 2 ? Integer.parseInt(args[2]) : 16;
        String url = args.length > 3 ? args[3] : null;
        List<String> texts = ExtractorEvaluator.heldOut().stream().map(ExtractorEvaluator.Row::text).toList();
        int total = perMinute * seconds / 60;

        LatencyRecorder rec = new LatencyRecorder();
        DispatchSystem sys = null;
        HttpClient http = null;
        Path dir = null;
        if (url == null) {
            dir = Files.createTempDirectory("dispatch-load");
            SystemConfig base = SystemConfig.defaults(DbConfig.h2File(dir.resolve("db").toString()));
            SystemConfig cfg = new SystemConfig(base.db(), base.strategy(), "offline", "", base.osrmTimeout(), "ml", null,
                    base.llmModel(), base.llmBaseUrl(), base.llmTimeout(), true, base.engine(), 20, 18, true, 1500, true, "metro");
            sys = new DispatchSystem(cfg);
            System.out.printf("In-process load test · DB %s · pool size %d · extractor %s · routing offline%n",
                    sys.db.dialect(), sys.db.poolSize(), sys.extractors.active());
        } else {
            http = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(5)).build();
            System.out.println("HTTP load test against " + url);
        }
        System.out.printf("Target %d msg/min for %d s (%d messages), %d worker threads%n", perMinute, seconds, total, threads);

        ExecutorService workers = Executors.newFixedThreadPool(threads);
        ScheduledExecutorService pacer = Executors.newSingleThreadScheduledExecutor();
        AtomicInteger sent = new AtomicInteger(), done = new AtomicInteger(), failed = new AtomicInteger();
        long periodNs = 60_000_000_000L / perMinute;
        long start = System.nanoTime();
        DispatchSystem fsys = sys;
        HttpClient fhttp = http;
        ObjectMapper om = new ObjectMapper();
        pacer.scheduleAtFixedRate(() -> {
            int k = sent.getAndIncrement();
            if (k >= total) return;
            String text = texts.get(k % texts.size());
            workers.submit(() -> {
                long t0 = System.nanoTime();
                try {
                    if (fsys != null) {
                        fsys.pipeline.process(text, null);
                    } else {
                        String body = om.writeValueAsString(Map.of("text", text));
                        HttpResponse<String> r = fhttp.send(HttpRequest.newBuilder(URI.create(url + "/api/messages"))
                                .header("content-type", "application/json").POST(HttpRequest.BodyPublishers.ofString(body)).build(),
                                HttpResponse.BodyHandlers.ofString());
                        if (r.statusCode() != 200) throw new IllegalStateException("HTTP " + r.statusCode());
                        JsonNode st = om.readTree(r.body()).path("stageMs");
                        st.fields().forEachRemaining(e -> rec.record(e.getKey(), (long) (e.getValue().asDouble() * 1000)));
                    }
                    rec.record("client", (System.nanoTime() - t0) / 1000);
                    done.incrementAndGet();
                } catch (Exception e) {
                    failed.incrementAndGet();
                }
            });
        }, 0, periodNs, TimeUnit.NANOSECONDS);

        while (done.get() + failed.get() < total && System.nanoTime() - start < (seconds + 120) * 1_000_000_000L) Thread.sleep(200);
        double wall = (System.nanoTime() - start) / 1e9;
        pacer.shutdownNow();
        workers.shutdown();
        workers.awaitTermination(30, TimeUnit.SECONDS);

        Map<String, Map<String, Double>> stages = sys != null ? sys.latency.summary() : rec.summary();
        Map<String, Map<String, Double>> client = rec.summaryOf(List.of("client"));
        System.out.printf(Locale.ROOT, "%nCompleted %d, failed %d in %.1f s · throughput %.0f msg/min (target %d)%n",
                done.get(), failed.get(), wall, done.get() / wall * 60, perMinute);
        System.out.printf(Locale.ROOT, "%-10s %8s %9s %9s %9s %9s%n", "stage", "count", "p50 ms", "p95 ms", "p99 ms", "max ms");
        stages.putAll(client);
        stages.forEach((k, v) -> System.out.printf(Locale.ROOT, "%-10s %8.0f %9.2f %9.2f %9.2f %9.2f%n", k, v.get("count"),
                v.get("p50_ms"), v.get("p95_ms"), v.get("p99_ms"), v.get("max_ms")));
        if (sys != null) {
            long incidents = fsys.daos.tx().<Long>read(c -> fsys.daos.incidents().count(c)) - fsys.cfg.historyCount();
            System.out.printf("Live incidents created: %d (repeated calls about the same event were merged by dedup)%n", incidents);
            sys.close();
        }
        System.exit(failed.get() == 0 ? 0 : 1);
    }
}
