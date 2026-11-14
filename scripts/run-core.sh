#!/usr/bin/env bash
# Builds the shared library and starts core-service on http://localhost:8101
# Prerequisites: JDK 21, Maven 3.9+, MySQL with database/ applied, Keycloak with the turfclub realm.
set -euo pipefail
cd "$(dirname "$0")/.."
mvn -q -DskipTests install
mvn -q -pl core-service spring-boot:run
