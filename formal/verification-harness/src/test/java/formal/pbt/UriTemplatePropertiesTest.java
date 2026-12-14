package formal.pbt;

import formal.reference.SpecReference;
import io.vertx.uritemplate.ExpandOptions;
import io.vertx.uritemplate.UriTemplate;
import io.vertx.uritemplate.Variables;
import net.jqwik.api.*;
import net.jqwik.api.constraints.IntRange;
import org.junit.jupiter.api.Assertions;

import java.util.*;

/**
 * jqwik Property-Based Adversarial Verification Suite.
 * Note: Fails on baseline bugs (BMP literals, Erratum 6937, {}, surrogates, ;map*, %varname, etc.).
 */
public class UriTemplatePropertiesTest {

  @Property(tries = 10000)
  void parserSoundnessAndCompleteness(@ForAll("templates") String template) {
    boolean specValid;
    try {
      SpecReference.parse(template, true);
      specValid = true;
    } catch (IllegalArgumentException e) {
      specValid = false;
    }

    boolean actualValid;
    try {
      UriTemplate t = UriTemplate.of(template);
      actualValid = (t != null);
    } catch (IllegalArgumentException e) {
      actualValid = false;
    }

    Assertions.assertEquals(specValid, actualValid,
      "Parser mismatch for template: " + escape(template));
  }

  @Property(tries = 10000)
  void expansionMatchesIndependentRfcOracle(
      @ForAll("rfcTemplates") String template,
      @ForAll("varEnvs") Map<String, Object> env,
      @ForAll boolean allowVariableMiss) {
    SpecReference.ParsedTemplate specParsed = SpecReference.parse(template, true);
    String expected;
    try {
      expected = "OK:" + SpecReference.expand(specParsed, env, allowVariableMiss);
    } catch (RuntimeException e) {
      expected = "ERR:" + e.getClass().getName();
    }

    Variables vars = Variables.variables();
    for (Map.Entry<String, Object> e : env.entrySet()) {
      if (e.getValue() instanceof String) vars.set(e.getKey(), (String) e.getValue());
      else if (e.getValue() instanceof List) vars.set(e.getKey(), (List<String>) e.getValue());
      else if (e.getValue() instanceof Map) vars.set(e.getKey(), (Map<String, String>) e.getValue());
    }
    String actual;
    try {
      actual = "OK:" + UriTemplate.of(template).expandToString(
        vars, new ExpandOptions().setAllowVariableMiss(allowVariableMiss));
    } catch (RuntimeException e) {
      actual = "ERR:" + e.getClass().getName();
    }

    Assertions.assertEquals(expected, actual,
      "Expansion mismatch for template=" + escape(template) + " allowMiss=" + allowVariableMiss);
  }

  @Property(tries = 2000)
  void prefixTruncationNeverSplitsSurrogatePair(
      @ForAll @IntRange(min = 1, max = 10) int maxLen,
      @ForAll("supplementaryStrings") String val) {
    String expected = SpecReference.expand(
      SpecReference.parse("{v:" + maxLen + "}", true),
      Collections.singletonMap("v", val),
      true);
    String actual = UriTemplate.of("{v:" + maxLen + "}")
      .expandToString(Variables.variables().set("v", val));
    Assertions.assertEquals(expected, actual,
      "Prefix truncation mismatch for maxLen=" + maxLen + " val=" + escape(val));
  }

  @Provide
  Arbitrary<String> templates() {
    Arbitrary<String> ops = Arbitraries.of("", "+", "#", ".", "/", ";", "?", "&", "=", "!", "@", "|");
    Arbitrary<String> bodies = Arbitraries.of(
      "", "a", "a,b", "a*", "a:1", "a:9999", "a:0", "a:10000", "a.", "a..b",
      "%2F", "%2f", "%61", "%E2%82%AC", "%F0%9F%8C%89", "%ZZ"
    );
    Arbitrary<String> lits = Arbitraries.of("", "foo", "/", "'", "\u20AC", "\uD83C\uDF09", "%20", " ", "{", "}");
    return Combinators.combine(lits, ops, bodies, lits)
      .as((l1, op, b, l2) -> l1 + "{" + op + b + "}" + l2);
  }

  @Provide
  Arbitrary<String> rfcTemplates() {
    Arbitrary<String> ops = Arbitraries.of("", "+", "#", ".", "/", ";", "?", "&");
    Arbitrary<String> vnames = Arbitraries.of("a", "b", "x.y", "%2F", "%61", "%E2%82%AC", "list", "map");
    Arbitrary<String> mods = Arbitraries.of("", "*", ":1", ":2", ":3");
    Arbitrary<String> lits = Arbitraries.of("", "p/", "'", "\u20AC", "\uD83C\uDF09", "%20");
    return Combinators.combine(lits, ops, vnames, mods, lits)
      .as((l1, op, vn, m, l2) -> l1 + "{" + op + vn + m + "}" + l2);
  }

  @Provide
  Arbitrary<Map<String, Object>> varEnvs() {
    Arbitrary<String> vals = Arbitraries.of("", "abc", "a/b?c=1", "50%", "%2F", "\u20AC", "\uD83C\uDF09xy");
    return Combinators.combine(vals, vals, vals).as((v1, v2, v3) -> {
      Map<String, Object> env = new LinkedHashMap<>();
      env.put("a", v1);
      env.put("x.y", v2);
      env.put("%2F", v3);
      env.put("%61", v1);
      env.put("%E2%82%AC", v2);
      env.put("list", Arrays.asList("one", "", v1));
      Map<String, String> m = new LinkedHashMap<>();
      m.put("k1", v1);
      m.put("k/2", "");
      m.put("%20", "%2F");
      env.put("map", m);
      return env;
    });
  }

  @Provide
  Arbitrary<String> supplementaryStrings() {
    return Arbitraries.of(
      "\uD83C\uDF09",
      "\uD83C\uDF09a",
      "a\uD83C\uDF09b",
      "\uD83C\uDF09\uD83D\uDE00\uD83E\uDD16",
      "\u20AC\uD83C\uDF09\u20AC"
    );
  }

  private static String escape(String s) {
    StringBuilder sb = new StringBuilder();
    for (int i = 0; i < s.length(); i++) {
      char c = s.charAt(i);
      if (c >= 0x20 && c < 0x7F) sb.append(c);
      else sb.append(String.format("\\u%04X", (int) c));
    }
    return sb.toString();
  }
}
