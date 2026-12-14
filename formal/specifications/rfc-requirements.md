# Normative Specification & Requirements Catalog

**Baseline Commit:** `6d6aee13e287777b62d62462bda90ae5df62ebe5`
**Authoritative Standards:**
- RFC 6570 — URI Template (March 2012)
- RFC 6570 Verified Erratum ID 6937 (May 2022, Technical)
- RFC 3986 — URI: Generic Syntax (January 2005)
- RFC 3987 — Internationalized Resource Identifiers (IRIs) (January 2005)
- RFC 3629 — UTF-8, a transformation format of ISO 10646 (November 2003)
- Java Language Specification (Java SE 11/25), UTF-16 `String`/`Character` semantics, `StandardCharsets.UTF_8`, JMM §17.5
- Vert.x Public API Contracts (`UriTemplate`, `Variables`, `ExpandOptions`)

---

## 1. Grammar & Parsing Requirements (RFC 6570 §2)

- **REQ-GRAM-01** (RFC 6570 §2): `URI-Template = *( literals / expression )`. Empty string `""` is valid. Complete input MUST be consumed.
- **REQ-GRAM-02** (RFC 6570 §2.1, Erratum 6937): `literals = %x21 / %x23-24 / %x26-3B / %x3D / %x3F-5B / %x5D / %x5F / %x61-7A / %x7E / ucschar / iprivate / pct-encoded`.
  - Pre-erratum RFC 6570 excluded `%x27` (`'`); Verified Erratum 6937 adds `%x27` (`%x26-3B`).
  - Note: Both BMP (`U+00A0..U+D7FF`, `U+E000..U+F8FF`, `U+F900..U+FDCF`, `U+FDF0..U+FFEF`) and supplementary (`U+10000..U+EFFFD`, `U+F0000..U+FFFFD`, `U+100000..U+10FFFD`) `ucschar`/`iprivate` code points are valid literals.
  - Excluded characters outside expressions: CTL (`0x00-0x1F`, `0x7F`), SP (`0x20`), `"` (`0x22`), `%` (unless valid `pct-encoded`), `<`, `>`, `\`, `^`, `` ` ``, `{`, `|`, `}`, surrogates (`U+D800..U+DFFF`), non-`ucschar`/`iprivate` non-ASCII (e.g. `U+0080..U+009F`, `U+FDD0..U+FDEF`, `U+FFFE..U+FFFF`, `U+Exxxx` outside ranges).
- **REQ-GRAM-03** (RFC 6570 §1.5): `pct-encoded = "%" HEXDIG HEXDIG`, where `HEXDIG = DIGIT / "A".."F" / "a".."f"` (case-insensitive).
- **REQ-GRAM-04** (RFC 6570 §2.2): `expression = "{" [ operator ] variable-list "}"`. Expressions CANNOT be empty (`{}` or `{+}`) and CANNOT be nested (`{{a}}`, `{a{b}}`). Unclosed `{` or unmatched `}` is invalid.
- **REQ-GRAM-05** (RFC 6570 §2.2): `operator = op-level2 / op-level3 / op-reserve` where `op-level2 = "+" / "#"`, `op-level3 = "." / "/" / ";" / "?" / "&"`, `op-reserve = "=" / "," / "!" / "@" / "|"`.
- **REQ-GRAM-06** (RFC 6570 §2.2 & §3, Vert.x contract): Reserved future operators (`=`, `,`, `!`, `@`, `|`) MUST NOT be accepted as valid supported templates (Vert.x `UriTemplate.of` rejects them with `IllegalArgumentException`).
- **REQ-GRAM-07** (RFC 6570 §2.3): `variable-list = varspec *( "," varspec )`. Must have at least one `varspec`. Trailing comma `{a,}`, leading comma `{,a}`, or consecutive commas `{a,,b}` are invalid.
- **REQ-GRAM-08** (RFC 6570 §2.3): `varspec = varname [ modifier-level4 ]`.
- **REQ-GRAM-09** (RFC 6570 §2.3): `varname = varchar *( ["."] varchar )`, `varchar = ALPHA / DIGIT / "_" / pct-encoded`. Empty varname, leading dot `{.a}` (parsed as `.` operator + `a`, wait: `{a..b}` or `{a.}` or `{+.a}`), trailing dot `{a.}`, and consecutive dots `{a..b}` are invalid.
- **REQ-GRAM-10** (RFC 6570 §2.4): `modifier-level4 = prefix / explode`, `prefix = ":" max-length`, `max-length = %x31-39 0*3DIGIT` (`1..9999`), `explode = "*"`. Combined modifiers like `:3*` or `*:3`, `:0`, `:01`, `:10000`, `:` without digits are invalid.
- **REQ-GRAM-11** (Vert.x `UriTemplate.of` contract): Invalid template strings MUST be rejected by `UriTemplate.of(String)` at parse time with `IllegalArgumentException` (not deferred to expansion time as NPE).

## 2. Unicode, Surrogates & Percent-Encoding (RFC 6570 §1.6, §2.1, §3.1, §3.2.1; RFC 3629; Java UTF-16)

- **REQ-ENC-01** (RFC 6570 §3.1): Literal characters in `unreserved / reserved / pct-encoded` are copied directly; other valid literal characters (`ucschar` / `iprivate`) are UTF-8 encoded and percent-encoded with uppercase hex (`%XX`, per RFC 3986 §2.1 SHOULD uppercase).
- **REQ-ENC-02** (RFC 6570 §2.3): `pct-encoded` triplets in `varname` are an essential part of the variable name and MUST NOT be decoded/normalized during processing. `{?%61}` and `{?a}` are distinct variables; `{?%61}` expands key as `%61`, `{?%2f}` expands key as `%2f`.
- **REQ-ENC-03** (RFC 6570 §3.2.1): For operators `+` and `#` (`allow = U+R`), characters in `unreserved / reserved / pct-encoded` are passed through unencoded; all other Unicode code points are UTF-8 encoded and percent-encoded. A lone `%` not followed by 2 HEXDIG is encoded as `%25`.
- **REQ-ENC-04** (RFC 6570 §3.2.1): For all other operators (`NUL`, `.`, `/`, `;`, `?`, `&`), `allow = U`, only `unreserved` characters (`ALPHA / DIGIT / "-" / "." / "_" / "~"`) pass through unencoded; reserved characters, `%` (even in `%2F`), and non-ASCII code points MUST be UTF-8 + percent-encoded.
- **REQ-ENC-05** (RFC 6570 §2.4.1 & §3.2.1): Prefix length `:N` counts **Unicode code points**, NOT UTF-16 `char` code units, and MUST NOT split surrogate pairs or multi-octet characters.
- **REQ-ENC-06** (Java UTF-16 / RFC 3629): Supplementary Unicode characters (`U+10000..U+10FFFF`, valid UTF-16 surrogate pairs) MUST be encoded as 4-byte UTF-8 percent-encoded triplets without truncation or corruption.
- **REQ-ENC-07** (Java String / Malformed UTF-16): Unpaired UTF-16 surrogates (`U+D800..U+DFFF` not forming a valid surrogate pair) are invalid Unicode scalar values (RFC 3629 §4). API behavior MUST be deterministic and safe — MUST NOT throw `StringIndexOutOfBoundsException`, MUST NOT silently drop adjacent valid characters, and MUST NOT corrupt `ThreadLocal` `PctEncoder` state.

## 3. Expansion Semantics (RFC 6570 §3.2.1 – §3.2.9 & Vert.x Extensions)

- **REQ-EXP-01** (RFC 6570 §3.2.1): Undefined variables (`null`, missing key, empty list `[]`, empty map `{}`, or map whose entries all have `null`/undefined values) are ignored. If all variables in an expression are undefined, the expression expands to `""` (omitting prefix/delimiter).
- **REQ-EXP-02** (RFC 6570 §2.3 & §3.2.1): Empty string `""` is a DEFINED value, not undefined.
- **REQ-EXP-03** (RFC 6570 §2.3 & §3.2.1): List with `null` entries: `null` entries are undefined and skipped; list with all `null` entries is undefined. Map with `null` values: entries with `null` values are undefined and skipped; map with all `null` values is undefined.
- **REQ-EXP-04** (RFC 6570 §2.4.1): Prefix modifier on composite values (non-empty `List` or `Map`): not applicable (rejected with `IllegalArgumentException`).
- **REQ-EXP-05** (RFC 6570 §3.2.2): Simple string (`NUL`): `first=""`, `sep=","`, `named=false`, `ifemp=""`, `allow=U`.
- **REQ-EXP-06** (RFC 6570 §3.2.3): Reserved (`+`): `first=""`, `sep=","`, `named=false`, `ifemp=""`, `allow=U+R`.
- **REQ-EXP-07** (RFC 6570 §3.2.4): Fragment (`#`): `first="#"`, `sep=","`, `named=false`, `ifemp=""`, `allow=U+R`.
- **REQ-EXP-08** (RFC 6570 §3.2.5): Label (`.`): `first="."`, `sep="."`, `named=false`, `ifemp=""`, `allow=U`.
- **REQ-EXP-09** (RFC 6570 §3.2.6): Path segment (`/`): `first="/"`, `sep="/"`, `named=false`, `ifemp=""`, `allow=U`.
- **REQ-EXP-10** (RFC 6570 §3.2.7): Path-style (`;`): `first=";"`, `sep=";"`, `named=true`, `ifemp=""`, `allow=U`. When value is empty (scalar, list item in `*`, OR map entry in `*`), `=` MUST be omitted (`;name`).
- **REQ-EXP-11** (RFC 6570 §3.2.8): Form-style query (`?`): `first="?"`, `sep="&"`, `named=true`, `ifemp="="`, `allow=U`. When value is empty, `=` IS appended (`?name=`).
- **REQ-EXP-12** (RFC 6570 §3.2.9): Query continuation (`&`): `first="&"`, `sep="&"`, `named=true`, `ifemp="="`, `allow=U`.
- **REQ-EXP-13** (RFC 6570 §3.2.1): Unexploded list `[a, b]` joins with `,`. Exploded list `[a, b]*` with `named=false` joins with `sep`; with `named=true` expands each element as `(varname, elem)` joined by `sep`.
- **REQ-EXP-14** (RFC 6570 §3.2.1): Unexploded map `{k1:v1, k2:v2}` joins `enc(k1),enc(v1),enc(k2),enc(v2)` (with `varname=` prefix if `named=true`). Exploded map `{k1:v1, k2:v2}*` joins `enc(k1)=enc(v1)` (or `enc(k1)` if `v1=""` and `named=true` and `ifemp=""`) separated by `sep`.
- **REQ-EXT-01** (Vert.x `ExpandOptions.allowVariableMiss`): When `allowVariableMiss == true` (default), undefined/missing variables follow REQ-EXP-01. When `allowVariableMiss == false`, missing/undefined variable triggers `NoSuchElementException`.

## 4. Documented Specification Ambiguities

- **AMB-01 (RFC 6570 §3.2.1 vs Appendix A — Exploded Map Key Encoding for `;`, `?`, `&`)**:
  Section 3.2.1 line 1114 states *"Both name and value strings are encoded in the same way as simple string values"* (meaning `allow = U` for `;`, `?`, `&`, and `allow = U+R` for `+`, `#`). Appendix A line 1810 states for `named = true` (`;`, `?`, `&`): *"append the name to the result string using the same encoding process as for literals"* (`U+R+pct`). Normative Section 3.2.1 takes precedence over non-normative Appendix A (`U` for `;`/`?`/`&`, `U+R` for `+`/`#`), and both interpretations are documented.
- **AMB-02 (RFC 6570 §3.2.1 vs Appendix A — Empty Values in Exploded Maps for `NUL`, `+`, `#`, `.`, `/`)**:
  Section 3.2.1 line 1112 states *"if the value is the empty string and the expression type does not indicate form-style parameters (i.e., not a '?' or '&' type), simply 'name'"* — which literally read would omit `=` even for `{keys*}`, `{+keys*}`, `{#keys*}`, `{.keys*}`, `{/keys*}`, whereas Appendix A line 1826 (`named = false`) always appends `"name=value"`, and `ifemp = ""` only triggers when `named = true` (`;`).
- **AMB-03 (RFC 6570 §2.3 vs Vert.x `ExpansionTest` — Pct-encoded `varname` in `Variables` and output)**:
  RFC 6570 §2.3 specifies pct-encoded triplets in `varname` are NOT decoded (`%2F` != `/`, `%61` != `a`). Vert.x `ExpansionTest` tests `variables.set("%2F", "/")` and expects `?%2F=%2F`, while `UriTemplateImpl.Parser` decodes `varname` into `decoded` and re-encodes it (which breaks `%61`, `%2f`, supplementary UTF-8 `%F0%9F%8C%89`, and unexploded maps `{?%2F_map}`).
- **AMB-04 (Vert.x `ExpandOptions.allowVariableMiss = false` on empty lists/maps)**:
  `ExpandOptions` documents `NoSuchElementException` *"when a referenced variable is missing"*. Whether an empty `List`/`Map` (which RFC 6570 §2.3 considers "undefined") triggers `NoSuchElementException` under `allowVariableMiss = false` is unspecified in Vert.x Javadoc (currently Vert.x throws only when `variables.get(name) == null`, not for empty list/map).
- **AMB-05 (Java UTF-16 Unpaired Surrogates in templates and variable values)**:
  RFC 6570 operates on Unicode scalar values / code points; Java `String` can hold unpaired UTF-16 surrogates (`0xD800..0xDFFF`). RFC 6570 does not prescribe behavior for invalid UTF-16 strings; Vert.x must at minimum fail cleanly or handle deterministically without out-of-bounds crashes or silent corruption of adjacent characters.

## 5. Safety, Concurrency, and Complexity Requirements

- **REQ-SAF-01**: Zero unintended runtime exceptions (`NullPointerException`, `IndexOutOfBoundsException`, `ClassCastException`, `BufferOverflowException`, `BufferUnderflowException`) on valid/document-covered inputs.
- **REQ-CON-01** (Vert.x `UriTemplate` Javadoc): A constructed `UriTemplate` is immutable and thread-safe; concurrent `expandToString` calls from multiple threads MUST NOT corrupt AST state, `ThreadLocal` `PctEncoder` state, or output, and safe publication under JMM §17.5 MUST hold.
- **REQ-TERM-01**: Every parsing and expansion loop terminates on all finite inputs; no O(n^2) allocation traps (e.g. repeated `Arrays.copyOf` in `parsePctEncoded`).
