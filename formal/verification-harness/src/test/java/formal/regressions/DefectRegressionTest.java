package formal.regressions;

import io.vertx.uritemplate.ExpandOptions;
import io.vertx.uritemplate.UriTemplate;
import io.vertx.uritemplate.Variables;
import org.junit.Test;

import java.util.*;

import static org.junit.Assert.*;

/**
 * Executable JUnit regression tests for all defects discovered during the
 * formal verification audit of Vert.x URI Template (commit 6d6aee1).
 */
public class DefectRegressionTest {

  @Test
  public void def001_bmpUcscharAndIprivateLiterals() {
    assertEquals("%E2%82%AC", UriTemplate.of("\u20AC").expandToString(Variables.variables()));
    assertEquals("http://server.com/currency/%E2%82%AC",
      UriTemplate.of("http://server.com/currency/\u20AC").expandToString(Variables.variables()));
    assertEquals("%EE%80%80", UriTemplate.of("\uE000").expandToString(Variables.variables()));
  }

  @Test
  public void def002_erratum6937SingleQuoteLiteral() {
    assertEquals("a'b", UriTemplate.of("a'b").expandToString(Variables.variables()));
  }

  @Test
  public void def003_emptyExpressionsRejectedAtParseTime() {
    String[] invalid = {"{}", "{+}", "{#}", "{.}", "{/}", "{;}", "{?}", "{&}"};
    for (String tmpl : invalid) {
      try {
        UriTemplate.of(tmpl);
        fail("Expected IllegalArgumentException for empty expression: " + tmpl);
      } catch (IllegalArgumentException expected) {
        // expected
      }
    }
  }

  @Test
  public void def004_prefixTruncationByUnicodeCodePoints() {
    Variables v = Variables.variables().set("s", "\uD83C\uDF09abc");
    assertEquals("%F0%9F%8C%89", UriTemplate.of("{s:1}").expandToString(v));
    assertEquals("%F0%9F%8C%89a", UriTemplate.of("{s:2}").expandToString(v));
    assertEquals("%F0%9F%8C%89ab", UriTemplate.of("{s:3}").expandToString(v));
  }

  @Test
  public void def005_unpairedSurrogateDoesNotCrashOrDropAdjacentChars() {
    Variables loneHi = Variables.variables().set("v", "\uD83C");
    try {
      String out = UriTemplate.of("{v}").expandToString(loneHi);
      assertFalse("Must not silently drop", out.isEmpty());
    } catch (IllegalArgumentException expected) {
      // clean rejection without StringIndexOutOfBoundsException
    }

    Variables loneHiA = Variables.variables().set("v", "\uD83Ca");
    try {
      String out = UriTemplate.of("{v}").expandToString(loneHiA);
      assertTrue("Must not silently drop 'a', got: " + out, out.contains("a"));
    } catch (IllegalArgumentException expected) {
      // clean rejection without silent loss of 'a'
    }
  }

  @Test
  public void def006_pctEncodedVarnamePreservedAndNoStaleLeak() {
    Variables v = Variables.variables()
      .set("%61", "fromPct61")
      .set("a", "fromA")
      .set("%2f", "lowerHex")
      .set("%E2%82%AC", "euro")
      .set("%F0%9F%8C%89", "bridge");

    assertEquals("?%61=fromPct61&a=fromA", UriTemplate.of("{?%61,a}").expandToString(v));
    assertEquals("?%2f=lowerHex", UriTemplate.of("{?%2f}").expandToString(v));
    assertEquals("?%E2%82%AC=euro&%F0%9F%8C%89=bridge",
      UriTemplate.of("{?%E2%82%AC,%F0%9F%8C%89}").expandToString(v));
  }

  @Test
  public void def007_nonExplodedMapWithPctEncodedVarnameNotDoubleEncoded() {
    Variables v = Variables.variables().set("%2F_map", Collections.singletonMap("k", "v"));
    assertEquals("?%2F_map=k,v", UriTemplate.of("{?%2F_map}").expandToString(v));
    assertEquals(";%2F_map=k,v", UriTemplate.of("{;%2F_map}").expandToString(v));
  }

  @Test
  public void def008_pathStyleExplodedMapEmptyValueOmitsEquals() {
    Map<String, String> m = new LinkedHashMap<>();
    m.put("k1", "");
    m.put("k2", "v2");
    Variables v = Variables.variables().set("m", m);
    assertEquals(";k1;k2=v2", UriTemplate.of("{;m*}").expandToString(v));
    assertEquals("?k1=&k2=v2", UriTemplate.of("{?m*}").expandToString(v));
  }

  @Test
  public void def009_reservedAndFragmentExplodedMapKeyAllowsPctEncoded() {
    Variables v = Variables.variables().set("m", Collections.singletonMap("%20", "%2F"));
    assertEquals("%20=%2F", UriTemplate.of("{+m*}").expandToString(v));
    assertEquals("#%20=%2F", UriTemplate.of("{#m*}").expandToString(v));
  }

  @Test
  public void def010_nullMembersInListAndMapAreUndefined() {
    Variables v = Variables.variables()
      .set("list", Arrays.asList("a", null, "b"))
      .set("allNullList", Arrays.asList((String) null))
      .set("map", new LinkedHashMap<String, String>() {{ put("k1", null); put("k2", "v2"); }})
      .set("allNullMap", Collections.singletonMap("k1", (String) null));

    assertEquals("a,b", UriTemplate.of("{list}").expandToString(v));
    assertEquals("", UriTemplate.of("{allNullList}").expandToString(v));
    assertEquals("k2,v2", UriTemplate.of("{map}").expandToString(v));
    assertEquals("", UriTemplate.of("{allNullMap}").expandToString(v));
  }

  @Test
  public void def012_nullTemplateRejectedWithIAE() {
    try {
      UriTemplate.of(null);
      fail("Expected IllegalArgumentException for null template");
    } catch (IllegalArgumentException expected) {
      // expected
    }
  }
}
