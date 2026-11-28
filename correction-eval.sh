#!/usr/bin/env bash
# Offline evaluation of the correction-aware geocoder re-ranker
set -e
cd "$(dirname "$0")"
if [ -d "$HOME/.local/opt/jdk-21" ] && ! command -v java >/dev/null; then export JAVA_HOME=$HOME/.local/opt/jdk-21 PATH=$HOME/.local/opt/jdk-21/bin:$HOME/.local/opt/maven/bin:$PATH; fi
[ -f target/dispatch-copilot-0.1.0.jar ] || mvn -q -DskipTests package
java -cp target/dispatch-copilot-0.1.0.jar -Dloader.main=com.example.dispatch.geo.CorrectionRerankEval org.springframework.boot.loader.launch.PropertiesLauncher "$@"
