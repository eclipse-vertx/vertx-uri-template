# Formal Verification Artifacts — Vert.x URI Template

This directory contains the reproducible formal verification suite, independent reference models, OpenJML specifications, bounded model checking harnesses, concurrency checks, property/fuzzing tests, proof mutation tests, counterexamples, and audit reports for `eclipse-vertx/vertx-uri-template`.

## Repository Layout

- [`formal/specifications/rfc-requirements.md`](specifications/rfc-requirements.md): Normative RFC 6570 / Erratum 6937 / RFC 3986 / RFC 3987 / RFC 3629 / JMM requirements and documented ambiguities (`AMB-01`..`AMB-05`).
- [`formal/reference-model/`](reference-model/):
  - `SpecReference.java`: Independent RFC 6570 reference parser and expander.
  - `UriTemplateSpec.lean`: Lean 4 mathematical reference model and machine-checked theorems.
  - `UriTemplateModel.dfy`: Dafny parser loop invariants and termination model.
- [`formal/openjml/specs/`](openjml/specs/): External `.jml` specifications mirroring `io.vertx.uritemplate.*` and trusted JDK/Netty/Vert.x dependency contracts.
- [`formal/model-checking/`](model-checking/):
  - `JbmcHarness.java`: JBMC bounded bytecode verification harnesses.
  - `UriTemplateConcurrency.tla` (+ `.cfg`): TLA+ model of constructor publication (`DEF-011`) and thread-local `PctEncoder` isolation.
- [`formal/proof-mutations/`](proof-mutations/): Automated code and specification mutation script (`run-proof-mutations.sh`) confirming OpenJML ESC and Dafny reject buggy implementations and vacuous/false specs.
- [`formal/counterexamples/`](counterexamples/): Complete defect catalog (`defects-catalog.md`) and baseline/post-fix differential audit summaries.
- [`formal/fuzzing/`](fuzzing/): Preserved Jazzer crash witness for `DEF-003`.
- [`formal/verification-harness/`](verification-harness/): Isolated Maven project containing JUnit 5 defect regression tests (`DefectRegressionTest`), jqwik property tests (`UriTemplatePropertiesTest`), Jazzer fuzzing (`UriTemplateFuzzTest`), jcstress concurrency tests (`UriTemplateJcstressSuite`), and PIT mutation configuration.
- [`formal/scripts/`](scripts/): Differential audit, complexity scaling audit, spec integrity checker, and unified verification runner (`run-verification.sh`).
- [`formal/reports/`](reports/): Baseline and post-fix JaCoCo CSVs, PIT mutation HTML/XML reports, `javap` production method inventory, complexity scaling measurements, jcstress reports, and `final-verification-report.md`.
- [`formal/logs/`](logs/): Raw solver, model-checker, fuzzer, and test logs.
- [`formal/requirements-traceability.csv`](requirements-traceability.csv): Requirement-by-requirement traceability matrix (`REQ-GRAM-*`, `REQ-ENC-*`, `REQ-EXP-*`, `REQ-EXT-01`, `REQ-SAF-01`, `REQ-CON-01`, `REQ-TERM-01`).
- [`formal/verification-results.json`](verification-results.json): Machine-readable accounting of every production class/method, RFC requirement status, solver stats, coverage metrics, and trusted computing base.

## Reproducible Verification Command

Run the local verification pipeline end-to-end:

```bash
./formal/scripts/run-verification.sh
```

To also execute differential testing (1.28M+ cases), complexity audit, Jazzer fuzzing, JBMC, PIT mutation testing, and jcstress:

```bash
mvn -q install -DskipTests
mvn -f formal/verification-harness/pom.xml test -Dtest=DefectRegressionTest,UriTemplatePropertiesTest
mvn -f formal/verification-harness/pom.xml test -Dtest=UriTemplateFuzzTest -DJAZZER_FUZZ=1
mvn -f formal/verification-harness/pom.xml pitest:mutationCoverage
```

## CI Gate & Branch Protection Setup

The proposed GitHub Actions gate is defined in [`.github/workflows/formal-verification.yml`](../.github/workflows/formal-verification.yml). Note that **branch protection is NOT automatically enabled** by adding this workflow file.

To make the verification check mandatory on `main`:
1. Open repository **Settings -> Branches -> Branch protection rules** (or **Rules -> Rulesets**).
2. Target `main` and enable **Require status checks to pass before merging**.
3. Select the status checks emitted by `Formal Verification Gate` (`unit-and-differential`, `lean-dafny-tlc`, `openjml-strict-gate`, `pit-and-proof-mutations`).
4. Enable **Require branches to be up to date before merging** and **Do not allow bypassing the above settings**.
