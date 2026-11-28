#!/usr/bin/env bash
# Runs the strategy benchmark and prints the results table: ./benchmark.sh [incidents] [hours] [seed]
set -e
cd "$(dirname "$0")"
if [ -d "$HOME/.local/opt/jdk-21" ] && ! command -v java >/dev/null; then export JAVA_HOME=$HOME/.local/opt/jdk-21 PATH=$HOME/.local/opt/jdk-21/bin:$HOME/.local/opt/maven/bin:$PATH; fi
[ -f target/dispatch-copilot-0.1.0.jar ] || mvn -q -DskipTests package
java ${JAVA_OPTS:-} -cp target/dispatch-copilot-0.1.0.jar -Dloader.main=com.example.dispatch.sim.BenchmarkMain org.springframework.boot.loader.launch.PropertiesLauncher "$@"
