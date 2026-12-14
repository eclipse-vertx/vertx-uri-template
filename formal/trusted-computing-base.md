# Trusted Computing Base (TCB) Disclosure

Every formal verification result is relative to its Trusted Computing Base:

1. **Proof Checkers & Solvers**:
   - OpenJML 21.0.30 (front-end, VC generator, JML compiler)
   - Z3 4.16.0 (primary SMT solver for OpenJML ESC) & Z3 5.5.0 (system)
   - CVC5 1.3.2 (independent cross-check SMT solver for OpenJML ESC)
   - Lean 4.36.0 kernel (independent mathematical reference model & parser/expansion proofs)
   - Dafny 4.11.0 + Boogie + Z3 (stateful parser loop invariants & termination proofs)
   - JBMC 6.11.0 (bytecode bounded model checker)
   - TLA+ / TLC 2026.12.13 (state-transition & JMM publication model checker)
2. **External `.jml` Dependency Contracts (Assumed, Not Deductively Proven)**:
   - `formal/openjml/specs/io/vertx/core/json/JsonObject.jml`
   - `formal/openjml/specs/io/vertx/core/json/JsonArray.jml`
   - `formal/openjml/specs/io/netty/util/collection/CharObjectMap.jml`
   - `formal/openjml/specs/io/netty/util/collection/CharObjectHashMap.jml`
   - `formal/openjml/specs/java/nio/CharBuffer.jml`
   - `formal/openjml/specs/java/nio/charset/Charset.jml`
   - `formal/openjml/specs/java/nio/charset/CharsetEncoder.jml`
   - `formal/openjml/specs/java/nio/charset/CharsetDecoder.jml`
   - `formal/openjml/specs/java/nio/charset/CoderResult.jml`
   - `formal/openjml/specs/java/lang/ThreadLocal.jml`
   - OpenJML 21.0.30 built-in JDK specs (`/Users/sam/.vertx-formal-tools/openjml/specs/**`, e.g., `String.jml`, `StringBuilder.jml`, `List.jml`, `Map.jml`, `ByteBuffer.jml`, `StandardCharsets.jml`)
3. **JVM & Execution Environment**:
   - OpenJDK 25.0.1 (`javac --release 11`), Apache Maven 3.9.15, macOS 27.2.1 arm64 (and Ubuntu 24.04 arm64 container for JBMC).
4. **Testing & Fuzzing Frameworks**:
   - JUnit 4.13.1, JUnit Jupiter 5.11.4, jqwik 1.9.2, Jazzer 0.24.0, PIT 1.19.1, JaCoCo 0.8.13, jcstress 0.16.
