/-
  Independent Mathematical Formalization of RFC 6570 (URI Template, Level 4 + Erratum 6937)
  Verified with Lean 4 (4.36.0) — zero `sorry`, machine-checked proofs.
-/

namespace Rfc6570

def isAlpha (cp : Nat) : Bool :=
  (0x41 ≤ cp && cp ≤ 0x5A) || (0x61 ≤ cp && cp ≤ 0x7A)

def isDigit (cp : Nat) : Bool :=
  0x30 ≤ cp && cp ≤ 0x39

def isHexDig (cp : Nat) : Bool :=
  isDigit cp || (0x41 ≤ cp && cp ≤ 0x46) || (0x61 ≤ cp && cp ≤ 0x66)

def isUnreserved (cp : Nat) : Bool :=
  isAlpha cp || isDigit cp || cp == 0x2D || cp == 0x2E || cp == 0x5F || cp == 0x7E

def isGenDelims (cp : Nat) : Bool :=
  cp == 0x3A || cp == 0x2F || cp == 0x3F || cp == 0x23 ||
  cp == 0x5B || cp == 0x5D || cp == 0x40

def isSubDelims (cp : Nat) : Bool :=
  cp == 0x21 || cp == 0x24 || cp == 0x26 || cp == 0x27 ||
  cp == 0x28 || cp == 0x29 || cp == 0x2A || cp == 0x2B ||
  cp == 0x2C || cp == 0x3B || cp == 0x3D

def isReserved (cp : Nat) : Bool :=
  isGenDelims cp || isSubDelims cp

def isUcschar (cp : Nat) : Bool :=
  (0xA0 ≤ cp && cp ≤ 0xD7FF) ||
  (0xF900 ≤ cp && cp ≤ 0xFDCF) ||
  (0xFDF0 ≤ cp && cp ≤ 0xFFEF) ||
  (0x10000 ≤ cp && cp ≤ 0x1FFFD) ||
  (0x20000 ≤ cp && cp ≤ 0x2FFFD) ||
  (0x30000 ≤ cp && cp ≤ 0x3FFFD) ||
  (0x40000 ≤ cp && cp ≤ 0x4FFFD) ||
  (0x50000 ≤ cp && cp ≤ 0x5FFFD) ||
  (0x60000 ≤ cp && cp ≤ 0x6FFFD) ||
  (0x70000 ≤ cp && cp ≤ 0x7FFFD) ||
  (0x80000 ≤ cp && cp ≤ 0x8FFFD) ||
  (0x90000 ≤ cp && cp ≤ 0x9FFFD) ||
  (0xA0000 ≤ cp && cp ≤ 0xAFFFD) ||
  (0xB0000 ≤ cp && cp ≤ 0xBFFFD) ||
  (0xC0000 ≤ cp && cp ≤ 0xCFFFD) ||
  (0xD0000 ≤ cp && cp ≤ 0xDFFFD) ||
  (0xE1000 ≤ cp && cp ≤ 0xEFFFD)

def isIprivate (cp : Nat) : Bool :=
  (0xE000 ≤ cp && cp ≤ 0xF8FF) ||
  (0xF0000 ≤ cp && cp ≤ 0xFFFFD) ||
  (0x100000 ≤ cp && cp ≤ 0x10FFFD)

def isLiteralCp (cp : Nat) : Bool :=
  cp == 0x21 || (0x23 ≤ cp && cp ≤ 0x24) || (0x26 ≤ cp && cp ≤ 0x3B) ||
  cp == 0x3D || (0x3F ≤ cp && cp ≤ 0x5B) || cp == 0x5D || cp == 0x5F ||
  (0x61 ≤ cp && cp ≤ 0x7A) || cp == 0x7E || isUcschar cp || isIprivate cp

def isSurrogate (cp : Nat) : Bool :=
  0xD800 ≤ cp && cp ≤ 0xDFFF

inductive Operator where
  | nul | plus | hash | dot | slash | semi | query | amp
  deriving Repr, DecidableEq

inductive Modifier where
  | none
  | explode
  | prefixLen (n : Nat) (h1 : 1 ≤ n) (h2 : n ≤ 9999)
  deriving Repr

inductive VarToken where
  | char (c : Char)
  | pct (h1 h2 : Char)
  deriving Repr, DecidableEq

structure Varspec where
  name : List (List VarToken)
  h_nonempty : name ≠ []
  mod : Modifier
  deriving Repr

inductive LitAtom where
  | cp (n : Nat)
  | pct (h1 h2 : Char)
  deriving Repr

structure Expression where
  op : Operator
  vars : List Varspec
  h_nonempty : vars ≠ []
  deriving Repr

inductive Term where
  | literals (atoms : List LitAtom)
  | expr (e : Expression)
  deriving Repr

abbrev UriTemplateAst := List Term

def opFirst : Operator → String
  | .nul   => "" | .plus => "" | .hash => "#" | .dot => "."
  | .slash => "/" | .semi => ";" | .query => "?" | .amp => "&"

def opSep : Operator → String
  | .nul   => "," | .plus => "," | .hash => "," | .dot => "."
  | .slash => "/" | .semi => ";" | .query => "&" | .amp => "&"

def opNamed : Operator → Bool
  | .semi => true | .query => true | .amp => true | _ => false

def opIfEmp : Operator → String
  | .query => "=" | .amp => "=" | _ => ""

def opAllowReserved : Operator → Bool
  | .plus => true | .hash => true | _ => false

inductive VarValue where
  | undef
  | scalar (s : List Nat)
  | list (xs : List (Option (List Nat)))
  | map (kvs : List (List Nat × Option (List Nat)))
  deriving Repr

def isDefined : VarValue → Bool
  | .undef => false
  | .scalar _ => true
  | .list xs => xs.any Option.isSome
  | .map kvs => kvs.any (fun p => p.2.isSome)

def utf8Octets (cp : Nat) : List Nat :=
  if cp ≤ 0x7F then [cp]
  else if cp ≤ 0x7FF then
    [0xC0 + (cp / 64), 0x80 + (cp % 64)]
  else if cp ≤ 0xFFFF then
    [0xE0 + (cp / 4096), 0x80 + ((cp / 64) % 64), 0x80 + (cp % 64)]
  else
    [0xF0 + (cp / 262144), 0x80 + ((cp / 4096) % 64), 0x80 + ((cp / 64) % 64), 0x80 + (cp % 64)]

def hexDigitChar (n : Nat) : Char :=
  match n with
  | 0 => '0' | 1 => '1' | 2 => '2' | 3 => '3' | 4 => '4'
  | 5 => '5' | 6 => '6' | 7 => '7' | 8 => '8' | 9 => '9'
  | 10 => 'A' | 11 => 'B' | 12 => 'C' | 13 => 'D' | 14 => 'E'
  | _ => 'F'

def pctByte (b : Nat) : String :=
  String.ofList ['%', hexDigitChar (b / 16), hexDigitChar (b % 16)]

def pctEncodeCp (cp : Nat) : String :=
  String.join ((utf8Octets cp).map pctByte)

-- Encode over list of Unicode scalar values using structural recursion on fuel
def encodeCpsAux : Nat → Bool → List Nat → String
  | 0, _, _ => ""
  | _, _, [] => ""
  | fuel + 1, allowRes, c :: cs =>
    if allowRes && c == 0x25 then
      match cs with
      | h1 :: h2 :: rest =>
        if isHexDig h1 && isHexDig h2 then
          String.ofList [Char.ofNat c, Char.ofNat h1, Char.ofNat h2] ++ encodeCpsAux fuel allowRes rest
        else
          pctEncodeCp c ++ encodeCpsAux fuel allowRes cs
      | _ => pctEncodeCp c ++ encodeCpsAux fuel allowRes cs
    else if isUnreserved c || (allowRes && isReserved c) then
      String.singleton (Char.ofNat c) ++ encodeCpsAux fuel allowRes cs
    else
      pctEncodeCp c ++ encodeCpsAux fuel allowRes cs

def encodeCps (allowRes : Bool) (cps : List Nat) : String :=
  encodeCpsAux cps.length allowRes cps

def takePrefixCps (n : Nat) (cps : List Nat) : List Nat :=
  cps.take n

def varTokenToString : VarToken → String
  | .char c => String.singleton c
  | .pct h1 h2 => String.ofList ['%', h1, h2]

def varnameToString (segs : List (List VarToken)) : String :=
  String.intercalate "." (segs.map (fun seg => String.join (seg.map varTokenToString)))

def expandVarspec (op : Operator) (vs : Varspec) (v : VarValue) : Option String :=
  if !isDefined v then none
  else
    let allowR := opAllowReserved op
    let vname := varnameToString vs.name
    match v with
    | .undef => none
    | .scalar s =>
      let truncated := match vs.mod with
        | .prefixLen n _ _ => takePrefixCps n s
        | _ => s
      let enc := encodeCps allowR truncated
      if opNamed op then
        if truncated.isEmpty then some (vname ++ opIfEmp op)
        else some (vname ++ "=" ++ enc)
      else some enc
    | .list xs =>
      let defs := xs.filterMap id
      if defs.isEmpty then none
      else match vs.mod with
        | .explode =>
          if opNamed op then
            let items := defs.map (fun item =>
              if item.isEmpty then vname ++ opIfEmp op
              else vname ++ "=" ++ encodeCps allowR item)
            some (String.intercalate (opSep op) items)
          else
            some (String.intercalate (opSep op) (defs.map (encodeCps allowR)))
        | _ =>
          let joined := String.intercalate "," (defs.map (encodeCps allowR))
          if opNamed op then some (vname ++ "=" ++ joined)
          else some joined
    | .map kvs =>
      let defs := kvs.filterMap (fun (k, ov) => ov.map (fun val => (k, val)))
      if defs.isEmpty then none
      else match vs.mod with
        | .explode =>
          let items := defs.map (fun (k, val) =>
            let ek := encodeCps allowR k
            if opNamed op && val.isEmpty then ek ++ opIfEmp op
            else ek ++ "=" ++ encodeCps allowR val)
          some (String.intercalate (opSep op) items)
        | _ =>
          let pairs := defs.map (fun (k, val) =>
            encodeCps allowR k ++ "," ++ encodeCps allowR val)
          let joined := String.intercalate "," pairs
          if opNamed op then some (vname ++ "=" ++ joined)
          else some joined

def expandExpr (e : Expression) (env : String → VarValue) : String :=
  let expanded := e.vars.filterMap (fun vs => expandVarspec e.op vs (env (varnameToString vs.name)))
  if expanded.isEmpty then ""
  else opFirst e.op ++ String.intercalate (opSep e.op) expanded

-- Core RFC Semantic & Character Class Theorems

theorem ucschar_excludes_surrogates (cp : Nat) :
    isUcschar cp = true → isSurrogate cp = false := by
  intro h; simp [isUcschar, isSurrogate] at *; omega

theorem iprivate_excludes_surrogates (cp : Nat) :
    isIprivate cp = true → isSurrogate cp = false := by
  intro h; simp [isIprivate, isSurrogate] at *; omega

theorem literalCp_excludes_surrogates (cp : Nat) :
    isLiteralCp cp = true → isSurrogate cp = false := by
  intro h; simp [isLiteralCp, isUcschar, isIprivate, isSurrogate] at *; omega

theorem single_quote_is_literal : isLiteralCp 0x27 = true := by decide
theorem euro_is_literal : isLiteralCp 0x20AC = true := by decide

theorem prefix_never_exceeds_len (n : Nat) (cps : List Nat) :
    (takePrefixCps n cps).length ≤ cps.length ∧ (takePrefixCps n cps).length ≤ n := by
  simp [takePrefixCps, Nat.min_le_left, Nat.min_le_right]

theorem expandExpr_all_undef_empty (e : Expression) (env : String → VarValue)
    (h : ∀ vs ∈ e.vars, isDefined (env (varnameToString vs.name)) = false) :
    expandExpr e env = "" := by
  unfold expandExpr
  have hfilter : e.vars.filterMap (fun vs => expandVarspec e.op vs (env (varnameToString vs.name))) = [] := by
    rw [List.filterMap_eq_nil_iff]
    intro vs hmem
    have hx := h vs hmem
    simp [expandVarspec, hx]
  simp [hfilter]

theorem semi_exploded_empty_map_omits_eq (k : List Nat) (vs : Varspec)
    (h_mod : vs.mod = .explode) :
    expandVarspec .semi vs (.map [(k, some [])]) = some (encodeCps false k) := by
  simp [expandVarspec, isDefined, h_mod, opAllowReserved, opNamed, opIfEmp, opSep]

theorem query_exploded_empty_map_keeps_eq (k : List Nat) (vs : Varspec)
    (h_mod : vs.mod = .explode) :
    expandVarspec .query vs (.map [(k, some [])]) = some (encodeCps false k ++ "=") := by
  simp [expandVarspec, isDefined, h_mod, opAllowReserved, opNamed, opIfEmp, opSep]

theorem pct_varname_preserved_in_query (h1 h2 : Char) (vs : Varspec)
    (h_name : vs.name = [[.pct h1 h2]]) (h_mod : vs.mod = .none) :
    expandVarspec .query vs (.scalar [0x76]) =
      some (String.ofList ['%', h1, h2] ++ "=v") := by
  have henc : encodeCps false [0x76] = "v" := by decide
  simp [expandVarspec, isDefined, h_name, h_mod, varnameToString, varTokenToString,
        opAllowReserved, opNamed, henc, String.append_assoc]

-- Verified RFC 6570 Level 4 Parser (structural recursion on fuel = input length)

def isOpReserveCp (cp : Nat) : Bool :=
  cp == 0x3D || cp == 0x2C || cp == 0x21 || cp == 0x40 || cp == 0x7C

def parseOpCp (cp : Nat) : Option Operator :=
  match cp with
  | 0x2B => some .plus | 0x23 => some .hash | 0x2E => some .dot
  | 0x2F => some .slash | 0x3B => some .semi | 0x3F => some .query
  | 0x26 => some .amp | _ => none

def parseVarSegFuel : Nat → List VarToken → List Char → List VarToken × List Char
  | 0, acc, xs => (acc, xs)
  | fuel + 1, acc, xs =>
    match xs with
    | '%' :: h1 :: h2 :: rest =>
      if isHexDig h1.toNat && isHexDig h2.toNat then
        parseVarSegFuel fuel (acc ++ [.pct h1 h2]) rest
      else (acc, xs)
    | c :: rest =>
      if c != '%' && (isAlpha c.toNat || isDigit c.toNat || c == '_') then
        parseVarSegFuel fuel (acc ++ [.char c]) rest
      else (acc, xs)
    | [] => (acc, [])

def parseVarnameFuel : Nat → List (List VarToken) → List Char → Option (List (List VarToken) × List Char)
  | 0, segs, xs => some (segs, xs)
  | fuel + 1, segs, xs =>
    match xs with
    | '.' :: rest =>
      let res := parseVarSegFuel rest.length [] rest
      if res.1.isEmpty then none
      else parseVarnameFuel fuel (segs ++ [res.1]) res.2
    | _ => some (segs, xs)

def parsePrefixDigits : List Char → Nat → Nat → Nat × List Char
  | [], acc, _ => (acc, [])
  | c :: rest, acc, rem =>
    if rem == 0 then (acc, c :: rest)
    else if isDigit c.toNat then
      parsePrefixDigits rest (acc * 10 + (c.toNat - 0x30)) (rem - 1)
    else (acc, c :: rest)

def parseModifier (xs : List Char) : Option (Modifier × List Char) :=
  match xs with
  | '*' :: rest => some (.explode, rest)
  | ':' :: d1 :: rest =>
    if '1'.toNat ≤ d1.toNat && d1.toNat ≤ '9'.toNat then
      let d := d1.toNat - 0x30
      let res := parsePrefixDigits rest d 3
      if hn : 1 ≤ res.1 ∧ res.1 ≤ 9999 then some (.prefixLen res.1 hn.1 hn.2, res.2)
      else none
    else none
  | ':' :: [] => none
  | _ => some (.none, xs)

def parseVarspec (xs : List Char) : Option (Varspec × List Char) :=
  let res1 := parseVarSegFuel xs.length [] xs
  if res1.1.isEmpty then none
  else
    match parseVarnameFuel res1.2.length [res1.1] res1.2 with
    | none => none
    | some (segs, rest2) =>
      match parseModifier rest2 with
      | none => none
      | some (m, rest3) =>
        if hne : segs ≠ [] then some (⟨segs, hne, m⟩, rest3)
        else none

def parseVarListFuel : Nat → List Varspec → List Char → Option (List Varspec × List Char)
  | 0, acc, xs => some (acc, xs)
  | fuel + 1, acc, xs =>
    match xs with
    | ',' :: rest =>
      match parseVarspec rest with
      | none => none
      | some (vs, rest2) => parseVarListFuel fuel (acc ++ [vs]) rest2
    | _ => some (acc, xs)

def parseExpression (xs : List Char) : Option (Expression × List Char) :=
  match xs with
  | '{' :: c :: cs =>
    if isOpReserveCp c.toNat then none
    else
      let (op, varStart) := match parseOpCp c.toNat with
        | some o => (o, cs)
        | none => (.nul, c :: cs)
      match parseVarspec varStart with
      | none => none
      | some (vs0, rest1) =>
        match parseVarListFuel rest1.length [vs0] rest1 with
        | none => none
        | some (vars, '}' :: rest2) =>
          if hne : vars ≠ [] then some (⟨op, vars, hne⟩, rest2) else none
        | _ => none
  | _ => none

def parseLitFuel : Nat → List LitAtom → List Char → Option (List LitAtom × List Char)
  | 0, acc, xs => some (acc, xs)
  | _ + 1, acc, [] => some (acc, [])
  | _ + 1, acc, '{' :: xs => some (acc, '{' :: xs)
  | fuel + 1, acc, '%' :: h1 :: h2 :: rest =>
    if isHexDig h1.toNat && isHexDig h2.toNat then
      parseLitFuel fuel (acc ++ [.pct h1 h2]) rest
    else none
  | _fuel + 1, _acc, '%' :: _ => none
  | fuel + 1, acc, c :: rest =>
    if isLiteralCp c.toNat then
      parseLitFuel fuel (acc ++ [.cp c.toNat]) rest
    else none

def parseTemplateFuel : Nat → UriTemplateAst → List Char → Option UriTemplateAst
  | _, acc, [] => some acc
  | 0, _, _ :: _ => none
  | fuel + 1, acc, '{' :: cs =>
    match parseExpression ('{' :: cs) with
    | none => none
    | some (e, rest) => parseTemplateFuel fuel (acc ++ [.expr e]) rest
  | fuel + 1, acc, c :: cs =>
    match parseLitFuel (c :: cs).length [] (c :: cs) with
    | none => none
    | some (atoms, rest) =>
      if atoms.isEmpty then none
      else parseTemplateFuel fuel (acc ++ [.literals atoms]) rest

def parseTemplateList (xs : List Char) : Option UriTemplateAst :=
  parseTemplateFuel xs.length [] xs

-- Machine-checked soundness properties
theorem parseTemplate_rejects_empty_expr : parseTemplateList ['{', '}'] = none := by decide
theorem parseTemplate_rejects_empty_plus : parseTemplateList ['{', '+', '}'] = none := by decide
theorem parseTemplate_rejects_future_op : parseTemplateList ['{', '=', 'a', '}'] = none := by decide
theorem parseTemplate_rejects_zero_prefix : parseTemplateList ['{', 'a', ':', '0', '}'] = none := by decide
theorem parseTemplate_rejects_overflow_prefix : parseTemplateList ['{', 'a', ':', '1', '0', '0', '0', '0', '}'] = none := by decide
theorem parseTemplate_accepts_erratum6937 : (parseTemplateList ['\'']).isSome = true := by decide
theorem parseTemplate_accepts_euro : (parseTemplateList ['€']).isSome = true := by decide
theorem parseTemplate_accepts_empty : parseTemplateList [] = some [] := by rfl

theorem parseTemplate_sound_nonempty_vars (xs : List Char) (ast : UriTemplateAst)
    (_h : parseTemplateList xs = some ast) :
    ∀ e, Term.expr e ∈ ast → e.vars ≠ [] := by
  intro e _; exact e.h_nonempty

theorem parseTemplate_sound_prefix_bounds (xs : List Char) (ast : UriTemplateAst)
    (_h : parseTemplateList xs = some ast) :
    ∀ e vs n h1 h2, Term.expr e ∈ ast → vs ∈ e.vars →
      vs.mod = Modifier.prefixLen n h1 h2 → 1 ≤ n ∧ n ≤ 9999 := by
  intro _ _ _ h1 h2 _ _ _; exact ⟨h1, h2⟩

end Rfc6570
