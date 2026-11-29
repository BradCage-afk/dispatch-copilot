package com.example.dispatch.sim;

import com.example.dispatch.pipeline.MessagePipeline;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.ScheduledFuture;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.Consumer;

/** Scripted, timed sequences of mixed-language calls, played through the real pipeline. */
public final class ScenarioRunner {
    public record Step(long delayMs, String text) {}

    public record Scenario(String name, String title, String description, List<Step> steps) {}

    public static final Map<String, Scenario> SCENARIOS = new LinkedHashMap<>();

    static {
        add(new Scenario("demo", "City-wide evening",
                "Six calls across Bengaluru in English, Hindi, Kannada and code-mixed speech.", List.of(
                new Step(0, "Fire in a 3 storey building near Silk Board junction, people trapped on the top floor, lots of smoke"),
                new Step(5000, "Hebbal flyover pe truck palat gaya, driver ghayal hai, khoon beh raha hai"),
                new Step(5000, "ಮೆಜೆಸ್ಟಿಕ್ ಬಳಿ ಒಬ್ಬ ಅಜ್ಜ ಪ್ರಜ್ಞೆ ತಪ್ಪಿ ಬಿದ್ದಿದ್ದಾರೆ, ಬೇಗ ಬನ್ನಿ"),
                new Step(5000, "Chain snatching near Jayanagar police station, a woman is injured"),
                new Step(5000, "bhai silk board ke paas aag lagi hai, building se dhuan nikal raha hai"),
                new Step(6000, "Koramangala alli ondu car accident aagide, ibbaru gaayalu, ambulance kalsi"))));
        add(new Scenario("monsoon", "Monsoon flooding in Bellandur",
                "A burst of flood reports around Bellandur: surge detection, priority escalation and mutual aid.", List.of(
                new Step(0, "Flood water entering houses in Bellandur, many people stuck on the first floor"),
                new Step(3000, "Ecospace ke paas paani bhar gaya hai, gaadi mein log phas gaye hain"),
                new Step(3000, "ಬೆಳ್ಳಂದೂರಿನಲ್ಲಿ ಪ್ರವಾಹ, ಮನೆಗಳಿಗೆ ನೀರು ನುಗ್ಗಿದೆ, ಮಕ್ಕಳು ಸಿಕ್ಕಿಹಾಕಿಕೊಂಡಿದ್ದಾರೆ"),
                new Step(3000, "Bellandur lake road flooded, a bike rider fell and is bleeding, water is rising"),
                new Step(3000, "Old lady unconscious in flooded house near Bellandur police station, need ambulance"),
                new Step(3000, "बेलंदूर में बाढ़ आ गई है, पानी भर गया है, तीन लोग फंसे हैं"),
                new Step(3000, "Iblur junction pe paani bhar gaya, ek bachcha doob raha hai, jaldi aao"))));
        add(new Scenario("preemption", "Critical call steals a unit",
                "A minor call takes the nearest ambulance, then a critical cardiac arrest nearby preempts it.", List.of(
                new Step(0, "Small cut on the hand at Koramangala 5th block, minor injury, needs first aid"),
                new Step(4000, "Old man collapsed near Sony World junction, not breathing, he is unconscious"),
                new Step(4000, "Bus and lorry collision near Tin Factory, 5 people injured, two are bleeding badly"))));
    }

    private static void add(Scenario s) { SCENARIOS.put(s.name(), s); }

    private final MessagePipeline pipeline;
    private final ScheduledExecutorService exec = Executors.newSingleThreadScheduledExecutor(r -> {
        Thread t = new Thread(r, "scenario");
        t.setDaemon(true);
        return t;
    });
    private final AtomicInteger runs = new AtomicInteger();
    private final java.util.List<ScheduledFuture<?>> pending = new java.util.concurrent.CopyOnWriteArrayList<>();

    public ScenarioRunner(MessagePipeline pipeline) { this.pipeline = pipeline; }

    /** Plays the scenario asynchronously; returns the total duration in ms. */
    public long run(String name, Consumer<String> onError) {
        Scenario s = SCENARIOS.get(name);
        if (s == null) throw new IllegalArgumentException("unknown scenario " + name);
        int run = runs.incrementAndGet();
        long at = 0;
        int k = 0;
        for (Step step : s.steps()) {
            at += step.delayMs();
            String key = "scenario-" + name + "-" + run + "-" + (k++);
            pending.add(exec.schedule(() -> {
                try {
                    pipeline.process(step.text(), key);
                } catch (RuntimeException e) {
                    onError.accept(e.getMessage());
                }
            }, at, TimeUnit.MILLISECONDS));
        }
        return at;
    }

    /** Cancels calls of running scenarios that have not been delivered yet (used by reset). */
    public int cancelAll() {
        int n = 0;
        for (ScheduledFuture<?> f : pending) if (f.cancel(false)) n++;
        pending.clear();
        return n;
    }

    /** Runs every step immediately on the caller's thread (used by tests). */
    public void runNow(String name) {
        int run = runs.incrementAndGet();
        int k = 0;
        for (Step step : SCENARIOS.get(name).steps()) pipeline.process(step.text(), "scenario-" + name + "-" + run + "-" + (k++));
    }
}
