#!/usr/bin/env bash
set -euo pipefail

ROOT_DIR="$(cd "$(dirname "$0")/../.." && pwd)"
OPENJML="/Users/sam/.vertx-formal-tools/openjml/openjml"
Z3="/Users/sam/.vertx-formal-tools/openjml/Solvers-macos-arm64/z3-4.16.0"
CP="$(cat "$ROOT_DIR/formal/logs/compile-classpath.txt" | tr -d '\n')"
OUT_LOG="$ROOT_DIR/formal/logs/proof-mutations.log"
: > "$OUT_LOG"

TMP=$(mktemp -d)
trap 'rm -rf "$TMP"' EXIT

run_mut_openjml() {
  local name="$1"
  local method="$2"
  local expected_result="$3" # FAIL or PASS
  local dir="$TMP/$name"
  mkdir -p "$dir/src" "$dir/specs"
  cp -R "$ROOT_DIR/src/main/java/"* "$dir/src/"
  cp -R "$ROOT_DIR/src/main/generated/"* "$dir/src/"
  cp -R "$ROOT_DIR/formal/openjml/specs/"* "$dir/specs/"

  python3 - "$dir" "$name" <<'PY'
import sys, pathlib
d = pathlib.Path(sys.argv[1])
name = sys.argv[2]
ut = d / "src/io/vertx/uritemplate/impl/UriTemplateImpl.java"
eo = d / "src/io/vertx/uritemplate/ExpandOptions.java"
jml = d / "specs/io/vertx/uritemplate/impl/UriTemplateImpl.jml"

if name == "mut_maxlength_off_by_one":
    s = ut.read_text()
    assert "for (int i = 0;i < 3;i++)" in s
    ut.write_text(s.replace("for (int i = 0;i < 3;i++)", "for (int i = 0;i < 4;i++)"))
elif name == "mut_isdigit_off_by_one":
    s = ut.read_text()
    assert "('0' <= ch && ch <= '9')" in s
    ut.write_text(s.replace("('0' <= ch && ch <= '9')", "('0' <= ch && ch <= '8')"))
elif name == "mut_path_style_always_eq":
    s = ut.read_text()
    assert "if (!entry && value.isEmpty())" in s
    ut.write_text(s.replace("if (!entry && value.isEmpty()) {", "if (false) {"))
elif name == "mut_expand_options_wrong_setter":
    s = eo.read_text()
    assert "this.allowVariableMiss = allowVariableMiss;" in s
    eo.write_text(s.replace("this.allowVariableMiss = allowVariableMiss;", "this.allowVariableMiss = !allowVariableMiss;"))
elif name == "mut_spec_contradictory_reachability":
    s = jml.read_text()
    assert "//@   ensures \\result <==> ('0' <= ch && ch <= '9');" in s
    jml.write_text(s.replace(
        "//@   ensures \\result <==> ('0' <= ch && ch <= '9');",
        "//@   requires false;\n    //@   ensures \\result <==> false;"
    ))
elif name == "mut_spec_false_postcondition":
    s = jml.read_text()
    assert "//@   ensures \\result <==> ('0' <= ch && ch <= '9');" in s
    jml.write_text(s.replace(
        "//@   ensures \\result <==> ('0' <= ch && ch <= '9');",
        "//@   ensures \\result == false;"
    ))
PY

  set +e
  "$OPENJML" --esc --check-feasibility=all --prover=z3_4_16 --exec="$Z3" \
    -cp "$CP:$dir/src" --specs-path "$dir/specs" --timeout=10 \
    --method="$method" --progress \
    "$dir/src/io/vertx/uritemplate/ExpandOptions.java" \
    "$dir/src/io/vertx/uritemplate/ExpandOptionsConverter.java" \
    "$dir/src/io/vertx/uritemplate/UriTemplate.java" \
    "$dir/src/io/vertx/uritemplate/Variables.java" \
    "$dir/src/io/vertx/uritemplate/impl/VariablesImpl.java" \
    "$dir/src/io/vertx/uritemplate/impl/UriTemplateImpl.java" > "$dir/out.log" 2>&1
  local rc=$?
  set -e
  echo "=== MUTANT: $name (expected=$expected_result, exit=$rc) ===" | tee -a "$OUT_LOG"
  grep -E "Summary:|Valid:|Invalid:|Infeasible:|verify:" "$dir/out.log" | head -n 15 | tee -a "$OUT_LOG"
}

run_mut_openjml "mut_maxlength_off_by_one" ".*parseMaxLength.*" "FAIL"
run_mut_openjml "mut_isdigit_off_by_one" ".*isDIGIT.*" "FAIL"
run_mut_openjml "mut_path_style_always_eq" ".*PathStyleParameterExpansion\.join.*" "FAIL"
run_mut_openjml "mut_expand_options_wrong_setter" ".*setAllowVariableMiss.*" "FAIL"
run_mut_openjml "mut_spec_contradictory_reachability" ".*isDIGIT.*" "INFEASIBLE_OR_FAIL"
run_mut_openjml "mut_spec_false_postcondition" ".*isDIGIT.*" "FAIL"

# Also mutate Dafny model (off-by-one loop bound i < 4 instead of i < 3)
cp "$ROOT_DIR/formal/reference-model/UriTemplateModel.dfy" "$TMP/mut.dfy"
python3 - "$TMP/mut.dfy" <<'PY'
import sys, pathlib
p = pathlib.Path(sys.argv[1])
s = p.read_text()
assert "while i < 3 && pos < |s| && IsDigit(s[pos])" in s
p.write_text(s.replace("while i < 3 && pos < |s| && IsDigit(s[pos])", "while i < 4 && pos < |s| && IsDigit(s[pos])"))
PY
set +e
dafny verify "$TMP/mut.dfy" > "$TMP/dafny-mut.log" 2>&1
drc=$?
set -e
echo "=== DAFNY MUTANT: mut_dafny_maxlength_off_by_one (expected=FAIL, exit=$drc) ===" | tee -a "$OUT_LOG"
tail -n 10 "$TMP/dafny-mut.log" | tee -a "$OUT_LOG"
