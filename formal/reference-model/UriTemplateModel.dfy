// Independent Dafny 4.11.0 Formal Model of RFC 6570 Level 4 Parser & Expansion Invariants
// Verifies loop invariants, termination variants (decreases), cursor monotonicity, and prefix bounds.

module Rfc6570Model {

  predicate IsAlpha(ch: int) {
    (0x41 <= ch <= 0x5A) || (0x61 <= ch <= 0x7A)
  }

  predicate IsDigit(ch: int) {
    0x30 <= ch <= 0x39
  }

  predicate IsHexDig(ch: int) {
    IsDigit(ch) || (0x41 <= ch <= 0x46) || (0x61 <= ch <= 0x66)
  }

  predicate IsUnreserved(ch: int) {
    IsAlpha(ch) || IsDigit(ch) || ch == 0x2D || ch == 0x2E || ch == 0x5F || ch == 0x7E
  }

  predicate IsLiteralChar(ch: int) {
    ch == 0x21 || (0x23 <= ch <= 0x24) || (0x26 <= ch <= 0x3B) ||
    ch == 0x3D || (0x3F <= ch <= 0x5B) || ch == 0x5D || ch == 0x5F ||
    (0x61 <= ch <= 0x7A) || ch == 0x7E ||
    (0xA0 <= ch <= 0xD7FF) || (0xE000 <= ch <= 0xF8FF) ||
    (0xF900 <= ch <= 0xFDCF) || (0xFDF0 <= ch <= 0xFFEF)
  }

  predicate IsOpReserve(ch: int) {
    ch == 0x3D || ch == 0x2C || ch == 0x21 || ch == 0x40 || ch == 0x7C
  }

  predicate IsSupportedOp(ch: int) {
    ch == 0x2B || ch == 0x23 || ch == 0x2E || ch == 0x2F ||
    ch == 0x3B || ch == 0x3F || ch == 0x26
  }

  datatype Modifier = ModNone | ModExplode | ModPrefix(maxLen: nat)

  predicate ValidModifier(m: Modifier) {
    match m
    case ModNone => true
    case ModExplode => true
    case ModPrefix(n) => 1 <= n <= 9999
  }

  datatype Varspec = Varspec(startIdx: nat, endIdx: nat, mod: Modifier)

  datatype Term =
    | LitTerm(startIdx: nat, endIdx: nat)
    | ExprTerm(opChar: int, vars: seq<Varspec>)

  predicate ValidExpr(e: Term) {
    e.ExprTerm? ==>
      |e.vars| >= 1 &&
      !IsOpReserve(e.opChar) &&
      (forall i :: 0 <= i < |e.vars| ==> ValidModifier(e.vars[i].mod) && e.vars[i].startIdx < e.vars[i].endIdx)
  }

  method ParsePctEncoded(s: seq<int>, pos: nat) returns (nextPos: nat, ok: bool)
    requires pos <= |s|
    ensures ok ==> pos + 3 == nextPos && nextPos <= |s|
    ensures !ok ==> nextPos == pos
  {
    if pos + 2 < |s| && s[pos] == 0x25 && IsHexDig(s[pos + 1]) && IsHexDig(s[pos + 2]) {
      return pos + 3, true;
    }
    return pos, false;
  }

  method ParseLiterals(s: seq<int>, startPos: nat) returns (endPos: nat)
    requires startPos <= |s|
    ensures startPos <= endPos <= |s|
  {
    var pos := startPos;
    while pos < |s|
      invariant startPos <= pos <= |s|
      decreases |s| - pos
    {
      var ch := s[pos];
      if ch != 0x7B && ch != 0x25 && IsLiteralChar(ch) {
        pos := pos + 1;
      } else {
        var nextPos, ok := ParsePctEncoded(s, pos);
        if !ok {
          break;
        }
        pos := nextPos;
      }
    }
    return pos;
  }

  method ParseVarchar(s: seq<int>, pos: nat) returns (nextPos: nat, ok: bool)
    requires pos <= |s|
    ensures ok ==> pos < nextPos && nextPos <= |s|
    ensures !ok ==> nextPos == pos
  {
    if pos < |s| {
      var ch := s[pos];
      if IsAlpha(ch) || IsDigit(ch) || ch == 0x5F {
        return pos + 1, true;
      }
      var p2, pctOk := ParsePctEncoded(s, pos);
      if pctOk {
        return p2, true;
      }
    }
    return pos, false;
  }

  method ParseVarname(s: seq<int>, startPos: nat) returns (endPos: nat, ok: bool)
    requires startPos <= |s|
    ensures ok ==> startPos < endPos <= |s|
    ensures !ok ==> endPos == startPos
  {
    var pos, firstOk := ParseVarchar(s, startPos);
    if !firstOk {
      return startPos, false;
    }
    while pos < |s|
      invariant startPos < pos <= |s|
      decreases |s| - pos
    {
      if s[pos] == 0x2E { // '.'
        var afterDot, segOk := ParseVarchar(s, pos + 1);
        if !segOk {
          return pos, true;
        }
        pos := afterDot;
      } else {
        var nextPos, chOk := ParseVarchar(s, pos);
        if !chOk {
          return pos, true;
        }
        pos := nextPos;
      }
    }
    return pos, true;
  }

  method ParseMaxLength(s: seq<int>, startPos: nat) returns (endPos: nat, maxLen: nat, ok: bool)
    requires startPos <= |s|
    ensures ok ==> startPos < endPos <= |s| && 1 <= maxLen <= 9999
    ensures !ok ==> endPos == startPos && maxLen == 0
  {
    if startPos < |s| && 0x31 <= s[startPos] <= 0x39 {
      var val: nat := s[startPos] - 0x30;
      var pos: nat := startPos + 1;
      var i: nat := 0;
      while i < 3 && pos < |s| && IsDigit(s[pos])
        invariant 0 <= i <= 3
        invariant startPos < pos <= |s|
        invariant 1 <= val
        invariant i == 0 ==> val <= 9
        invariant i == 1 ==> val <= 99
        invariant i == 2 ==> val <= 999
        invariant i == 3 ==> val <= 9999
        decreases 3 - i
      {
        val := val * 10 + (s[pos] - 0x30);
        pos := pos + 1;
        i := i + 1;
      }
      return pos, val, true;
    }
    return startPos, 0, false;
  }

  method ParseModifier(s: seq<int>, startPos: nat) returns (endPos: nat, mod: Modifier, ok: bool)
    requires startPos <= |s|
    ensures ok ==> startPos <= endPos <= |s| && ValidModifier(mod)
    ensures !ok ==> endPos == startPos
  {
    if startPos < |s| && s[startPos] == 0x2A { // '*'
      return startPos + 1, ModExplode, true;
    }
    if startPos < |s| && s[startPos] == 0x3A { // ':'
      var p2, maxLen, lenOk := ParseMaxLength(s, startPos + 1);
      if !lenOk {
        return startPos, ModNone, false;
      }
      return p2, ModPrefix(maxLen), true;
    }
    return startPos, ModNone, true;
  }

  method ParseVarspec(s: seq<int>, startPos: nat) returns (endPos: nat, vs: Varspec, ok: bool)
    requires startPos <= |s|
    ensures ok ==> startPos < endPos <= |s| && ValidModifier(vs.mod) && vs.startIdx < vs.endIdx
    ensures !ok ==> endPos == startPos
  {
    var nameEnd, nameOk := ParseVarname(s, startPos);
    if !nameOk {
      return startPos, Varspec(0, 0, ModNone), false;
    }
    var modEnd, mod, modOk := ParseModifier(s, nameEnd);
    if !modOk {
      return startPos, Varspec(0, 0, ModNone), false;
    }
    return modEnd, Varspec(startPos, nameEnd, mod), true;
  }

  method ParseExpression(s: seq<int>, startPos: nat) returns (endPos: nat, expr: Term, ok: bool)
    requires startPos <= |s|
    ensures ok ==> startPos + 3 <= endPos <= |s| && ValidExpr(expr)
    ensures !ok ==> endPos == startPos
  {
    if startPos >= |s| || s[startPos] != 0x7B { // '{'
      return startPos, ExprTerm(0, []), false;
    }
    var idx: nat := startPos + 1;
    var opChar: int := 0;
    if idx < |s| && IsOpReserve(s[idx]) {
      return startPos, ExprTerm(0, []), false;
    }
    if idx < |s| && IsSupportedOp(s[idx]) {
      opChar := s[idx];
      idx := idx + 1;
    }
    var p1, vs0, vsOk := ParseVarspec(s, idx);
    if !vsOk {
      return startPos, ExprTerm(0, []), false;
    }
    var vars: seq<Varspec> := [vs0];
    idx := p1;
    while idx < |s| && s[idx] == 0x2C // ','
      invariant startPos < idx <= |s|
      invariant |vars| >= 1
      invariant forall i :: 0 <= i < |vars| ==> ValidModifier(vars[i].mod) && vars[i].startIdx < vars[i].endIdx
      decreases |s| - idx
    {
      var nextEnd, vsNext, nextOk := ParseVarspec(s, idx + 1);
      if !nextOk {
        return startPos, ExprTerm(0, []), false;
      }
      vars := vars + [vsNext];
      idx := nextEnd;
    }
    if idx < |s| && s[idx] == 0x7D { // '}'
      return idx + 1, ExprTerm(opChar, vars), true;
    }
    return startPos, ExprTerm(0, []), false;
  }

  method ParseURITemplate(s: seq<int>) returns (terms: seq<Term>, ok: bool)
    ensures ok ==> forall i :: 0 <= i < |terms| ==> ValidExpr(terms[i])
  {
    var pos: nat := 0;
    var acc: seq<Term> := [];
    while pos < |s|
      invariant 0 <= pos <= |s|
      invariant forall i :: 0 <= i < |acc| ==> ValidExpr(acc[i])
      decreases |s| - pos
    {
      var litEnd := ParseLiterals(s, pos);
      if litEnd > pos {
        acc := acc + [LitTerm(pos, litEnd)];
        pos := litEnd;
      } else {
        var exprEnd, expr, exprOk := ParseExpression(s, pos);
        if !exprOk {
          return [], false;
        }
        acc := acc + [expr];
        pos := exprEnd;
      }
    }
    return acc, true;
  }
}
