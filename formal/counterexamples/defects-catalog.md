# Formal Verification Counterexamples & Defect Catalog

**Audited Repository:** `https://github.com/eclipse-vertx/vertx-uri-template`  
**Baseline Commit SHA:** `6d6aee13e287777b62d62462bda90ae5df62ebe5`  
**Audit Branch:** `formal-verification-audit`  

---

## Summary Table

| Bug | Severity | Violated Requirement / Standard | Minimal Reproducible Counterexample |
|---|---|---|---|
| **DEF-001** | High | `REQ-GRAM-02`, `REQ-ENC-01` (RFC 6570 §2.1 `ucschar` / `iprivate`; `index.adoc:111`) | `UriTemplate.of("€")` (or `"\uE000"`): Expected `"%E2%82%AC"` -> Actual `IllegalArgumentException` |
| **DEF-002** | Medium | `REQ-GRAM-02` (RFC 6570 §2.1 Verified Erratum ID 6937 `%x26-3B`) | `UriTemplate.of("'")` (or `"a'b"`): Expected `"'"` -> Actual `IllegalArgumentException` |
| **DEF-003** | Critical | `REQ-GRAM-04`, `REQ-GRAM-07`, `REQ-GRAM-11`, `REQ-SAF-01` (RFC 6570 §2.2, §2.3) | `UriTemplate.of("{}").expandToString(vars)` (or `{+}`, `{?}`): Expected `IllegalArgumentException` at parse time -> Actual accepted, then `NullPointerException` at `UriTemplateImpl.java:208` |
| **DEF-004** | Critical | `REQ-ENC-05`, `REQ-ENC-06`, `REQ-SAF-01` (RFC 6570 §2.4.1, §3.2.1) | `UriTemplate.of("{s:1}").expandToString(vars.set("s", "\uD83C\uDF09abc"))`: Expected `"%F0%9F%8C%89"` -> Actual `StringIndexOutOfBoundsException` (and `{s:2}` truncated after 1 code point) |
| **DEF-005** | High | `REQ-ENC-07`, `REQ-SAF-01` (RFC 3629 §4, Java UTF-16) | `"\uD83C"` -> `StringIndexOutOfBoundsException`; `"\uD83Ca"` -> Expected `IllegalArgumentException`, Actual `""` (silently drops `'a'`) |
| **DEF-006** | High | `REQ-GRAM-03`, `REQ-GRAM-08`, `REQ-GRAM-09`, `REQ-ENC-02`, `REQ-ENC-06` (RFC 6570 §2.3, §3.2.7–§3.2.9) | `"{?%E2%82%AC,%F0%9F%8C%89}"` -> `"?%E2%82%AC=euro&%E2%82%AC=bridge"` (stale `pctEncoded` leak); `"{?%F0%9F%8C%89}"` -> `"?%00=v"`; `"{?%61}"` -> `"?a=v"`; `"{?%2f}"` -> `"?%2F=v"` |
| **DEF-007** | Medium | `REQ-ENC-02`, `REQ-EXP-14` (RFC 6570 §2.3, §3.2.7–§3.2.9) | `UriTemplate.of("{?%2F_map}").expandToString(vars.set("%2F_map", Map.of("k", "v")))`: Expected `"?%2F_map=k,v"` -> Actual `"?%252F_map=k,v"` |
| **DEF-008** | Medium | `REQ-EXP-10`, `REQ-EXP-14` (RFC 6570 §3.2.7, Appendix A) | `UriTemplate.of("{;m*}").expandToString(vars.set("m", Map.of("k1", "")))`: Expected `";k1"` -> Actual `";k1="` |
| **DEF-009** | Medium | `REQ-ENC-03`, `REQ-EXP-06`, `REQ-EXP-07`, `REQ-EXP-14` (RFC 6570 §3.2.1) | `UriTemplate.of("{+m*}").expandToString(vars.set("m", Map.of("%20", "%2F")))`: Expected `"%20=%2F"` (and `"#%20=%2F"` for `#`) -> Actual `"%2520=%2F"` |
| **DEF-010** | High | `REQ-EXP-03`, `REQ-EXP-13`, `REQ-EXP-14`, `REQ-SAF-01` (RFC 6570 §2.3, §3.2.1; `Variables.addAll`) | `UriTemplate.of("{list}").expandToString(vars.set("list", Arrays.asList("a", null)))`: Expected `"a"` (and `""` for all-`null`) -> Actual `NullPointerException` |
| **DEF-011** | Low / Medium | `REQ-CON-01` (JMM §17.5 Final Field Semantics, Javadoc immutability) | Plain-field unsynchronized publication of constructed `UriTemplateImpl`: **TLC** trace `readerObserved = {0}` (post-constructor list mutation weakens safe publication) |
| **DEF-012** | Low | `REQ-GRAM-11`, `REQ-TERM-01` (Vert.x `UriTemplate.of` contract, linear resource bound) | `UriTemplate.of(null)`: Expected `IllegalArgumentException` -> Actual `NullPointerException`; `parsePctEncoded` on `K` `%FF` triplets executes `O(K^2)` `Arrays.copyOf` allocations |

---

## DEF-001: BMP `ucschar` and `iprivate` Literal Characters Rejected
- **Severity:** HIGH (Conformance / Functional)
- **Location:** `src/main/java/io/vertx/uritemplate/impl/UriTemplateImpl.java`, `Parser.parseLiterals` (lines 463–503)
- **Violated Standard:** RFC 6570 §2.1 (`literals = ... / ucschar / iprivate / pct-encoded`); also contradicts `src/main/asciidoc/index.adoc:111` (`UriTemplate.of("http://server.com/currency/€")`)
- **Failed Property:** `REQ-GRAM-02`, `REQ-ENC-01`
- **Minimal Input:** `"\u20AC"` (`"€"`) or `"\uE000"`
- **Expected Behavior:** Accepted as literal, UTF-8 percent-encoded to `"%E2%82%AC"` / `"%EE%80%80"`
- **Actual Behavior:** Throws `IllegalArgumentException`
- **Verification Witnesses:** DifferentialAudit (146,776 cases), Lean 4 (`parseTemplate_accepts_euro`), JBMC (`checkBmpLiteralEuro` -> `VERIFICATION FAILED`), jqwik, `DefectRegressionTest.def001_bmpUcscharAndIprivateLiterals`
- **Root Cause:** `parseLiterals` checks ASCII ranges and `Character.isSurrogate(ch)`, completely omitting non-surrogate BMP code points `0xA0..0xFFEF` (`isUcschar(ch) || isIprivate(ch)`).
- **Proposed Minimal Fix:** Handle `!Character.isSurrogate(ch)` BMP characters satisfying `isUcschar(ch) || isIprivate(ch)` via `pctEncode` and advance `pos += 1`.

## DEF-002: Single Quote (`'`, `0x27`) Rejected in Template Literals
- **Severity:** MEDIUM (Conformance / Erratum)
- **Location:** `src/main/java/io/vertx/uritemplate/impl/UriTemplateImpl.java`, `Parser.parseLiterals` (lines 467–476)
- **Violated Standard:** RFC 6570 §2.1 Verified Technical Erratum ID 6937 (`%x26-3B`)
- **Failed Property:** `REQ-GRAM-02`
- **Minimal Input:** `"'"` (or `"a'b"`)
- **Expected Behavior:** Accepted as literal, expands to `"'"` (`"a'b"`)
- **Actual Behavior:** Throws `IllegalArgumentException`
- **Verification Witnesses:** DifferentialAudit (94,887 cases), Lean 4 (`parseTemplate_accepts_erratum6937`), `DefectRegressionTest.def002_erratum6937SingleQuoteLiteral`
- **Root Cause:** Pre-erratum ABNF check `ch == 0x26 || (0x28 <= ch && ch <= 0x3B)` excludes `0x27`.
- **Proposed Minimal Fix:** Include `0x27` (`0x26 <= ch && ch <= 0x3B`) in `parseLiterals` (note: `CharSet.LITERALS` already accepts `0x27` via `isSubDelims`).

## DEF-003: Empty Expressions (`{}`, `{+}`, `{#}`, `{.}`, `{/}`, `{;}`, `{?}`, `{&}`) Accepted and Crash with NPE on Expansion
- **Severity:** CRITICAL (Parser Soundness & Safety)
- **Location:** `src/main/java/io/vertx/uritemplate/impl/UriTemplateImpl.java`, `Parser.parseExpression` (lines 350–371) & `Parser.parseVariableList` (lines 521–536)
- **Violated Standard:** RFC 6570 §2.2, §2.3 (`variable-list = varspec *( "," varspec )`), Vert.x `UriTemplate.of` Javadoc
- **Failed Property:** `REQ-GRAM-04`, `REQ-GRAM-07`, `REQ-GRAM-11`, `REQ-SAF-01`
- **Minimal Input:** `"{}"` (and `"{+}"`, `"{#}"`, `"{.}"`, `"{/}"`, `"{;}"`, `"{?}"`, `"{&}"`)
- **Expected Behavior:** `UriTemplate.of("{}")` throws `IllegalArgumentException`
- **Actual Behavior:** `UriTemplate.of("{}")` succeeds, inserting `null` into `Expression.value`, then `expandToString` throws `NullPointerException` at `UriTemplateImpl.java:208`
- **Verification Witnesses:** DifferentialAudit (51,637 cases), Jazzer (`crash-4c1c8e6e67870c8d77a3a8bb16ffff173feee297`), jqwik, JBMC (`checkEmptyExpressionRejected` -> `VERIFICATION FAILED`, `checkVariableListNonEmpty`), Lean 4 (`parseTemplate_rejects_empty_expr`), `DefectRegressionTest.def003_emptyExpressionsRejectedAtParseTime`
- **Root Cause:** `parseVariableList` unconditionally executes `expression.value.add(varspec)` even when `parseVarspec` returned `pos` with `varspec == null`, and `parseExpression` accepts `idx` without verifying `idx > varListStart`.
- **Proposed Minimal Fix:** Only add `varspec` when `idx > pos && varspec != null`; in `parseExpression`, require `idx > varListStart && idx < s.length() && s.charAt(idx) == '}'` before advancing `pos` and adding `expression`.

## DEF-004: Prefix Modifier `:N` Counts UTF-16 Code Units Instead of Unicode Code Points, Splitting Surrogate Pairs and Crashing
- **Severity:** CRITICAL (Conformance & Safety)
- **Location:** `src/main/java/io/vertx/uritemplate/impl/UriTemplateImpl.java`, `Operator.expand` (lines 216–219) & `encodeString` (lines 666–667)
- **Violated Standard:** RFC 6570 §2.4.1 & §3.2.1 (`count each Unicode code point as one character`)
- **Failed Property:** `REQ-ENC-05`, `REQ-ENC-06`, `REQ-SAF-01`
- **Minimal Input:** `UriTemplate.of("{s:1}").expandToString(Variables.variables().set("s", "\uD83C\uDF09abc"))` (and `{s:2}`)
- **Expected Behavior:** `"%F0%9F%8C%89"` for `:1`, `"%F0%9F%8C%89a"` for `:2`
- **Actual Behavior:** `StringIndexOutOfBoundsException: Index 1 out of bounds for length 1` for `:1`; truncated `"%F0%9F%8C%89"` for `:2`
- **Verification Witnesses:** DifferentialAudit, jqwik (`prefixTruncationNeverSplitsSurrogatePair`), OpenJML ESC (`encodeString:666`), `DefectRegressionTest.def004_prefixTruncationByUnicodeCodePoints`
- **Root Cause:** `s.substring(0, variable.maxLength)` slices by UTF-16 `char` count instead of Unicode code points, splitting surrogate pairs and leaving a lone high surrogate for `encodeString`.
- **Proposed Minimal Fix:** Truncate by Unicode code points (iterating code points / surrogate pairs up to `maxLength` code points).

## DEF-005: Unpaired UTF-16 Surrogates Crash with `StringIndexOutOfBoundsException` or Silently Drop Adjacent Valid Characters
- **Severity:** HIGH (Unicode Safety & Silent Data Loss)
- **Location:** `src/main/java/io/vertx/uritemplate/impl/UriTemplateImpl.java`, `encodeString` (lines 666–667) & `PctEncoder.encode` (lines 718–728)
- **Violated Standard:** RFC 3629 §4, Java UTF-16 semantics, Safety (`REQ-SAF-01`, `REQ-ENC-07`)
- **Failed Property:** `REQ-ENC-07`, `REQ-SAF-01`
- **Minimal Input:** `"\uD83C"` (crashes `StringIndexOutOfBoundsException`); `"\uD83Ca"` (returns `""`, silently dropping `'a'`)
- **Expected Behavior:** Deterministic rejection with `IllegalArgumentException` (no `StringIndexOutOfBoundsException`, no silent loss of `'a'`)
- **Actual Behavior:** `StringIndexOutOfBoundsException` on trailing unpaired surrogate; silent drop of `'a'` on `\uD83Ca`
- **Verification Witnesses:** DifferentialAudit (38,520 crashes + 30,875 silent drops), OpenJML ESC (`encodeString:666`), `DefectRegressionTest.def005_unpairedSurrogateDoesNotCrashOrDropAdjacentChars`
- **Root Cause:** `encodeString` checks `Character.isSurrogate(ch)` without checking `Character.isHighSurrogate(ch)` and `i < s.length() && Character.isLowSurrogate(s.charAt(i))`, blindly calling `s.charAt(i++)`; `PctEncoder.encode` ignores `CoderResult.isMalformed()` and silently drops both chars.
- **Proposed Minimal Fix:** Validate proper surrogate pairs in `encodeString` and throw `IllegalArgumentException` on unpaired surrogates.

## DEF-006: `parsePctEncoded` Overflows on 4-Byte UTF-8, Consumes Invalid Sequences, and Leaks Stale `pctEncoded` Across Variables; `varname` Decoded Contrary to RFC
- **Severity:** HIGH (Conformance, Encoding & Parser State Integrity)
- **Location:** `src/main/java/io/vertx/uritemplate/impl/UriTemplateImpl.java`, `Parser.parsePctEncoded` (lines 397–417), `Parser.parseVarchar` (lines 578–582), `Operator.format` (lines 250, 257, 265)
- **Violated Standard:** RFC 6570 §2.3 (`pct-encoded triplets ... are not decoded during processing`), §3.2.7–3.2.9
- **Failed Property:** `REQ-GRAM-03`, `REQ-GRAM-08`, `REQ-GRAM-09`, `REQ-ENC-02`, `REQ-ENC-06`
- **Minimal Input:** `"{?%E2%82%AC,%F0%9F%8C%89}"`, `"{?%F0%9F%8C%89}"`, `"{?%61}"`, `"{?%2f}"`, `"{?%C3%20}"`
- **Expected Behavior:** `"?%E2%82%AC=euro&%F0%9F%8C%89=bridge"`, `"?%F0%9F%8C%89=v"`, `"?%61=v"`, `"?%2f=v"`
- **Actual Behavior:** `"?%E2%82%AC=euro&%E2%82%AC=bridge"` (stale `pctEncoded` leaked from first var!), `"?%00=v"`, `"?a=v"`, `"?%2F=v"`
- **Verification Witnesses:** DifferentialAudit (17,867 cases), `ProbeStalePct`, Lean 4 (`pct_varname_preserved_in_query`), `DefectRegressionTest.def006_pctEncodedVarnamePreservedAndNoStaleLeak`
- **Root Cause:** `parsePctEncoded` allocates `CharBuffer.allocate(1)` (too small for 2-char surrogate pair of 4-byte UTF-8), ignores `OVERFLOW`/`MALFORMED`, leaves stale `pctEncoded` unmodified across calls, and `Operator` outputs `encodeName(variable.decoded)` instead of `variable.varname`.
- **Proposed Minimal Fix:** Fix `parsePctEncoded` (for `Varspec.decoded` backward-compatibility) with a 2-char `CharBuffer` + strict malformed/overflow check and no stale `pctEncoded` reuse; in `Operator.format`, use `variable.varname` directly for named expansions per RFC 6570 §2.3 & §3.2.7–3.2.9; in `parseLiterals`, scan `% HEXDIG HEXDIG` in 1 step.

## DEF-007: Non-Exploded Map with Pct-Encoded `varname` Double-Encodes `varname`
- **Severity:** MEDIUM (Conformance / Encoding)
- **Location:** `src/main/java/io/vertx/uritemplate/impl/UriTemplateImpl.java`, `Operator.format(Varspec, Map)` (line 265)
- **Violated Standard:** RFC 6570 §2.3, §3.2.7, §3.2.8, §3.2.9
- **Failed Property:** `REQ-ENC-02`, `REQ-EXP-14`
- **Minimal Input:** `UriTemplate.of("{?%2F_map}").expandToString(Variables.variables().set("%2F_map", Collections.singletonMap("k", "v")))`
- **Expected Behavior:** `"?%2F_map=k,v"`
- **Actual Behavior:** `"?%252F_map=k,v"`
- **Verification Witnesses:** DifferentialAudit, `ProbeDistinct`, `DefectRegressionTest.def007_nonExplodedMapWithPctEncodedVarnameNotDoubleEncoded`
- **Root Cause:** Line 265 calls `so.encodeName(variable.varname)` which encodes `'%'` to `"%25"`.
- **Proposed Minimal Fix:** Use `variable.varname` verbatim (same as fixed scalar/list named expansion).

## DEF-008: Path-Style Parameter Expansion (`;`) Erroneously Appends `=` on Empty Exploded Map Values
- **Severity:** MEDIUM (Operator Semantics)
- **Location:** `src/main/java/io/vertx/uritemplate/impl/UriTemplateImpl.java`, `PathStyleParameterExpansion.join` (lines 159–164)
- **Violated Standard:** RFC 6570 §3.2.7, §3.2.1, Appendix A
- **Failed Property:** `REQ-EXP-10`, `REQ-EXP-14`
- **Minimal Input:** `UriTemplate.of("{;m*}").expandToString(Variables.variables().set("m", Collections.singletonMap("k1", "")))`
- **Expected Behavior:** `";k1"`
- **Actual Behavior:** `";k1="`
- **Verification Witnesses:** DifferentialAudit, `ProbeDistinct`, Lean 4 (`semi_exploded_empty_map_omits_eq`), `DefectRegressionTest.def008_pathStyleExplodedMapEmptyValueOmitsEquals`
- **Root Cause:** `if (!entry && value.isEmpty())` skips omitting `=` when `entry == true` (exploded map).
- **Proposed Minimal Fix:** Change condition to `if (value.isEmpty()) return name;`.

## DEF-009: Reserved (`+`) and Fragment (`#`) Exploded Map Keys Double-Encode Percent-Encoded Triplets
- **Severity:** MEDIUM (Operator Semantics / Encoding)
- **Location:** `src/main/java/io/vertx/uritemplate/impl/UriTemplateImpl.java`, `ReservedExpansion` (lines 120–129) & `FragmentExpansion` (lines 131–139)
- **Violated Standard:** RFC 6570 §3.2.1 (`Both name and value strings are encoded in the same way as simple string values`)
- **Failed Property:** `REQ-ENC-03`, `REQ-EXP-06`, `REQ-EXP-07`, `REQ-EXP-14`
- **Minimal Input:** `UriTemplate.of("{+m*}").expandToString(Variables.variables().set("m", Collections.singletonMap("%20", "%2F")))`
- **Expected Behavior:** `"%20=%2F"` (and `"#%20=%2F"` for `#`)
- **Actual Behavior:** `"%2520=%2F"` (and `"#%2520=%2F"`)
- **Verification Witnesses:** DifferentialAudit, `ProbeDistinct`, `DefectRegressionTest.def009_reservedAndFragmentExplodedMapKeyAllowsPctEncoded`
- **Root Cause:** `ReservedExpansion` and `FragmentExpansion` override `encodeValue` to pass `allowPctEncoded = true`, but inherit `SOperator.encodeName` which passes `allowPctEncoded = false`.
- **Proposed Minimal Fix:** Override `encodeName` in `ReservedExpansion` and `FragmentExpansion` (or use `encodeValue` for map entry keys).

## DEF-010: `null` List Elements and `null` Map Values Throw `NullPointerException`
- **Severity:** HIGH (Safety & RFC Conformance)
- **Location:** `src/main/java/io/vertx/uritemplate/impl/UriTemplateImpl.java`, `Operator.expand` / `format` (lines 225–238, 253–267)
- **Violated Standard:** RFC 6570 §2.3 & §3.2.1 (`undefined` list/map members ignored; all-undefined composite is undefined); `Variables.addAll(JsonObject)` explicitly conserves `null` values
- **Failed Property:** `REQ-EXP-03`, `REQ-EXP-13`, `REQ-EXP-14`, `REQ-SAF-01`
- **Minimal Input:** `UriTemplate.of("{list}").expandToString(Variables.variables().set("list", Arrays.asList("a", null)))`
- **Expected Behavior:** `"a"` (and `""` when all members are `null`)
- **Actual Behavior:** `NullPointerException`
- **Verification Witnesses:** DifferentialAudit (31,760 cases), OpenJML ESC (`PossiblyNullDeReference` at line 265), `DefectRegressionTest.def010_nullMembersInListAndMapAreUndefined`
- **Root Cause:** No `null` filtering for `List<String>` elements or `Map<String, String>` entry values (`entry.getValue() == null` or `entry.getKey() == null`).
- **Proposed Minimal Fix:** Filter out `null` elements/values before formatting and treat empty filtered collections as undefined.

## DEF-011: Post-Constructor Mutation of AST Lists Weakens JMM §17.5 Safe Publication
- **Severity:** LOW / MEDIUM (Concurrency / Java Memory Model)
- **Location:** `src/main/java/io/vertx/uritemplate/impl/UriTemplateImpl.java`, `UriTemplateImpl` (line 637), `Expression` (line 295), `Parser` (lines 320, 336, 360, 366, 524, 530)
- **Violated Standard:** JMM §17.5 (Final Field Semantics), `UriTemplate` Javadoc ("immutable and thread safe")
- **Failed Property:** `REQ-CON-01`
- **Analysis:** `UriTemplateImpl()` initializes `private final List<Term> terms = new ArrayList<>()`, freezes `terms` on constructor return, and `Parser` mutates `terms` afterward (same for `Expression.value`). If an application publishes a `UriTemplate` via a plain field without synchronization, JMM §17.5 does not guarantee visibility of the elements added post-constructor.
- **Verification Witnesses:** TLA+/TLC (`AstAlwaysFullyVisible` counterexample trace: `readerObserved = {0}`)
- **Proposed Minimal Fix:** Construct `Expression` and `UriTemplateImpl` with `Collections.unmodifiableList(new ArrayList<>(...))` passed into their constructors after parsing completes.

## DEF-012: Quadratic `O(K^2)` Array Copying in `parsePctEncoded` and NPE on `UriTemplate.of(null)`
- **Severity:** LOW (Performance / API Contract)
- **Location:** `src/main/java/io/vertx/uritemplate/impl/UriTemplateImpl.java`, `Parser.parsePctEncoded` (lines 399–417), `Parser.parseURITemplate` (line 319)
- **Violated Standard:** Vert.x `UriTemplate.of` contract (`IllegalArgumentException` on invalid input), `REQ-TERM-01`
- **Failed Property:** `REQ-GRAM-11`, `REQ-TERM-01`
- **Analysis:** `Arrays.copyOf(buffer, buffer.length + 1)` inside the `while` loop allocates and copies `O(K^2)` bytes on consecutive non-UTF-8 `%XX` sequences (and `parseLiterals` doesn't need UTF-8 decoding at all!). Also `UriTemplate.of(null)` throws `NullPointerException` instead of `IllegalArgumentException`.
- **Verification Witnesses:** OpenJML ESC (`ArithmeticOperationRange` at line 402), `ComplexityAudit`, `DefectRegressionTest.def012_nullTemplateRejectedWithIAE`
- **Proposed Minimal Fix:** Replace `Arrays.copyOf` loop in `parsePctEncoded` with bounded 4-byte buffer; scan `% HEXDIG HEXDIG` directly in `parseLiterals`; check `if (s == null) throw new IllegalArgumentException(...)` in `parseURITemplate`.
