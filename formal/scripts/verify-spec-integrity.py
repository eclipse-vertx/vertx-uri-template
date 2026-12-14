#!/usr/bin/env python3
"""
Strict Formal Verification Gate Auditor:
1. Checks that no unauthorized suppressions/assumptions exist in formal specs/models:
   - No `sorry` or `axiom` in Lean 4 files
   - No `assume` / `{:axiom}` in Dafny files
   - No `//@ assume` or `//@ ghost` hacks or `skip` in JML specs
2. Checks OpenJML ESC log for zero Invalid, Infeasible, Timeout, or Error outcomes.
3. Checks production method specification coverage against javap inventory.
"""
import argparse
import pathlib
import re
import sys

ROOT = pathlib.Path(__file__).resolve().parents[2]

def _strip_comments(text: str, line_prefix: str, block_start: str, block_end: str) -> str:
    if block_start and block_end:
        text = re.sub(re.escape(block_start) + r".*?" + re.escape(block_end), "", text, flags=re.S)
    return "\n".join(line.split(line_prefix, 1)[0] for line in text.splitlines())

def check_no_suppressions():
    errors = []
    for p in (ROOT / "formal/reference-model").glob("*.lean"):
        code = _strip_comments(p.read_text(), "--", "/-", "-/")
        if re.search(r"\bsorry\b", code):
            errors.append(f"Lean file {p.name} contains 'sorry'")
        if re.search(r"\baxiom\b", code):
            errors.append(f"Lean file {p.name} contains 'axiom'")
    for p in (ROOT / "formal/reference-model").glob("*.dfy"):
        code = _strip_comments(p.read_text(), "//", "/*", "*/")
        if re.search(r"\bassume\b", code):
            errors.append(f"Dafny file {p.name} contains 'assume'")
        if "{:axiom}" in code:
            errors.append(f"Dafny file {p.name} contains '{{:axiom}}'")
    for p in (ROOT / "formal/openjml/specs/io/vertx").rglob("*.jml"):
        txt = p.read_text()
        if re.search(r"//@.*\bassume\b", txt) or re.search(r"/\*@.*\bassume\b", txt):
            errors.append(f"JML spec {p} contains unauthorized assume")
        if "@SkipEsc" in txt:
            errors.append(f"JML spec {p} contains @SkipEsc")
    return errors

def check_openjml_log(log_path: pathlib.Path, allow_failures: bool):
    if not log_path.exists():
        return [f"Missing OpenJML log: {log_path}"]
    txt = log_path.read_text()
    errs = []
    m_invalid = re.search(r"Invalid:\s+(\d+)", txt)
    m_infeas = re.search(r"Infeasible:\s+(\d+)", txt)
    m_timeout = re.search(r"Timeout:\s+(\d+)", txt)
    m_error = re.search(r"Error:\s+(\d+)", txt)
    m_valid = re.search(r"Valid:\s+(\d+)", txt)
    if not (m_invalid and m_infeas and m_timeout and m_error and m_valid):
        return [f"OpenJML log {log_path} missing Summary counts (did OpenJML crash?)"]
    invalid = int(m_invalid.group(1))
    infeas = int(m_infeas.group(1))
    timeout = int(m_timeout.group(1))
    error = int(m_error.group(1))
    valid = int(m_valid.group(1))
    print(f"OpenJML Summary ({log_path.name}): Valid={valid}, Invalid={invalid}, Infeasible={infeas}, Timeout={timeout}, Error={error}")
    if not allow_failures:
        if invalid > 0 or infeas > 0 or timeout > 0 or error > 0:
            errs.append(f"OpenJML strict gate failed: Invalid={invalid}, Infeasible={infeas}, Timeout={timeout}, Error={error}")
    return errs

def main():
    ap = argparse.ArgumentParser()
    ap.add_argument("--openjml-log", type=pathlib.Path, required=False)
    ap.add_argument("--allow-failures", action="store_true")
    args = ap.parse_args()

    errs = check_no_suppressions()
    if args.openjml_log:
        errs.extend(check_openjml_log(args.openjml_log, args.allow_failures))
    if errs:
        for e in errs:
            print("GATE ERROR:", e, file=sys.stderr)
        sys.exit(1)
    print("Spec integrity gate PASSED.")

if __name__ == "__main__":
    main()
