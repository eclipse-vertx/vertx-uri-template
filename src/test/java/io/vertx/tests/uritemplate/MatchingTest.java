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

import io.vertx.uritemplate.UriTemplate;
import io.vertx.uritemplate.Variables;
import org.junit.Test;

import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.Map;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;
import static org.junit.Assert.fail;

public class MatchingTest {

  @Test
  public void testSimpleStringMatching() {
    UriTemplate template = UriTemplate.of("https://example.com/hotels/{hotel}/bookings/{booking}");

    assertTrue(template.matches("https://example.com/hotels/1/bookings/42"));
    Map<String, String> expected = new LinkedHashMap<>();
    expected.put("hotel", "1");
    expected.put("booking", "42");
    assertEquals(expected, template.match("https://example.com/hotels/1/bookings/42"));

    // All unreserved characters are allowed
    assertTrue(template.matches("https://example.com/hotels/hotel-1_a.b~c/bookings/B09"));

    // Literal dots and structure must match literally; '/' cannot cross simple expression
    assertFalse(template.matches("https://exampleXcom/hotels/1/bookings/42"));
    assertFalse(template.matches("https://example.com/hotels/1/bookings"));
    assertFalse(template.matches("https://example.com/hotels/1/2/bookings/42"));
    assertFalse(template.matches("https://example.com/hotels/my hotel/bookings/42"));
    assertEquals(Collections.emptyMap(), template.match("https://example.com/hotels/1/bookings"));

    // A simple expression can expand to an empty string
    assertTrue(template.matches("https://example.com/hotels//bookings/42"));
    Map<String, String> emptyHotel = new LinkedHashMap<>();
    emptyHotel.put("hotel", "");
    emptyHotel.put("booking", "42");
    assertEquals(emptyHotel, template.match("https://example.com/hotels//bookings/42"));

    // Null input
    assertFalse(template.matches(null));
    assertEquals(Collections.emptyMap(), template.match(null));
  }

  @Test
  public void testLiteralsOnlyAndEmptyTemplate() {
    UriTemplate empty = UriTemplate.of("");
    assertTrue(empty.matches(""));
    assertEquals(Collections.emptyMap(), empty.match(""));
    assertFalse(empty.matches("a"));

    UriTemplate template = UriTemplate.of("https://example.com/a+b(c)[d]?x=1");
    assertTrue(template.matches("https://example.com/a+b(c)[d]?x=1"));
    assertEquals(Collections.emptyMap(), template.match("https://example.com/a+b(c)[d]?x=1"));
    assertFalse(template.matches("https://example.com/other"));
    assertEquals(Collections.emptyMap(), template.match("https://example.com/other"));

    UriTemplate unicodeLiteral = UriTemplate.of("http://server.com/currency/\ud83c\udf09");
    assertTrue(unicodeLiteral.matches("http://server.com/currency/%F0%9F%8C%89"));
  }

  @Test
  public void testPercentDecoding() {
    UriTemplate template = UriTemplate.of("https://example.com/hotels/{hotel}/files/{file}");
    String uri = "https://example.com/hotels/Grand%20Plaza%2fWest/files/a%2Bb%20%E2%82%AC%F0%9F%8C%89";

    assertTrue(template.matches(uri));
    Map<String, String> matched = template.match(uri);
    assertEquals("Grand Plaza/West", matched.get("hotel"));
    assertEquals("a+b \u20AC\ud83c\udf09", matched.get("file"));

    // '+' in reserved expansion stays '+', not converted to space
    UriTemplate reserved = UriTemplate.of("https://example.com/{+query}");
    assertEquals(Collections.singletonMap("query", "a+b c"), reserved.match("https://example.com/a+b%20c"));

    // Invalid UTF-8 bytes or malformed percent sequences must not match
    assertFalse(template.matches("https://example.com/hotels/%FF/files/test"));
    assertEquals(Collections.emptyMap(), template.match("https://example.com/hotels/%FF/files/test"));
    assertFalse(template.matches("https://example.com/hotels/%C3%28/files/test"));
    assertFalse(template.matches("https://example.com/hotels/%ZZ/files/test"));
    assertFalse(template.matches("https://example.com/hotels/%2/files/test"));
  }

  @Test
  public void testReservedExpansionMatching() {
    UriTemplate trailing = UriTemplate.of("https://example.com/{+path}");
    assertTrue(trailing.matches("https://example.com/a/b/c?x=1&y=2"));
    assertEquals(Collections.singletonMap("path", "a/b/c?x=1&y=2"), trailing.match("https://example.com/a/b/c?x=1&y=2"));
    assertTrue(trailing.matches("https://example.com/"));
    assertEquals(Collections.singletonMap("path", ""), trailing.match("https://example.com/"));

    UriTemplate bounded = UriTemplate.of("https://example.com/{+path}/here");
    assertTrue(bounded.matches("https://example.com/foo/bar/here"));
    assertEquals(Collections.singletonMap("path", "foo/bar"), bounded.match("https://example.com/foo/bar/here"));
    assertTrue(bounded.matches("https://example.com//here"));
    assertEquals(Collections.singletonMap("path", ""), bounded.match("https://example.com//here"));
    assertFalse(bounded.matches("https://example.com/foo/bar/there"));
  }

  @Test
  public void testFragmentExpansionMatching() {
    UriTemplate fragment = UriTemplate.of("https://example.com/page{#section}");
    assertTrue(fragment.matches("https://example.com/page#intro"));
    assertEquals(Collections.singletonMap("section", "intro"), fragment.match("https://example.com/page#intro"));
    assertTrue(fragment.matches("https://example.com/page#/foo/bar?x=1"));
    assertEquals(Collections.singletonMap("section", "/foo/bar?x=1"), fragment.match("https://example.com/page#/foo/bar?x=1"));
    assertTrue(fragment.matches("https://example.com/page#"));
    assertEquals(Collections.singletonMap("section", ""), fragment.match("https://example.com/page#"));
    assertFalse(fragment.matches("https://example.com/page"));
  }

  @Test
  public void testLiteralPercentEncodingNormalization() {
    UriTemplate encodedReserved = UriTemplate.of("https://example.com/a%2fb");
    assertTrue(encodedReserved.matches("https://example.com/a%2Fb"));
    assertTrue(encodedReserved.matches("https://example.com/a%2fb"));
    assertFalse(encodedReserved.matches("https://example.com/a/b"));

    UriTemplate unreserved = UriTemplate.of("https://example.com/a%7eb");
    assertTrue(unreserved.matches("https://example.com/a~b"));
    assertTrue(unreserved.matches("https://example.com/a%7Eb"));
    assertTrue(unreserved.matches("https://example.com/a%7eb"));
  }

  @Test
  public void testRepeatedVariablesPercentVarnameAndRoundTrip() {
    UriTemplate duplicate = UriTemplate.of("https://example.com/{id}/items/{id}");
    assertEquals(Collections.singletonMap("id", "42"), duplicate.match("https://example.com/42/items/42"));
    assertFalse(duplicate.matches("https://example.com/42/items/99"));
    assertEquals(Collections.emptyMap(), duplicate.match("https://example.com/42/items/99"));

    UriTemplate pctVar = UriTemplate.of("https://example.com/{%2F}");
    assertEquals(Collections.singletonMap("%2F", "a/b"), pctVar.match("https://example.com/a%2Fb"));

    UriTemplate roundTrip = UriTemplate.of("https://example.com/hotels/{hotel}/bookings/{booking}/{+extra}");
    Variables vars = Variables.variables()
      .set("hotel", "Grand Hotel & Spa")
      .set("booking", "B/100")
      .set("extra", "info/details?lang=en");
    String expanded = roundTrip.expandToString(vars);
    Map<String, String> matched = roundTrip.match(expanded);
    assertEquals("Grand Hotel & Spa", matched.get("hotel"));
    assertEquals("B/100", matched.get("booking"));
    assertEquals("info/details?lang=en", matched.get("extra"));
  }

  @Test
  public void testReturnedMapIsUnmodifiable() {
    UriTemplate template = UriTemplate.of("https://example.com/{id}");
    Map<String, String> matched = template.match("https://example.com/1");
    try {
      matched.put("other", "value");
      fail("Expected unmodifiable map");
    } catch (UnsupportedOperationException expected) {
      // Expected
    }
  }

  @Test
  public void testUnsupportedMatchingTemplates() {
    assertUnsupportedMatch("{a,b}", "1,2");
    assertUnsupportedMatch("{.ext}", ".json");
    assertUnsupportedMatch("{/seg}", "/one");
    assertUnsupportedMatch("{;param}", ";param=1");
    assertUnsupportedMatch("{?query}", "?query=1");
    assertUnsupportedMatch("{&cont}", "&cont=1");
    assertUnsupportedMatch("{var:3}", "abc");
    assertUnsupportedMatch("{list*}", "a,b");
  }

  private static void assertUnsupportedMatch(String templateStr, String uri) {
    UriTemplate template = UriTemplate.of(templateStr);
    try {
      template.match(uri);
      fail("Expected UnsupportedOperationException for " + templateStr);
    } catch (UnsupportedOperationException expected) {
      // Expected
    }
    try {
      template.matches(uri);
      fail("Expected UnsupportedOperationException for " + templateStr);
    } catch (UnsupportedOperationException expected) {
      // Expected
    }
  }
}
