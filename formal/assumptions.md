# Formal Verification Assumptions

1. **Java Runtime & JVM Semantics**:
   - Proofs and runtime checks assume a compliant Java SE 11+ / 25 JVM implementing the Java Language Specification (JLS) and Java Memory Model (JMM §17.5), without arbitrary `OutOfMemoryError`, `StackOverflowError`, or `InternalError` during bounded inputs.
   - `String.length()` is bounded by `Integer.MAX_VALUE` (`2^31 - 1`), and finite templates/values do not exhaust JVM heap.
2. **External Library Contracts (Trusted)**:
   - JDK `StandardCharsets.UTF_8`, `CharsetEncoder`, `CharsetDecoder`, `StringBuilder`, `ArrayList`, `LinkedHashMap`, `Collections`, `Stream`, `Collectors`, `ThreadLocal`, `ByteBuffer`, `CharBuffer` behave according to their JDK specifications and our conservative `.jml` contracts in `formal/openjml/specs/`.
   - Netty `io.netty.util.collection.CharObjectHashMap` behaves as a `Map<Character, V>`.
   - Vert.x `io.vertx.core.json.JsonObject` and `JsonArray` behave per Vert.x Core contracts.
3. **Caller Obligations & Unconditional vs Conditional Guarantees**:
   - **Unconditional** (after proposed fixes): Parsing via `UriTemplate.of(String)` is pure with respect to external state, safely publishes an immutable `UriTemplate`, and concurrent `expandToString` calls over disjoint or immutable `Variables` and `ExpandOptions` are data-race-free and thread-safe.
   - **Conditional**: `VariablesImpl` is NOT internally synchronized (intentionally mutable builder/map per Vert.x design). Thread-safety of `expandToString(variables, options)` requires that the caller does not concurrently mutate `variables`, any `List`/`Map` passed into `Variables.set(...)`, or `options` during expansion, and safely publishes `variables`/`options` if shared across threads.
   - Accessing package/module-internal `UriTemplateImpl` or `Parser` directly across non-modular classpaths bypasses the public `UriTemplate` factory boundary; public API guarantees apply through `UriTemplate`, `Variables`, and `ExpandOptions`.
4. **RFC Specification Ambiguities**:
   - See `formal/specifications/rfc-requirements.md` (`AMB-01` through `AMB-05`), explicitly distinguishing RFC 6570 normative text from Appendix A and Vert.x's `allowVariableMiss` extension.
5. **Bounded Verification Scope**:
   - JBMC bounded model checking uses bounded string lengths (`<= 6`) and loop unwindings (`--unwind 10`); bounded verification does not establish unbounded correctness on its own, which is why it is paired with deductive proofs (OpenJML ESC, Lean 4, Dafny).
