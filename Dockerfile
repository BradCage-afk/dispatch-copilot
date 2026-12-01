# Dispatch Copilot as one container: the Java server, the dashboard, and the in-browser speech model.
#   docker build -t dispatch-copilot .
#   docker run -p 8085:8085 -v dispatch-data:/app/data dispatch-copilot
# The H2 database lives in /app/data: mount a volume there so incidents and history survive restarts.

# ---- build the jar
FROM maven:3.9-eclipse-temurin-21 AS build
WORKDIR /src
COPY pom.xml .
RUN mvn -q -B dependency:go-offline
COPY src ./src
RUN mvn -q -B -DskipTests package

# ---- download the speech model (transformers.js, ONNX Runtime Web, Whisper base) once, at build time
FROM debian:bookworm-slim AS asr
RUN apt-get update && apt-get install -y --no-install-recommends curl ca-certificates && rm -rf /var/lib/apt/lists/*
WORKDIR /w
COPY tools/get-speech-model.sh tools/
RUN bash tools/get-speech-model.sh base

# ---- runtime
FROM eclipse-temurin:21-jre
WORKDIR /app
RUN useradd --system --uid 10001 dispatch && mkdir -p /app/data && chown dispatch /app/data
COPY --from=build /src/target/dispatch-copilot-0.1.0.jar app.jar
COPY --from=asr /w/data/asr /app/asr
USER dispatch
ENV PORT=8085 JAVA_OPTS="-XX:MaxRAMPercentage=75"
EXPOSE 8085
VOLUME /app/data
CMD ["sh", "-c", "exec java $JAVA_OPTS -jar app.jar --server.port=${PORT} --server.address=0.0.0.0 --dispatch.asr.dir=/app/asr"]
