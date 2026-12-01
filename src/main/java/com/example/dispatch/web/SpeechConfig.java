package com.example.dispatch.web;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.web.server.MimeMappings;
import org.springframework.boot.web.server.WebServerFactoryCustomizer;
import org.springframework.boot.web.servlet.server.ConfigurableServletWebServerFactory;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.CacheControl;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.servlet.config.annotation.ResourceHandlerRegistry;
import org.springframework.web.servlet.config.annotation.WebMvcConfigurer;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.concurrent.TimeUnit;

/**
 * Serves the in-browser speech recognition files (transformers.js, ONNX Runtime Web, Whisper) from data/asr, downloaded
 * once by tools/get-speech-model.sh. Recognition runs in the user's browser, so audio never reaches the server.
 */
@Configuration
@RestController
public class SpeechConfig implements WebMvcConfigurer {
    private final Path dir;

    public SpeechConfig(@Value("${dispatch.asr.dir:data/asr}") String dir) {
        this.dir = Path.of(dir).toAbsolutePath().normalize();
    }

    @Override
    public void addResourceHandlers(ResourceHandlerRegistry registry) {
        registry.addResourceHandler("/asr/**")
                .addResourceLocations(dir.toUri().toString())
                .setCacheControl(CacheControl.maxAge(30, TimeUnit.DAYS));
    }

    @Bean
    WebServerFactoryCustomizer<ConfigurableServletWebServerFactory> wasmMime() {
        return f -> {
            MimeMappings m = new MimeMappings(MimeMappings.DEFAULT);
            m.add("wasm", "application/wasm");
            m.add("mjs", "text/javascript");
            f.setMimeMappings(m);
        };
    }

    /** Whether the built-in speech model is installed, and which one. */
    @GetMapping("/api/speech/status")
    public Map<String, Object> status() throws IOException {
        Map<String, Object> s = new LinkedHashMap<>();
        Path model = dir.resolve("model.txt");
        boolean ok = Files.exists(model) && Files.exists(dir.resolve("lib/transformers.min.js"));
        s.put("available", ok);
        if (ok) {
            String name = Files.readString(model).strip();
            s.put("model", name);
            long bytes;
            try (var files = Files.walk(dir.resolve("models").resolve(name))) {
                bytes = files.filter(Files::isRegularFile).mapToLong(p -> p.toFile().length()).sum();
            }
            s.put("downloadMB", Math.round(bytes / 1e6));
        } else {
            s.put("hint", "Run tools/get-speech-model.sh on the server once to enable voice input in every browser.");
        }
        return s;
    }
}
