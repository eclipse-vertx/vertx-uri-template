package formal.concurrency;

import io.vertx.uritemplate.ExpandOptions;
import io.vertx.uritemplate.UriTemplate;
import io.vertx.uritemplate.Variables;
import org.openjdk.jcstress.annotations.*;
import org.openjdk.jcstress.infra.results.L_Result;
import org.openjdk.jcstress.infra.results.LL_Result;

import java.util.Collections;
import java.util.NoSuchElementException;

/**
 * jcstress tests validating Java Memory Model safe publication,
 * AST immutability, and ThreadLocal<PctEncoder> isolation under concurrency.
 */
public class UriTemplateJcstressSuite {

  @JCStressTest
  @Outcome(id = "null", expect = Expect.ACCEPTABLE, desc = "Reader observed null before write")
  @Outcome(id = "a1b2c", expect = Expect.ACCEPTABLE, desc = "Reader observed full expanded template")
  @Outcome(id = "", expect = Expect.FORBIDDEN, desc = "Reader observed empty terms list due to post-constructor ArrayList mutation under unsafe publication")
  @Outcome(expect = Expect.FORBIDDEN, desc = "Any exception or partial expansion under JMM data race")
  @State
  public static class UnsafePublicationRace {
    UriTemplate published;
    final Variables vars = Variables.variables().set("x", "1").set("y", "2");

    @Actor
    public void actor1() {
      published = UriTemplate.of("a{x}b{y}c");
    }

    @Actor
    public void actor2(L_Result r) {
      UriTemplate t = published;
      if (t == null) {
        r.r1 = "null";
      } else {
        try {
          r.r1 = t.expandToString(vars);
        } catch (Throwable ex) {
          r.r1 = "ERR:" + ex.getClass().getSimpleName();
        }
      }
    }
  }

  @JCStressTest
  @Outcome(id = "a%E2%82%ACb, a%F0%9F%8C%89b", expect = Expect.ACCEPTABLE, desc = "Both threads expand concurrently without interference")
  @Outcome(expect = Expect.FORBIDDEN, desc = "Cross-thread corruption or ThreadLocal leakage")
  @State
  public static class ConcurrentTemplateExpansion {
    static final UriTemplate SHARED = UriTemplate.of("a{v}b");
    final Variables v1 = Variables.variables().set("v", "\u20AC");
    final Variables v2 = Variables.variables().set("v", "\uD83C\uDF09");

    @Actor
    public void actor1(LL_Result r) {
      r.r1 = SHARED.expandToString(v1);
    }

    @Actor
    public void actor2(LL_Result r) {
      r.r2 = SHARED.expandToString(v2);
    }
  }

  @JCStressTest
  @Outcome(id = "MISS, %E2%82%AC", expect = Expect.ACCEPTABLE, desc = "Exception on one expansion does not corrupt subsequent expansions")
  @Outcome(expect = Expect.FORBIDDEN, desc = "Stale state leaked after exception")
  @State
  public static class ExceptionRecoveryAndReuse {
    static final UriTemplate SHARED = UriTemplate.of("{v}");
    final Variables empty = Variables.variables();
    final Variables euro = Variables.variables().set("v", "\u20AC");
    final ExpandOptions strict = new ExpandOptions().setAllowVariableMiss(false);

    @Actor
    public void actor1(LL_Result r) {
      try {
        r.r1 = SHARED.expandToString(empty, strict);
      } catch (NoSuchElementException e) {
        r.r1 = "MISS";
      }
      // Reuse same thread after exception
      if (!"\u20AC".equals("\u20AC")) r.r1 = "BAD";
      String again = SHARED.expandToString(euro);
      if (!"%E2%82%AC".equals(again)) {
        r.r1 = "CORRUPT:" + again;
      }
    }

    @Actor
    public void actor2(LL_Result r) {
      r.r2 = SHARED.expandToString(euro);
    }
  }
}
