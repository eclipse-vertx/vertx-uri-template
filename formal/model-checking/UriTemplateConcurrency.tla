---- MODULE UriTemplateConcurrency ----
EXTENDS Naturals, Sequences, FiniteSets

CONSTANTS Threads, MaxTerms

(*
  Models two concurrency & JMM properties of Vert.x UriTemplateImpl:
  1. JMM §17.5 Safe Publication vs Unsafe Publication of AST:
     UriTemplateImpl() initializes `terms = new ArrayList<>()` (empty).
     Parser then mutates `terms.add(...)` AFTER UriTemplateImpl() constructor returns!
     Under JMM §17.5, final-field freeze happens at constructor exit:
     - Safe publication (volatile/static/sync) guarantees reader sees all added terms.
     - Unsafe publication (data race via plain field) allows reader to observe
       terms.size == 0 or uninitialized ArrayList elementData despite constructor freeze!
  2. ThreadLocal<PctEncoder> isolation & exception recovery:
     Each thread has its own PctEncoder with charPos, bytePos, encoderReset.
     Normal or exceptional exit from encodeChar/encodeChars runs `finally`
     restoring charPos=0, bytePos=0, encoderReset=TRUE.
*)

VARIABLES
  published,       \* "none" | "unsafe" | "safe"
  ctorFrozenSize,  \* size of terms at end of UriTemplateImpl.<init> (0 in baseline!)
  actualTermsSize, \* size of terms after Parser.parseURITemplate finishes
  readerObserved,  \* set of observed term sizes by reader threads
  tlCharPos,       \* [t \in Threads -> 0..2]
  tlBytePos,       \* [t \in Threads -> 0..6]
  tlDirty,         \* [t \in Threads -> BOOLEAN]
  tlPc             \* [t \in Threads -> "idle" | "putChar" | "encode" | "finally"]

vars == <<published, ctorFrozenSize, actualTermsSize, readerObserved, tlCharPos, tlBytePos, tlDirty, tlPc>>

Init ==
  /\ published = "none"
  /\ ctorFrozenSize = 0
  /\ actualTermsSize = 0
  /\ readerObserved = {}
  /\ tlCharPos = [t \in Threads |-> 0]
  /\ tlBytePos = [t \in Threads |-> 0]
  /\ tlDirty = [t \in Threads |-> FALSE]
  /\ tlPc = [t \in Threads |-> "idle"]

\* Creator constructs UriTemplateImpl (freeze happens here with size 0) and Parser adds terms
BuildAndPublishUnsafe ==
  /\ published = "none"
  /\ ctorFrozenSize' = 0
  /\ actualTermsSize' = MaxTerms
  /\ published' = "unsafe"
  /\ UNCHANGED <<readerObserved, tlCharPos, tlBytePos, tlDirty, tlPc>>

BuildAndPublishSafe ==
  /\ published = "none"
  /\ ctorFrozenSize' = 0
  /\ actualTermsSize' = MaxTerms
  /\ published' = "safe"
  /\ UNCHANGED <<readerObserved, tlCharPos, tlBytePos, tlDirty, tlPc>>

\* Reader thread observes published UriTemplate under JMM §17.5
ReaderRead ==
  /\ published /= "none"
  /\ \/ (published = "safe" /\ readerObserved' = readerObserved \cup {actualTermsSize})
     \/ (published = "unsafe" /\ \E sz \in {ctorFrozenSize, actualTermsSize} :
            readerObserved' = readerObserved \cup {sz})
  /\ UNCHANGED <<published, ctorFrozenSize, actualTermsSize, tlCharPos, tlBytePos, tlDirty, tlPc>>

\* ThreadLocal PctEncoder state machine (put -> encode/exception -> finally reset)
TlStart(t) ==
  /\ tlPc[t] = "idle"
  /\ tlCharPos' = [tlCharPos EXCEPT ![t] = 1]
  /\ tlPc' = [tlPc EXCEPT ![t] = "putChar"]
  /\ UNCHANGED <<published, ctorFrozenSize, actualTermsSize, readerObserved, tlBytePos, tlDirty>>

TlEncode(t) ==
  /\ tlPc[t] = "putChar"
  /\ tlBytePos' = [tlBytePos EXCEPT ![t] = 3]
  /\ tlDirty' = [tlDirty EXCEPT ![t] = TRUE]
  /\ tlPc' = [tlPc EXCEPT ![t] = "finally"]
  /\ UNCHANGED <<published, ctorFrozenSize, actualTermsSize, readerObserved, tlCharPos>>

TlAbortToFinally(t) ==
  /\ tlPc[t] = "putChar"
  /\ tlPc' = [tlPc EXCEPT ![t] = "finally"]
  /\ UNCHANGED <<published, ctorFrozenSize, actualTermsSize, readerObserved, tlCharPos, tlBytePos, tlDirty>>

TlFinallyReset(t) ==
  /\ tlPc[t] = "finally"
  /\ tlCharPos' = [tlCharPos EXCEPT ![t] = 0]
  /\ tlBytePos' = [tlBytePos EXCEPT ![t] = 0]
  /\ tlDirty' = [tlDirty EXCEPT ![t] = FALSE]
  /\ tlPc' = [tlPc EXCEPT ![t] = "idle"]
  /\ UNCHANGED <<published, ctorFrozenSize, actualTermsSize, readerObserved>>

Next ==
  \/ BuildAndPublishUnsafe
  \/ BuildAndPublishSafe
  \/ ReaderRead
  \/ \E t \in Threads : TlStart(t) \/ TlEncode(t) \/ TlAbortToFinally(t) \/ TlFinallyReset(t)

Spec == Init /\ [][Next]_vars

SafeNext ==
  \/ BuildAndPublishSafe
  \/ ReaderRead
  \/ \E t \in Threads : TlStart(t) \/ TlEncode(t) \/ TlAbortToFinally(t) \/ TlFinallyReset(t)

SafeSpec == Init /\ [][SafeNext]_vars

\* Invariant 1: Whenever a thread is idle, its ThreadLocal PctEncoder is clean!
ThreadLocalCleanWhenIdle ==
  \A t \in Threads : tlPc[t] = "idle" => (tlCharPos[t] = 0 /\ tlBytePos[t] = 0 /\ tlDirty[t] = FALSE)

\* Invariant 2 (expected to FAIL under unsafe publication, PASS under safe publication):
\* Reader always sees the full AST size MaxTerms!
AstAlwaysFullyVisible ==
  \A sz \in readerObserved : sz = MaxTerms

====
