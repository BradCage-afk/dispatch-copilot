#!/usr/bin/env bash
# EXPLAIN of the open-queue query before and after its index: ./explain.sh [rows=100000]
set -e
cd "$(dirname "$0")"
if [ -d "$HOME/.local/opt/jdk-21" ] && ! command -v java >/dev/null; then export JAVA_HOME=$HOME/.local/opt/jdk-21 PATH=$HOME/.local/opt/jdk-21/bin:$HOME/.local/opt/maven/bin:$PATH; fi
[ -f target/dispatch-copilot-0.1.0.jar ] || mvn -q -DskipTests package
java -cp target/dispatch-copilot-0.1.0.jar -Dloader.main=com.example.dispatch.persistence.ExplainMain org.springframework.boot.loader.launch.PropertiesLauncher "$@"
