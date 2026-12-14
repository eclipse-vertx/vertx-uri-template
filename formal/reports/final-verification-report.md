# Formal Verification Audit Report — Eclipse Vert.x URI Template

**Repository:** `https://github.com/eclipse-vertx/vertx-uri-template`  
**Baseline Commit SHA:** `6d6aee13e287777b62d62462bda90ae5df62ebe5` (`main`)  
**Audit Branch:** `formal-verification-audit`  
**Baseline Audit Commit:** `5ed2933`  
**Date:** 2026-12-14  

---

## 1. Executive Summary

An exhaustive, adversarial formal verification audit of `eclipse-vertx/vertx-uri-template` was executed against **RFC 6570**, **RFC 6570 Verified Erratum ID 6937**, **RFC 3986**, **RFC 3987**, **RFC 3629**, **Java Language / UTF-16 / JMM §17.5 semantics**, and **Vert.x public API contracts** (`UriTemplate`, `Variables`, `ExpandOptions`, `ExpandOptionsConverter`, `UriTemplateImpl`, `VariablesImpl`).

Despite passing 100% of the upstream Maven unit and TCK suite (`24/24` tests, `0` failures), independent mathematical modeling, deductive verification (`OpenJML ESC`), bounded model checking (`JBMC`, `TLA+/TLC`), differential verification (`1,280,434` test cases), property-based testing (`jqwik`), coverage-guided fuzzing (`Jazzer`), and complexity profiling uncovered **12 distinct defects (`DEF-001`–`DEF-012`)**, including critical null-pointer crashes, UTF-16 surrogate splitting and silent character drops, parser unsoundness, percent-encoding state leaks, and JMM unsafe publication.

Minimal fixes were applied to `UriTemplateImpl.java`, `VariablesImpl.java`, and one pre-existing non-RFC assertion in `UriTemplateTest.java:38` (`{}` empty expression), and the complete verification stack was re-executed after the final edit.

**Honest Acceptance Gate Summary:**
- We do **not** claim 100% deductive Java proof discharge. Under OpenJML ESC (`Z3 4.16.0`, `--check-feasibility=all`), **78 / 117** checked methods/constructors/initializations proved with zero warnings (`26` with warnings, `11` solver timeouts on multi-loop AST methods, `1` solver timeout error on `parseLiterals`, and `1` JDK `Object.toStringModeled` feasibility artifact on `VariablesImpl.toString`). A focused `CVC5 1.3.2` cross-check proved **26 / 26** targeted predicate/API/operator methods with `0` warnings and `0` timeouts.
- Independent **Lean 4** (`0` `sorry`, `0` errors) and **Dafny** (`11/11` verified) reference models establish soundness, termination, and key RFC theorems at the model level; Java correspondence is established via `1,280,434` differential tests, `20,050` jqwik tries, and `988,212` Jazzer runs (zero crashes or RFC discrepancies post-fix, leaving only documented ambiguity `AMB-04`).

---

## 2. Reproducible Baseline & Toolchain

| Component | Version / Detail |
|---|---|
| Upstream Git Commit | `6d6aee13e287777b62d62462bda90ae5df62ebe5` |
| OS & Architecture | macOS (Darwin arm64, 8 CPUs) |
| JDK / Maven | OpenJDK `25.0.1` (`temurin-25`), `--release 11` target |
| OpenJML / Solvers | OpenJML `21.0.30`, Z3 `4.16.0`, CVC5 `1.3.2` |
| Model Checkers | JBMC `6.11.0` (`linux/arm64` Docker), TLA+ Tools `1.8.0` (`TLC`) |
| Theorem Provers (Models) | Lean `4.36.0`, Dafny `4.11.0` |
| Dynamic & Mutation | Jazzer `0.24.0`, jqwik `1.9.2`, PIT `1.20.4` (`1.19.1` baseline), jcstress `0.16`, JaCoCo `0.8.12` |
| Upstream Dependencies | `io.vertx:vertx-core:5.3.0-SNAPSHOT`, `io.netty:netty-common:4.2.22.Final` |

Upstream test suite on unmodified baseline (`6d6aee1`): `24` tests run, `0` failures, `0` errors, `0` skipped.

---

## 3. Defects Discovered & Fixed (`DEF-001` – `DEF-012`)

Full details, witnesses, and minimal reproducers are preserved in [`formal/counterexamples/defects-catalog.md`](../counterexamples/defects-catalog.md) and executable JUnit 5 regressions in [`DefectRegressionTest.java`](../verification-harness/src/test/java/formal/regressions/DefectRegressionTest.java).

| ID | Severity | Location | RFC / Contract Violated (`REQ-*`) | Minimal Reproducible Counterexample | Root Cause & Minimal Fix Status |
|---|---|---|---|---|---|
| **DEF-001** | High | `Parser.parseLiterals` | `REQ-GRAM-02`, `REQ-ENC-01` (RFC 6570 §2.1 `ucschar` / `iprivate`; `index.adoc:111`) | `UriTemplate.of("€")` (or `"\uE000"`): Expected `"%E2%82%AC"` -> Actual `IllegalArgumentException` | BMP non-surrogate literals (`€`, `\uE000`) rejected. **Fixed** (`isUcschar(ch) \|\| isIprivate(ch)`). |
| **DEF-002** | Medium | `Parser.parseLiterals` | `REQ-GRAM-02` (RFC 6570 §2.1 Verified Erratum ID 6937 `%x26-3B`) | `UriTemplate.of("'")` (or `"a'b"`): Expected `"'"` -> Actual `IllegalArgumentException` | Single quote `'` (`0x27`) rejected. **Fixed** (`0x26 <= ch && ch <= 0x3B`). |
| **DEF-003** | Critical | `Parser.parseExpression`, `parseVariableList` | `REQ-GRAM-04`, `REQ-GRAM-07`, `REQ-GRAM-11`, `REQ-SAF-01` (RFC 6570 §2.2, §2.3) | `UriTemplate.of("{}").expandToString(vars)` (or `{+}`, `{?}`): Expected `IllegalArgumentException` at parse time -> Actual accepted, then `NullPointerException` at `UriTemplateImpl.java:208` | Empty `{}` / `{+}` / `{?}` inserted `null` `Varspec`, crashing `expandToString` with `NPE` (`UriTemplateImpl.java:208`). **Fixed** (non-empty variable list required; `UriTemplateTest:38` updated from `2` to `0`). |
| **DEF-004** | Critical | `Operator.expand` | `REQ-ENC-05`, `REQ-ENC-06`, `REQ-SAF-01` (RFC 6570 §2.4.1, §3.2.1) | `UriTemplate.of("{s:1}").expandToString(vars.set("s", "\uD83C\uDF09abc"))`: Expected `"%F0%9F%8C%89"` -> Actual `StringIndexOutOfBoundsException` (and `{s:2}` truncated after 1 code point) | `:N` sliced UTF-16 `char` count via `substring(0, maxLength)`, splitting surrogate pairs and crashing with `SIOOBE`. **Fixed** (`truncateCodePoints`). |
| **DEF-005** | High | `encodeString`, `PctEncoder.encode` | `REQ-ENC-07`, `REQ-SAF-01` (RFC 3629 §4, Java UTF-16) | `"\uD83C"` -> `StringIndexOutOfBoundsException`; `"\uD83Ca"` -> Expected `IllegalArgumentException`, Actual `""` (silently drops `'a'`) | Trailing unpaired surrogate crashed (`SIOOBE`); `\uD83Ca` silently dropped `'a'` via ignored `Malformed` `CoderResult`. **Fixed** (reject unpaired surrogates with `IllegalArgumentException`). |
| **DEF-006** | High | `Parser.parsePctEncoded`, `parseVarchar`, `Operator.format` | `REQ-GRAM-03`, `REQ-GRAM-08`, `REQ-GRAM-09`, `REQ-ENC-02`, `REQ-ENC-06` (RFC 6570 §2.3, §3.2.7–§3.2.9) | `"{?%E2%82%AC,%F0%9F%8C%89}"` -> `"?%E2%82%AC=euro&%E2%82%AC=bridge"` (stale `pctEncoded` leak); `"{?%F0%9F%8C%89}"` -> `"?%00=v"`; `"{?%61}"` -> `"?a=v"`; `"{?%2f}"` -> `"?%2F=v"` | `CharBuffer.allocate(1)` overflowed on 4-byte UTF-8 (`%F0%9F%8C%89` -> `%00`), stale `pctEncoded` leaked across vars, `encodeName(decoded)` normalized `%61`/`%2f`. **Fixed** (4-byte stack buffer, 2-char `CharBuffer`, reset `pctEncoded`, use `variable.varname` verbatim in `Operator.format`). |
| **DEF-007** | Medium | `Operator.format(Varspec, Map)` | `REQ-ENC-02`, `REQ-EXP-14` (RFC 6570 §2.3, §3.2.7–§3.2.9) | `UriTemplate.of("{?%2F_map}").expandToString(vars.set("%2F_map", Map.of("k", "v")))`: Expected `"?%2F_map=k,v"` -> Actual `"?%252F_map=k,v"` | Unexploded map with pct-encoded `varname` (`{?%2F_map}`) double-encoded to `?%252F_map=...`. **Fixed** (use `variable.varname` verbatim). |
| **DEF-008** | Medium | `PathStyleParameterExpansion.join` | `REQ-EXP-10`, `REQ-EXP-14` (RFC 6570 §3.2.7, Appendix A) | `UriTemplate.of("{;m*}").expandToString(vars.set("m", Map.of("k1", "")))`: Expected `";k1"` -> Actual `";k1="` | `{;m*}` with `""` entry emitted `;k1=` instead of `;k1` (`!entry && value.isEmpty()`). **Fixed** (`value.isEmpty()`). |
| **DEF-009** | Medium | `ReservedExpansion`, `FragmentExpansion` | `REQ-ENC-03`, `REQ-EXP-06`, `REQ-EXP-07`, `REQ-EXP-14` (RFC 6570 §3.2.1) | `UriTemplate.of("{+m*}").expandToString(vars.set("m", Map.of("%20", "%2F")))`: Expected `"%20=%2F"` (and `"#%20=%2F"` for `#`) -> Actual `"%2520=%2F"` | Exploded map keys used `encodeName` (`allowPctEncoded=false`), double-encoding `%20` to `%2520`. **Fixed** (override `encodeName`). |
| **DEF-010** | High | `Operator.expand`, `Operator.format` | `REQ-EXP-03`, `REQ-EXP-13`, `REQ-EXP-14`, `REQ-SAF-01` (RFC 6570 §2.3, §3.2.1; `Variables.addAll`) | `UriTemplate.of("{list}").expandToString(vars.set("list", Arrays.asList("a", null)))`: Expected `"a"` (and `""` for all-`null`) -> Actual `NullPointerException` | `null` elements in `List` or `null` values in `Map` threw `NPE`. **Fixed** (skip `null` entries; all-`null` composite treated as undefined). |
| **DEF-011** | Low/Med | `UriTemplateImpl`, `Expression`, `Parser` | `REQ-CON-01` (JMM §17.5 Final Field Semantics, Javadoc immutability) | Plain-field unsynchronized publication of constructed `UriTemplateImpl`: **TLC** trace `readerObserved = {0}` (post-constructor list mutation weakens safe publication) | Post-constructor mutation of `terms`/`Expression.value` lists exposed incomplete AST under racy publication (`TLC` `AstAlwaysFullyVisible` counterexample). **Fixed** (construct `Collections.unmodifiableList` via constructors after parsing). |
| **DEF-012** | Low | `Parser.parsePctEncoded`, `parseURITemplate` | `REQ-GRAM-11`, `REQ-TERM-01` (Vert.x `UriTemplate.of` contract, linear resource bound) | `UriTemplate.of(null)`: Expected `IllegalArgumentException` -> Actual `NullPointerException`; `parsePctEncoded` on `K` `%FF` triplets executes `O(K^2)` `Arrays.copyOf` allocations | `Arrays.copyOf` caused `O(K^2)` allocation on `%XX` chains; `UriTemplate.of(null)` threw `NPE` instead of `IAE`. **Fixed** (`byte[4]`, `parseLiterals` direct scan, `s == null => IAE`). |

Additional findings addressed during final deductive verification:
- **Integer-sum overflow guards**: `pos + 1` / `pos + 2` / `i + 1` in `parseLiterals` and `encodeString` changed to subtraction bounds (`pos < s.length() - 2`, `i < len - 1`) to preclude 32-bit signed overflow.
- **Unchecked casts in `VariablesImpl`**: `getSingle`, `getList`, and `getMap` now perform explicit `instanceof` checks raising `ClassCastException` before casting.
- **Liskov specification bug caught by OpenJML**: `Cat2.join` in initial `.jml` asserted `\result.equals(name + "=" + value)` unconditionally, contradicting subclass `PathStyleParameterExpansion.join`.

---

## 4. Specification Ambiguities Documented (`AMB-01` – `AMB-05`)

Preserved in [`formal/specifications/rfc-requirements.md`](../specifications/rfc-requirements.md):
1. **`AMB-01`**: RFC 6570 §3.2.1 vs Appendix A on exploded map key encoding for `;`, `?`, `&` (normative §3.2.1 `U` retained).
2. **`AMB-02`**: RFC 6570 §3.2.1 prose vs Appendix A on `ifemp` for unnamed operators on empty map values (Appendix A `named=true` followed).
3. **`AMB-03`**: Vert.x `UriTemplateTest` inspects `parser.varspec.decoded` and `ExpansionTest` sets `"%2F"`; preserved `Varspec.decoded` while outputting `variable.varname` verbatim per RFC §2.3.
4. **`AMB-04` (Open Difference Remaining in `DifferentialAudit`)**: Vert.x `ExpandOptions.setAllowVariableMiss(false)` throws `NoSuchElementException` only when `variables.get(name) == null` ("missing variable"), whereas an explicitly bound empty `List`/`Map` is skipped (`if (list.isEmpty()) continue;`). `SpecReference` treats empty composites as RFC-undefined and raises `NoSuchElementException` when `allowVariableMiss=false`, accounting for **all 2 remaining buckets** (`ALLOW_MISS_FALSE_EMPTY_COMPOSITE` and `EXPAND_EXCEPTION_MISMATCH`) across all `1,280,434` differential cases.
5. **`AMB-05`**: Unpaired UTF-16 surrogates in templates or values are deterministically rejected with `IllegalArgumentException`.

---

## 5. Before-and-After Verification Results & Coverage Accounting (Separated Metrics)

Machine-readable breakdown per method and requirement is recorded in [`formal/verification-results.json`](../verification-results.json) and [`formal/requirements-traceability.csv`](../requirements-traceability.csv).

| Metric | Baseline (`6d6aee1`) | Post-Fix (`formal-verification-audit`) |
|---|---|---|
| Upstream Maven suite (`mvn test`) | `24/24` passed (incl. buggy `{}` test) | `24/24` passed (`UriTemplateTest:38` updated for `{}`) |
| `DefectRegressionTest` | `0/11` passed (`5` Failures, `6` Errors) | `11/11` passed (`0` failures, `0` errors) |
| `jqwik` Property Tests (`UriTemplatePropertiesTest`) | `0/3` properties passed | `3/3` passed (`20,050` tries, `0` failures) |
| `Jazzer` Fuzzing (`UriTemplateFuzzTest`, 15s cap) | Crashed in `0.488s` (`NPE` on `DEF-003`) | `988,212` runs in `16s`, `0` failures |
| Differential Audit (`SpecReference` vs Vert.x) | `1,280,434` cases, `14` error categories | `1,280,434` cases, `2` `AMB-04` categories only |
| OpenJML ESC (`Z3 4.16.0`, `--check-feasibility=all`) | Partial runs: `Invalid`/`Timeout`/`Infeasible` | `78/117` `no warnings`, `26` warnings, `1` infeasible (`Object.toStringModeled`), `11` timeouts, `1` solver timeout error |
| OpenJML ESC Cross-Check (`CVC5 1.3.2`, 26 target methods) | `17/17` subset | `26/26` `Valid` (`0` Invalid, `0` Timeout) |
| Proof Mutation Suite (`OpenJML` + `Dafny`) | `7/7` mutants rejected | `7/7` mutants rejected |
| Lean 4 (`UriTemplateSpec.lean`) | `0` errors, `0` `sorry` | `0` errors, `0` `sorry` |
| Dafny (`UriTemplateModel.dfy`) | `11` verified, `0` errors | `11` verified, `0` errors |
| JBMC (`JbmcHarness`, `--unwind 10`) | `5/5` clinit-free OK; `DEF-001`/`003` failed | `5/5` clinit-free OK (`0` assertion failures) |
| TLA+/TLC (`UriTemplateConcurrency`) | Counterexample on `AstAlwaysFullyVisible` | Safe config: `169` states, `48` distinct, `0` errors |
| jcstress (`0.16`, `-m sanity`) | `42/42` passed | `42/42` passed (`0` failed) |
| JaCoCo Instruction / Branch (`io.vertx.uritemplate.*`) | `89.84%` (`2043/2274`) / `73.80%` (`307/416`) | `89.97%` (`2423/2693`) / `78.35%` (`409/522`) |
| PIT Mutation Score (`Line Cov` / `Killed`) | `77%` (`289/373`) / `65%` (`270/416`) | `88%` (`426/485`) / `76%` (`388/510`), `86%` strength |
| Complexity (`K=8000` `%FF` chain in `parsePctEncoded`) | Quadratic allocation (`Arrays.copyOf` loop) | Linear (`0.39 ms`) |

**RFC Requirement Status Counts (36 Requirements):**
- `PROVEN`: `1` (`REQ-GRAM-05`)
- `BOUNDED_VERIFIED`: `4` (`REQ-GRAM-03`, `REQ-GRAM-07`, `REQ-GRAM-10`, `REQ-EXT-01`)
- `MODEL_ONLY_VERIFIED`: `7` (`REQ-GRAM-01`, `REQ-GRAM-04`, `REQ-ENC-02`, `REQ-EXP-01`, `REQ-EXP-10`, `REQ-CON-01`, `REQ-TERM-01`)
- `TESTED_ONLY`: `24` (backed by `1,280,434` differential tests + `988k` fuzzing + `20k` PBT + `11` regression tests)

---

## 6. Trusted Computing Base (TCB), Unverified Behaviors & Remaining Limitations

Disclosed in full in [`formal/trusted-computing-base.md`](../trusted-computing-base.md) and [`formal/assumptions.md`](../assumptions.md):

1. **Verifiers & Compilers:** OpenJML `21.0.30`, Z3 `4.16.0`, CVC5 `1.3.2`, JBMC `6.11.0`, Lean `4.36.0`, Dafny `4.11.0`, TLC `1.8.0`, javac, and JVM (`temurin-25`).
2. **External Library Contracts:** Hand-authored `.jml` contracts for `java.nio.ByteBuffer`, `CharBuffer`, `Charset*`, `ThreadLocal`, `io.netty.util.collection.CharObjectMap` / `CharObjectHashMap`, and `io.vertx.core.json.JsonObject` / `JsonArray` are trusted, not deduced from JDK/Netty/Vert.x sources.
3. **Unproven Java Method Bodies in OpenJML ESC:** Without inline `@loop_invariant` annotations inside production `.java` source files, OpenJML ESC timed out or flagged loop-frame/assignment warnings on complex multi-loop methods (`Parser.parseURITemplate`, `parseLiterals`, `parseExpression`, `parseVariableList`, `parseVarname`, `parsePctEncoded`, `parseMaxLength`, `Operator.expand`, `Operator.format`, `encodeString`, `truncateCodePoints`, `VariablesImpl.addAll`).
4. **JBMC Netty Class-Initializer Limitation:** JBMC could not symbolically analyze `UriTemplate.of` or `Parser.parseExpression` due to `UriTemplateImpl.<clinit>` constructing Netty's `CharObjectHashMap` (`Math` / array size nondeterminism in JBMC's JDK model); thus full-parser JBMC coverage beyond `JbmcHarness` remains `UNSUPPORTED`.
5. **Runtime Environment & Caller Assumptions:** Out-of-memory errors (`OOM` on adversarial output expansion amplification), `Thread` scheduling fairness, and external mutation of mutable `List`/`Map` collections passed to `Variables.set(...)` *by the caller concurrently with expansion* remain outside implementation control.

---

## 7. CI Integration & Recommended Usage

- Proposed CI gate workflow: [`.github/workflows/formal-verification.yml`](../../.github/workflows/formal-verification.yml). Note that GitHub repository branch protection rules have **not** been configured in this audit; maintainers must enable required status checks manually per [`formal/README.md`](../README.md).
- Preserved artifacts: raw logs in [`formal/logs/`](../logs/), Jazzer baseline crash witness in [`formal/fuzzing/`](../fuzzing/), baseline and post-fix complexity & coverage reports in [`formal/reports/`](../reports/), and standalone proof scripts in [`formal/scripts/`](../scripts/).
