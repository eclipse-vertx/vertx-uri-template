package formal.fuzz;

import com.code_intelligence.jazzer.api.FuzzedDataProvider;
import com.code_intelligence.jazzer.junit.FuzzTest;
import io.vertx.uritemplate.ExpandOptions;
import io.vertx.uritemplate.UriTemplate;
import io.vertx.uritemplate.Variables;

import java.util.*;

/**
 * Jazzer coverage-guided fuzz target for Vert.x URI Template.
 * Detects unexpected runtime crashes (NPE, SIOOBE, CCE, BufferOverflow/Underflow).
 */
public class UriTemplateFuzzTest {

  @FuzzTest(maxDuration = "15s")
  public void fuzzParseAndExpand(FuzzedDataProvider data) {
    boolean allowMiss = data.consumeBoolean();
    String template = data.consumeString(128);
    String s1 = data.consumeString(64);
    String s2 = data.consumeString(64);
    String k1 = data.consumeString(32);

    UriTemplate compiled;
    try {
      compiled = UriTemplate.of(template);
    } catch (IllegalArgumentException expected) {
      return;
    }

    Variables vars = Variables.variables()
      .set("a", s1)
      .set("b", s2)
      .set("%2F", s1)
      .set("list", Arrays.asList(s1, null, s2))
      .set("map", Collections.singletonMap(k1, s2));

    try {
      compiled.expandToString(vars, new ExpandOptions().setAllowVariableMiss(allowMiss));
    } catch (IllegalArgumentException | NoSuchElementException | UnsupportedOperationException expected) {
      // Documented exceptions
    }
    // Any NullPointerException, StringIndexOutOfBoundsException, BufferOverflowException, etc. fails the fuzz test!
  }
}
