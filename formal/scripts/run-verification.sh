#!/usr/bin/env bash
set -euo pipefail

ROOT_DIR="$(cd "$(dirname "$0")/../.." && pwd)"
cd "$ROOT_DIR"

echo "=== [1/7] Maven build & unit/TCK suite ==="
mvn -q test

echo "=== [2/7] Formal Regression, jqwik PBT, & Differential Audit ==="
mvn -q -f formal/verification-harness/pom.xml test -Dtest=DefectRegressionTest,UriTemplatePropertiesTest

echo "=== [3/7] Lean 4 Independent Mathematical Model ==="
lean formal/reference-model/UriTemplateSpec.lean

echo "=== [4/7] Dafny Parser Loop Invariants & Termination ==="
dafny verify formal/reference-model/UriTemplateModel.dfy

echo "=== [5/7] TLA+/TLC Concurrency & Safe-Publication Check ==="
java -cp "${TLA2TOOLS_JAR:-/Users/sam/.vertx-formal-tools/tlaplus/tla2tools.jar}" tlc2.TLC \
  -metadir /tmp/tlc-ci-meta \
  -config formal/model-checking/UriTemplateConcurrencySafe.cfg \
  formal/model-checking/UriTemplateConcurrency.tla

echo "=== [6/7] Proof Mutation Testing ==="
formal/proof-mutations/run-proof-mutations.sh

echo "=== [7/7] OpenJML ESC & Spec Integrity Gate ==="
OPENJML_BIN="${OPENJML_BIN:-/Users/sam/.vertx-formal-tools/openjml/openjml}"
Z3_BIN="${Z3_BIN:-/Users/sam/.vertx-formal-tools/openjml/Solvers-macos-arm64/z3-4.16.0}"
mvn -q dependency:build-classpath -Dmdep.outputFile=formal/logs/compile-classpath.txt -DincludeScope=compile
CP="$(cat formal/logs/compile-classpath.txt | tr -d '\n')"
"$OPENJML_BIN" --esc --check-feasibility=all --prover=z3_4_16 --exec="$Z3_BIN" \
  -cp "$CP:src/main/java:src/main/generated" \
  --specs-path formal/openjml/specs --timeout=15 --timeout-method=25 --progress \
  src/main/java/io/vertx/uritemplate/ExpandOptions.java \
  src/main/generated/io/vertx/uritemplate/ExpandOptionsConverter.java \
  src/main/java/io/vertx/uritemplate/UriTemplate.java \
  src/main/java/io/vertx/uritemplate/Variables.java \
  src/main/java/io/vertx/uritemplate/impl/VariablesImpl.java \
  src/main/java/io/vertx/uritemplate/impl/UriTemplateImpl.java > formal/logs/openjml-gate.log 2>&1 || true
python3 formal/scripts/verify-spec-integrity.py --openjml-log formal/logs/openjml-gate.log
