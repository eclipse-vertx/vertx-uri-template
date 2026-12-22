/*
 * Copyright (c) 2011-2022 Contributors to the Eclipse Foundation
 *
 * This program and the accompanying materials are made available under the
 * terms of the Eclipse Public License 2.0 which is available at
 * http://www.eclipse.org/legal/epl-2.0, or the Apache License, Version 2.0
 * which is available at https://www.apache.org/licenses/LICENSE-2.0.
 *
 * SPDX-License-Identifier: EPL-2.0 OR Apache-2.0
 */
package io.vertx.tests.uritemplate;

import io.vertx.uritemplate.UriTemplate;
import io.vertx.uritemplate.Variables;
import io.vertx.uritemplate.impl.UriTemplateImpl;
import org.junit.Test;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.fail;

public class UriTemplateTest {

  @Test
  public void testParseURITemplate() {
    new UriTemplateImpl.Parser().parseURITemplate("http://example.org/~{username}/");
  }

  @Test
  public void testParseLiteral() {
    UriTemplateImpl.Parser parser = new UriTemplateImpl.Parser();
    assertEquals(3, parser.parseLiterals("foo", 0));
    assertEquals(2, parser.parseLiterals("\ud83c\udf09", 0));
    assertEquals("%F0%9F%8C%89", parser.literals.toString());
  }

  @Test
  public void testParseExpression() {
    assertEquals(0, new UriTemplateImpl.Parser().parseExpression("{", 0));
    assertEquals(0, new UriTemplateImpl.Parser().parseExpression("{}", 0));
    assertEquals(3, new UriTemplateImpl.Parser().parseExpression("{A}", 0));
    assertEquals(5, new UriTemplateImpl.Parser().parseExpression("{A,B}", 0));
    assertEquals(0, new UriTemplateImpl.Parser().parseExpression("{A,}", 0));
    assertEquals(4, new UriTemplateImpl.Parser().parseExpression("{#A}", 0));
  }

  @Test
  public void testVariableList() {
    assertEquals(1, new UriTemplateImpl.Parser().parseVariableList("A", 0));
    assertEquals(2, new UriTemplateImpl.Parser().parseVariableList("AB", 0));
    assertEquals(4, new UriTemplateImpl.Parser().parseVariableList("AB,C", 0));
    assertEquals(4, new UriTemplateImpl.Parser().parseVariableList("AB,C,", 0));
    assertEquals(6, new UriTemplateImpl.Parser().parseVariableList("AB,C,D", 0));
    assertEquals(6, new UriTemplateImpl.Parser().parseVariableList("AB,C,D}", 0));
    assertEquals(8, new UriTemplateImpl.Parser().parseVariableList("AB,C,D:1.", 0));
  }

  @Test
  public void testParseVarspec() {
    UriTemplateImpl.Parser parser = new UriTemplateImpl.Parser();
    assertEquals(3, parser.parseVarspec("A:1", 0));
    assertEquals("A", parser.varspec.varname);
    assertEquals(1, parser.varspec.maxLength);
    assertEquals(4, parser.parseVarspec("A:12", 0));
    assertEquals("A", parser.varspec.varname);
    assertEquals(12, parser.varspec.maxLength);
    assertEquals(4, parser.parseVarspec("AB:1", 0));
    assertEquals("AB", parser.varspec.varname);
    assertEquals(1, parser.varspec.maxLength);
    assertEquals(5, parser.parseVarspec("A.B:1", 0));
    assertEquals("A.B", parser.varspec.varname);
    assertEquals(1, parser.varspec.maxLength);
    assertEquals(4, parser.parseVarspec("AB:1}", 0));
    assertEquals("AB", parser.varspec.varname);
    assertEquals(1, parser.varspec.maxLength);
    assertEquals(3, parser.parseVarspec("A:1.", 0));
    assertEquals("A", parser.varspec.varname);
    assertEquals(1, parser.varspec.maxLength);
    assertEquals(12, parser.parseVarspec("%2F%E2%82%AC", 0));
    assertEquals("%2F%E2%82%AC", parser.varspec.varname);
    assertEquals("/\u20AC", parser.varspec.decoded);
    assertEquals(-1, parser.varspec.maxLength);
  }

  @Test
  public void testParseVarchar() {
    assertEquals(1, new UriTemplateImpl.Parser().parseVarname("A", 0));
    assertEquals(2, new UriTemplateImpl.Parser().parseVarname("AB", 0));
    assertEquals(3, new UriTemplateImpl.Parser().parseVarname("A.B", 0));
    assertEquals(2, new UriTemplateImpl.Parser().parseVarname("AB}", 0));
    assertEquals(1, new UriTemplateImpl.Parser().parseVarname("A.", 0));
  }

  @Test
  public void testModifierLevel4() {
    assertEquals(0, new UriTemplateImpl.Parser().parseModifierLevel4(":0", 0));
    assertEquals(2, new UriTemplateImpl.Parser().parseModifierLevel4(":1", 0));
    assertEquals(3, new UriTemplateImpl.Parser().parseModifierLevel4(":12", 0));
    assertEquals(4, new UriTemplateImpl.Parser().parseModifierLevel4(":123", 0));
    assertEquals(5, new UriTemplateImpl.Parser().parseModifierLevel4(":1234", 0));
    assertEquals(5, new UriTemplateImpl.Parser().parseModifierLevel4(":12345", 0));
    assertEquals(1, new UriTemplateImpl.Parser().parseModifierLevel4("*", 0));
  }

  @Test
  public void testParsePrefix() {
    assertEquals(0, new UriTemplateImpl.Parser().parsePrefixModifier(":0", 0));
    assertEquals(2, new UriTemplateImpl.Parser().parsePrefixModifier(":1", 0));
    assertEquals(3, new UriTemplateImpl.Parser().parsePrefixModifier(":12", 0));
    assertEquals(4, new UriTemplateImpl.Parser().parsePrefixModifier(":123", 0));
    assertEquals(5, new UriTemplateImpl.Parser().parsePrefixModifier(":1234", 0));
    assertEquals(5, new UriTemplateImpl.Parser().parsePrefixModifier(":12345", 0));
  }

  @Test
  public void testParseMaxLength() {
    assertEquals(0, new UriTemplateImpl.Parser().parseMaxLength("0", 0));
    assertEquals(1, new UriTemplateImpl.Parser().parseMaxLength("1", 0));
    assertEquals(2, new UriTemplateImpl.Parser().parseMaxLength("12", 0));
    assertEquals(3, new UriTemplateImpl.Parser().parseMaxLength("123", 0));
    assertEquals(4, new UriTemplateImpl.Parser().parseMaxLength("1234", 0));
    assertEquals(4, new UriTemplateImpl.Parser().parseMaxLength("12345", 0));
  }

  @Test
  public void testOpReserved() {
    assertInvalidTemplate("{!test}");
  }

  private static void assertInvalidTemplate(String template) {
    try {
      UriTemplate.of(template);
      fail("Was expecting " + template + " to fail");
    } catch (Exception ignore) {
      // Expected
    }
  }

  @Test
  public void literalsAcceptValidCharacters() {
    assertEquals("%E2%82%AC", UriTemplate.of("\u20AC").expandToString(Variables.variables()));
    assertEquals("%EE%80%80", UriTemplate.of("\uE000").expandToString(Variables.variables()));
    assertEquals("a'b", UriTemplate.of("a'b").expandToString(Variables.variables()));
  }

  @Test
  public void testErratum6937SingleQuoteLiterals() {
    Variables vars = Variables.variables().set("id", "42");
    assertEquals("'", UriTemplate.of("'").expandToString(vars));
    assertEquals("a'b", UriTemplate.of("a'b").expandToString(vars));
    assertEquals("'''", UriTemplate.of("'''").expandToString(vars));
    assertEquals("/users/o'brien/42", UriTemplate.of("/users/o'brien/{id}").expandToString(vars));
  }

  @Test
  public void testBmpUcscharAndIprivateBoundaries() {
    Variables empty = Variables.variables();
    // ucschar range 1: U+00A0 .. U+D7FF
    assertEquals("%C2%A0", UriTemplate.of("\u00A0").expandToString(empty));
    assertEquals("%ED%9F%BF", UriTemplate.of("\uD7FF").expandToString(empty));
    // iprivate BMP range: U+E000 .. U+F8FF
    assertEquals("%EE%80%80", UriTemplate.of("\uE000").expandToString(empty));
    assertEquals("%EF%A3%BF", UriTemplate.of("\uF8FF").expandToString(empty));
    // ucschar range 2: U+F900 .. U+FDCF
    assertEquals("%EF%A4%80", UriTemplate.of("\uF900").expandToString(empty));
    assertEquals("%EF%B7%8F", UriTemplate.of("\uFDCF").expandToString(empty));
    // ucschar range 3: U+FDF0 .. U+FFEF
    assertEquals("%EF%B7%B0", UriTemplate.of("\uFDF0").expandToString(empty));
    assertEquals("%EF%BF%AF", UriTemplate.of("\uFFEF").expandToString(empty));
  }

  @Test
  public void testBmpWorldScriptsAsLiterals() {
    Variables empty = Variables.variables();
    assertEquals("http://server.com/currency/%E2%82%AC", UriTemplate.of("http://server.com/currency/€").expandToString(empty));
    assertEquals("%E2%82%AC", UriTemplate.of("\u20AC").expandToString(empty));          // €
    assertEquals("caf%C3%A9", UriTemplate.of("caf\u00E9").expandToString(empty));     // café
    assertEquals("%E0%AE%85", UriTemplate.of("\u0B85").expandToString(empty));        // Tamil அ
    assertEquals("%E0%AE%A4%E0%AE%AE%E0%AE%BF%E0%AE%B4%E0%AF%8D",
      UriTemplate.of("தமிழ்").expandToString(empty));                                 // Tamil தமிழ்
    assertEquals("%E6%97%A5%E6%9C%AC%E8%AA%9E",
      UriTemplate.of("日本語").expandToString(empty));                                // Japanese
    assertEquals("%CE%A9", UriTemplate.of("\u03A9").expandToString(empty));           // Greek Ω
    assertEquals("%D0%BF%D1%80%D0%B8%D0%B2%D0%B5%D1%82",
      UriTemplate.of("привет").expandToString(empty));                                // Cyrillic
    assertEquals("%ED%95%9C%EA%B8%80",
      UriTemplate.of("한글").expandToString(empty));                                  // Hangul
  }

  @Test
  public void testMixedLiteralsExpressionsAndPctEncoded() {
    Variables vars = Variables.variables().set("id", "7").set("q", "hello");
    assertEquals(
      "/o'brien/%E2%82%AC/%E0%AE%A4%E0%AE%AE%E0%AE%BF%E0%AE%B4%E0%AF%8D/%20/7?q=hello",
      UriTemplate.of("/o'brien/\u20AC/தமிழ்/%20/{id}{?q}").expandToString(vars)
    );
  }

  @Test
  public void testInvalidLiteralsStillRejected() {
    String[] invalid = new String[] {
      " ", "\"", "<", ">", "\\", "^", "`", "|",
      "\u0000", "\u001F", "\u007F", "\u009F", // control chars
      "\uFDD0", "\uFDEF", "\uFFFE", "\uFFFF", // BMP noncharacters
      "\uD800", "\uDC00", "\uD83C"            // unpaired surrogates
    };
    for (String s : invalid) {
      assertInvalidTemplate(s);
    }
  }

  @Test
  public void testSupplementaryUcscharAndIprivateStillAccepted() {
    Variables empty = Variables.variables();
    assertEquals("%F0%9F%8C%89", UriTemplate.of("\uD83C\uDF09").expandToString(empty)); // 🌉 U+1F309
    assertEquals("%F3%B0%80%80", UriTemplate.of(new String(Character.toChars(0xF0000))).expandToString(empty));
    assertEquals("%F4%8F%BF%BD", UriTemplate.of(new String(Character.toChars(0x10FFFD))).expandToString(empty));
  }

  @Test
  public void emptyExpressionIsRejectedAtParseTime() {
    for (String template : new String[] { "{}", "{+}", "{#}", "{.}", "{/}", "{;}", "{?}", "{&}" }) {
      try {
        UriTemplate.of(template);
        fail("Expected IllegalArgumentException for " + template);
      } catch (IllegalArgumentException expected) {
      }
    }
  }

  @Test
  public void nullTemplateIsRejectedWithIllegalArgumentException() {
    try {
      UriTemplate.of(null);
      fail("Expected IllegalArgumentException for null template");
    } catch (IllegalArgumentException expected) {
    }
  }
}
