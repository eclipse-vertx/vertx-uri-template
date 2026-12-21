/*
 * Copyright (c) 2011-2026 Contributors to the Eclipse Foundation
 *
 * This program and the accompanying materials are made available under the
 * terms of the Eclipse Public License 2.0 which is available at
 * http://www.eclipse.org/legal/epl-2.0, or the Apache License, Version 2.0
 * which is available at https://www.apache.org/licenses/LICENSE-2.0.
 *
 * SPDX-License-Identifier: EPL-2.0 OR Apache-2.0
 */
package io.vertx.tests.uritemplate;

import io.vertx.core.json.JsonArray;
import io.vertx.core.json.JsonObject;
import io.vertx.uritemplate.UriTemplate;
import io.vertx.uritemplate.Variables;
import io.vertx.uritemplate.impl.UriTemplateImpl;
import org.junit.Test;

import java.lang.reflect.Field;
import java.lang.reflect.Modifier;
import java.util.Arrays;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.Map;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;
import static org.junit.Assert.fail;

/**
 * Regression tests for defects DEF-001 through DEF-012 discovered during the
 * RFC 6570 / UTF-16 / JMM audit of vertx-uri-template.
 */
public class FormalAuditRegressionTest {

  @Test
  public void def001_bmpUcscharAndIprivateLiterals() {
    assertEquals("%E2%82%AC", UriTemplate.of("\u20AC").expandToString(Variables.variables()));
    assertEquals("http://server.com/currency/%E2%82%AC",
      UriTemplate.of("http://server.com/currency/\u20AC").expandToString(Variables.variables()));
    assertEquals("%EE%80%80", UriTemplate.of("\uE000").expandToString(Variables.variables()));
  }

  @Test
  public void def002_erratum6937SingleQuoteLiteral() {
    assertEquals("'", UriTemplate.of("'").expandToString(Variables.variables()));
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
    try {
      UriTemplate.of("{a,}");
      fail("Expected IllegalArgumentException for trailing comma");
    } catch (IllegalArgumentException expected) {
      // expected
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
  public void prefixPreservesEncodedCharacters() {
    Variables v = Variables.variables().set("s", "%E2%82%ACabc");
    assertEquals("%E2%82%AC", UriTemplate.of("{+s:1}").expandToString(v));
    assertEquals("%25E2%2582%25AC", UriTemplate.of("{s:1}").expandToString(v));
    v.set("s", "a%2f%F0%9F%8C%89b");
    assertEquals("#a%2f%F0%9F%8C%89", UriTemplate.of("{#s:3}").expandToString(v));
    v.set("s", "%xy");
    assertEquals("%25x", UriTemplate.of("{+s:2}").expandToString(v));
  }

  @Test
  public void def005_unpairedSurrogatesRejectedCleanly() {
    String[] malformedValues = {"\uD83C", "\uDF09", "\uD83Ca", "a\uDF09"};
    for (String val : malformedValues) {
      try {
        UriTemplate.of("{v}").expandToString(Variables.variables().set("v", val));
        fail("Expected IllegalArgumentException for malformed UTF-16 value");
      } catch (IllegalArgumentException expected) {
        // expected
      }
      try {
        UriTemplate.of(val);
        fail("Expected IllegalArgumentException for malformed UTF-16 template");
      } catch (IllegalArgumentException expected) {
        // expected
      }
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

    UriTemplateImpl.Parser parser = new UriTemplateImpl.Parser();
    assertEquals(12, parser.parseVarspec("%F0%9F%8C%89", 0));
    assertEquals("\uD83C\uDF09", parser.varspec.decoded);
    assertEquals("%F0%9F%8C%89", parser.varspec.varname);

    // Truncated / malformed UTF-8 pct-encoded varnames remain syntactically valid per RFC 6570 §2.3
    assertEquals("?%E2%82=v", UriTemplate.of("{?%E2%82}").expandToString(Variables.variables().set("%E2%82", "v")));
    assertEquals("?%FF=v", UriTemplate.of("{?%FF}").expandToString(Variables.variables().set("%FF", "v")));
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
    assertEquals("k1,k2=v2", UriTemplate.of("{m*}").expandToString(v));
    assertEquals("k1,k2=v2", UriTemplate.of("{+m*}").expandToString(v));
    assertEquals("#k1,k2=v2", UriTemplate.of("{#m*}").expandToString(v));
    assertEquals("/k1/k2=v2", UriTemplate.of("{/m*}").expandToString(v));
    assertEquals(".k1.k2=v2", UriTemplate.of("{.m*}").expandToString(v));
    assertEquals(";k1;k2=v2", UriTemplate.of("{;m*}").expandToString(v));
    assertEquals("?k1=&k2=v2", UriTemplate.of("{?m*}").expandToString(v));
    assertEquals("&k1=&k2=v2", UriTemplate.of("{&m*}").expandToString(v));
  }

  @Test
  public void def009_reservedAndFragmentExplodedMapKeyAllowsPctEncoded() {
    Variables v = Variables.variables().set("m", Collections.singletonMap("%20", "%2F"));
    assertEquals("%20=%2F", UriTemplate.of("{+m*}").expandToString(v));
    assertEquals("#%20=%2F", UriTemplate.of("{#m*}").expandToString(v));
  }

  @Test
  public void def010_nullMembersInListAndMapAreUndefined() {
    Map<String, String> map = new LinkedHashMap<>();
    map.put("k1", null);
    map.put("k2", "v2");

    Variables v = Variables.variables()
      .set("list", Arrays.asList("a", null, "b"))
      .set("allNullList", Collections.singletonList((String) null))
      .set("map", map)
      .set("allNullMap", Collections.singletonMap("k1", (String) null));

    assertEquals("a,b", UriTemplate.of("{list}").expandToString(v));
    assertEquals("a,b", UriTemplate.of("{list*}").expandToString(v));
    assertEquals("", UriTemplate.of("{allNullList}").expandToString(v));
    assertEquals("k2,v2", UriTemplate.of("{map}").expandToString(v));
    assertEquals(";k2=v2", UriTemplate.of("{;map*}").expandToString(v));
    assertEquals("?k2=v2", UriTemplate.of("{?map*}").expandToString(v));
    assertEquals("", UriTemplate.of("{allNullMap}").expandToString(v));

    JsonObject json = new JsonObject()
      .put("jList", new JsonArray().add("x").addNull().add("y"))
      .put("jMap", new JsonObject().putNull("n").put("k", "v"));
    Variables fromJson = Variables.variables(json);
    assertEquals("x,y", UriTemplate.of("{jList}").expandToString(fromJson));
    assertEquals("k,v", UriTemplate.of("{jMap}").expandToString(fromJson));
  }

  @Test
  public void def012_nullTemplateAndLongInvalidPctChain() {
    try {
      UriTemplate.of(null);
      fail("Expected IllegalArgumentException for null template");
    } catch (IllegalArgumentException expected) {
      // expected
    }

    StringBuilder sb = new StringBuilder();
    for (int i = 0; i < 4000; i++) {
      sb.append("%FF");
    }
    String longPct = sb.toString();
    assertEquals(longPct.length(), new UriTemplateImpl.Parser().parseVarname(longPct, 0));
    assertEquals(longPct, UriTemplate.of(longPct).expandToString(Variables.variables()));
  }

  @Test
  public void def011_astFieldsFinalAndUnmodifiable() {
    Class<?>[] astClasses = new Class<?>[] {
      UriTemplateImpl.class,
      UriTemplateImpl.Literals.class,
      UriTemplateImpl.Expression.class,
      UriTemplateImpl.Varspec.class,
      UriTemplateImpl.Operator.class,
      UriTemplateImpl.SOperator.class
    };
    for (Class<?> cls : astClasses) {
      for (Field field : cls.getDeclaredFields()) {
        if (!Modifier.isStatic(field.getModifiers()) && !field.isSynthetic()) {
          assertTrue(
            cls.getSimpleName() + "." + field.getName() + " must be final for JMM §17.5 safe publication",
            Modifier.isFinal(field.getModifiers())
          );
        }
      }
    }
  }

  @Test
  public void variablesImplTypeChecksThrowClassCastException() {
    Variables v = Variables.variables()
      .set("str", "hello")
      .set("list", Collections.singletonList("x"))
      .set("map", Collections.singletonMap("k", "v"));

    try {
      v.getSingle("list");
      fail("Expected ClassCastException");
    } catch (ClassCastException expected) {
      // expected
    }
    try {
      v.getList("str");
      fail("Expected ClassCastException");
    } catch (ClassCastException expected) {
      // expected
    }
    try {
      v.getMap("str");
      fail("Expected ClassCastException");
    } catch (ClassCastException expected) {
      // expected
    }
  }
}
