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

package io.vertx.uritemplate.impl;

import io.netty.util.collection.CharObjectHashMap;
import io.netty.util.collection.CharObjectMap;
import io.vertx.uritemplate.ExpandOptions;
import io.vertx.uritemplate.UriTemplate;
import io.vertx.uritemplate.Variables;

import java.nio.ByteBuffer;
import java.nio.CharBuffer;
import java.nio.charset.CharsetDecoder;
import java.nio.charset.CoderResult;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.NoSuchElementException;

import static io.vertx.uritemplate.impl.UriTemplateImpl.Parser.isHEXDIG;

public class UriTemplateImpl implements UriTemplate {

  // ===== Normative RFC model predicates and local reference functions =====

  // Unicode UTF-16 surrogate ranges; RFC 3629 §§3–4 excludes surrogate code points.
  //@ public normal_behavior
  //@   assignable \nothing;
  //@   ensures \result <==> (0xD800 <= ch && ch <= 0xDBFF);
  //@ model public static pure boolean isRfc3629HighSurrogate(char ch) {
  //@   return 0xD800 <= ch && ch <= 0xDBFF;
  //@ }

  //@ public normal_behavior
  //@   assignable \nothing;
  //@   ensures \result <==> (0xDC00 <= ch && ch <= 0xDFFF);
  //@ model public static pure boolean isRfc3629LowSurrogate(char ch) {
  //@   return 0xDC00 <= ch && ch <= 0xDFFF;
  //@ }

  //@ public normal_behavior
  //@   assignable \nothing;
  //@   ensures \result <==> (0xD800 <= ch && ch <= 0xDFFF);
  //@ model public static pure boolean isRfc3629Surrogate(char ch) {
  //@   return 0xD800 <= ch && ch <= 0xDFFF;
  //@ }

  //@ public normal_behavior
  //@   assignable \nothing;
  //@   ensures \result <==> (isRfc3629HighSurrogate(hi) && isRfc3629LowSurrogate(lo));
  //@ model public static pure boolean isRfc3629ValidPair(char hi, char lo) {
  //@   return isRfc3629HighSurrogate(hi) && isRfc3629LowSurrogate(lo);
  //@ }

  // RFC 6570 §2.1 and verified erratum 6937.
  //@ public normal_behavior
  //@   assignable \nothing;
  //@   ensures \result <==> (ch == 0x21 || (0x23 <= ch && ch <= 0x24) || (0x26 <= ch && ch <= 0x3B) || ch ==
  //@       0x3D || (0x3F <= ch && ch <= 0x5B) || ch == 0x5D || ch == 0x5F || (0x61 <= ch && ch <= 0x7A) || ch
  //@       == 0x7E);
  //@ model public static pure boolean isRfc6570AsciiLiteral(char ch) {
  //@   return ch == 0x21 || (0x23 <= ch && ch <= 0x24) || (0x26 <= ch && ch <= 0x3B) || ch == 0x3D || (0x3F <=
  //@       ch && ch <= 0x5B) || ch == 0x5D || ch == 0x5F || (0x61 <= ch && ch <= 0x7A) || ch == 0x7E;
  //@ }

  // RFC 3987 §2.2: iprivate.
  //@ public normal_behavior
  //@   assignable \nothing;
  //@   ensures \result <==> ((0xE000 <= cp && cp <= 0xF8FF) || (0xF0000 <= cp && cp <= 0xFFFFD) || (0x100000 <=
  //@       cp && cp <= 0x10FFFD));
  //@ model public static pure boolean isRfc6570Iprivate(int cp) {
  //@   return (0xE000 <= cp && cp <= 0xF8FF) || (0xF0000 <= cp && cp <= 0xFFFFD) || (0x100000 <= cp && cp <=
  //@       0x10FFFD);
  //@ }

  // RFC 3987 §2.2: ucschar.
  //@ public normal_behavior
  //@   assignable \nothing;
  //@   ensures \result <==> ((0xA0 <= cp && cp <= 0xD7FF) || (0xF900 <= cp && cp <= 0xFDCF) || (0xFDF0 <= cp &&
  //@       cp <= 0xFFEF) || (0x10000 <= cp && cp <= 0x1FFFD) || (0x20000 <= cp && cp <= 0x2FFFD) || (0x30000 <=
  //@       cp && cp <= 0x3FFFD) || (0x40000 <= cp && cp <= 0x4FFFD) || (0x50000 <= cp && cp <= 0x5FFFD) ||
  //@       (0x60000 <= cp && cp <= 0x6FFFD) || (0x70000 <= cp && cp <= 0x7FFFD) || (0x80000 <= cp && cp <=
  //@       0x8FFFD) || (0x90000 <= cp && cp <= 0x9FFFD) || (0xA0000 <= cp && cp <= 0xAFFFD) || (0xB0000 <= cp
  //@       && cp <= 0xBFFFD) || (0xC0000 <= cp && cp <= 0xCFFFD) || (0xD0000 <= cp && cp <= 0xDFFFD) ||
  //@       (0xE1000 <= cp && cp <= 0xEFFFD));
  //@ model public static pure boolean isRfc6570Ucschar(int cp) {
  //@   return (0xA0 <= cp && cp <= 0xD7FF) || (0xF900 <= cp && cp <= 0xFDCF) || (0xFDF0 <= cp && cp <= 0xFFEF)
  //@       || (0x10000 <= cp && cp <= 0x1FFFD) || (0x20000 <= cp && cp <= 0x2FFFD) || (0x30000 <= cp && cp <=
  //@       0x3FFFD) || (0x40000 <= cp && cp <= 0x4FFFD) || (0x50000 <= cp && cp <= 0x5FFFD) || (0x60000 <= cp
  //@       && cp <= 0x6FFFD) || (0x70000 <= cp && cp <= 0x7FFFD) || (0x80000 <= cp && cp <= 0x8FFFD) ||
  //@       (0x90000 <= cp && cp <= 0x9FFFD) || (0xA0000 <= cp && cp <= 0xAFFFD) || (0xB0000 <= cp && cp <=
  //@       0xBFFFD) || (0xC0000 <= cp && cp <= 0xCFFFD) || (0xD0000 <= cp && cp <= 0xDFFFD) || (0xE1000 <= cp
  //@       && cp <= 0xEFFFD);
  //@ }

  // RFC 6570 §1.5 and RFC 3986 §2.1.
  //@ public normal_behavior
  //@   assignable \nothing;
  //@   ensures \result <==> (('0' <= ch && ch <= '9') || ('A' <= ch && ch <= 'F') || ('a' <= ch && ch <= 'f'));
  //@ model public static pure boolean isRfc6570HexDig(char ch) {
  //@   return ('0' <= ch && ch <= '9') || ('A' <= ch && ch <= 'F') || ('a' <= ch && ch <= 'f');
  //@ }

  //@ public normal_behavior
  //@   assignable \nothing;
  //@   ensures \result <==> (('0' <= ch && ch <= '9') || ('A' <= ch && ch <= 'F'));
  //@ model public static pure boolean isRfc6570UpperHex(char ch) {
  //@   return ('0' <= ch && ch <= '9') || ('A' <= ch && ch <= 'F');
  //@ }

  //@ public normal_behavior
  //@   assignable \nothing;
  //@   ensures \result <==> (s != null && 0 <= i && i < s.length() - 2 && s.charAt(i) == '%' &&
  //@       isRfc6570HexDig(s.charAt(i + 1)) && isRfc6570HexDig(s.charAt(i + 2)));
  //@ model public static pure boolean isRfc6570PctAt(nullable String s, int i) {
  //@   return s != null && 0 <= i && i < s.length() - 2 && s.charAt(i) == '%' && isRfc6570HexDig(s.charAt(i +
  //@       1)) && isRfc6570HexDig(s.charAt(i + 2));
  //@ }

  // RFC 6570 §2.2: operators (including future reserved operators).
  //@ public normal_behavior
  //@   assignable \nothing;
  //@   ensures \result <==> (ch == '+' || ch == '#');
  //@ model public static pure boolean isRfc6570OpLevel2(char ch) {
  //@   return ch == '+' || ch == '#';
  //@ }

  //@ public normal_behavior
  //@   assignable \nothing;
  //@   ensures \result <==> (ch == '.' || ch == '/' || ch == ';' || ch == '?' || ch == '&');
  //@ model public static pure boolean isRfc6570OpLevel3(char ch) {
  //@   return ch == '.' || ch == '/' || ch == ';' || ch == '?' || ch == '&';
  //@ }

  //@ public normal_behavior
  //@   assignable \nothing;
  //@   ensures \result <==> (ch == '=' || ch == ',' || ch == '!' || ch == '@' || ch == '|');
  //@ model public static pure boolean isRfc6570OpReserve(char ch) {
  //@   return ch == '=' || ch == ',' || ch == '!' || ch == '@' || ch == '|';
  //@ }

  //@ public normal_behavior
  //@   assignable \nothing;
  //@   ensures \result <==> (isRfc6570OpLevel2(ch) || isRfc6570OpLevel3(ch) || isRfc6570OpReserve(ch));
  //@ model public static pure boolean isRfc6570Operator(char ch) {
  //@   return isRfc6570OpLevel2(ch) || isRfc6570OpLevel3(ch) || isRfc6570OpReserve(ch);
  //@ }

  // RFC 6570 §1.5 and RFC 3986 §§2.2–2.3.
  //@ public normal_behavior
  //@   assignable \nothing;
  //@   ensures \result <==> (('A' <= ch && ch <= 'Z') || ('a' <= ch && ch <= 'z'));
  //@ model public static pure boolean isRfc6570Alpha(char ch) {
  //@   return ('A' <= ch && ch <= 'Z') || ('a' <= ch && ch <= 'z');
  //@ }

  //@ public normal_behavior
  //@   assignable \nothing;
  //@   ensures \result <==> ('0' <= ch && ch <= '9');
  //@ model public static pure boolean isRfc6570Digit(char ch) {
  //@   return '0' <= ch && ch <= '9';
  //@ }

  //@ public normal_behavior
  //@   assignable \nothing;
  //@   ensures \result <==> (isRfc6570Alpha(ch) || isRfc6570Digit(ch) || ch == '-' || ch == '.' || ch == '_' ||
  //@       ch == '~');
  //@ model public static pure boolean isRfc6570Unreserved(char ch) {
  //@   return isRfc6570Alpha(ch) || isRfc6570Digit(ch) || ch == '-' || ch == '.' || ch == '_' || ch == '~';
  //@ }

  //@ public normal_behavior
  //@   assignable \nothing;
  //@   ensures \result <==> (ch == ':' || ch == '/' || ch == '?' || ch == '#' || ch == '[' || ch == ']' || ch
  //@       == '@');
  //@ model public static pure boolean isRfc6570GenDelims(char ch) {
  //@   return ch == ':' || ch == '/' || ch == '?' || ch == '#' || ch == '[' || ch == ']' || ch == '@';
  //@ }

  //@ public normal_behavior
  //@   assignable \nothing;
  //@   ensures \result <==> (ch == '!' || ch == '$' || ch == '&' || ch == '\'' || ch == '(' || ch == ')' || ch
  //@       == '*' || ch == '+' || ch == ',' || ch == ';' || ch == '=');
  //@ model public static pure boolean isRfc6570SubDelims(char ch) {
  //@   return ch == '!' || ch == '$' || ch == '&' || ch == '\'' || ch == '(' || ch == ')' || ch == '*' || ch ==
  //@       '+' || ch == ',' || ch == ';' || ch == '=';
  //@ }

  //@ public normal_behavior
  //@   assignable \nothing;
  //@   ensures \result <==> (isRfc6570GenDelims(ch) || isRfc6570SubDelims(ch));
  //@ model public static pure boolean isRfc6570Reserved(char ch) {
  //@   return isRfc6570GenDelims(ch) || isRfc6570SubDelims(ch);
  //@ }

  //@ public normal_behavior
  //@   requires isRfc6570HexDig(ch);
  //@   assignable \nothing;
  //@   ensures \result == ('0' <= ch && ch <= '9' ? ch - '0' : ('A' <= ch && ch <= 'F' ? ch - 'A' + 10 : ch -
  //@       'a' + 10));
  //@   ensures 0 <= \result && \result <= 15;
  //@ model public static pure int rfcHexValue(char ch) {
  //@   return '0' <= ch && ch <= '9' ? ch - '0' : ('A' <= ch && ch <= 'F' ? ch - 'A' + 10 : ch - 'a' + 10);
  //@ }

  //@ public normal_behavior
  //@   requires s != null && 0 <= i;
  //@   assignable \nothing;
  //@   ensures \result == (isRfc6570PctAt(s, i) ? 16 * rfcHexValue(s.charAt(i + 1)) + rfcHexValue(s.charAt(i +
  //@       2)) : -1);
  //@   ensures -1 <= \result && \result <= 255;
  //@ model public static pure int rfcPctByte(String s, int i) {
  //@   return isRfc6570PctAt(s, i) ? 16 * rfcHexValue(s.charAt(i + 1)) + rfcHexValue(s.charAt(i + 2)) : -1;
  //@ }

  // RFC 3629 §4: UTF8-tail.
  //@ public normal_behavior
  //@   assignable \nothing;
  //@   ensures \result <==> (0x80 <= b && b <= 0xBF);
  //@ model public static pure boolean isRfc3629Continuation(int b) {
  //@   return 0x80 <= b && b <= 0xBF;
  //@ }

  //@ public normal_behavior
  //@   assignable \nothing;
  //@   ensures \result <==> (isRfc3629Continuation(b) && ((0xC2 <= lead && lead <= 0xDF) || (lead == 0xE0 && b
  //@       >= 0xA0) || (0xE1 <= lead && lead <= 0xEC) || (lead == 0xED && b <= 0x9F) || (0xEE <= lead && lead
  //@       <= 0xEF) || (lead == 0xF0 && b >= 0x90) || (0xF1 <= lead && lead <= 0xF3) || (lead == 0xF4 && b <=
  //@       0x8F)));
  //@ model public static pure boolean isRfc3629SecondByte(int lead, int b) {
  //@   return isRfc3629Continuation(b) && ((0xC2 <= lead && lead <= 0xDF) || (lead == 0xE0 && b >= 0xA0) ||
  //@       (0xE1 <= lead && lead <= 0xEC) || (lead == 0xED && b <= 0x9F) || (0xEE <= lead && lead <= 0xEF) ||
  //@       (lead == 0xF0 && b >= 0x90) || (0xF1 <= lead && lead <= 0xF3) || (lead == 0xF4 && b <= 0x8F));
  //@ }

  // RFC 6570 §2.4.1: consume the maximal one-to-four digit token.
  //@ public normal_behavior
  //@   requires s != null && 0 <= p && p <= s.length();
  //@   assignable \nothing;
  //@   ensures \result == (p == s.length() || s.charAt(p) < '1' || s.charAt(p) > '9' ? 0 : (p >= s.length() - 1
  //@       || !isRfc6570Digit(s.charAt(p + 1)) ? 1 : (p >= s.length() - 2 || !isRfc6570Digit(s.charAt(p + 2)) ?
  //@       2 : (p >= s.length() - 3 || !isRfc6570Digit(s.charAt(p + 3)) ? 3 : 4))));
  //@   ensures 0 <= \result && \result <= 4 && \result <= s.length()-p;
  //@ model public static pure int rfcMaxLengthWidth(String s, int p) {
  //@   return p == s.length() || s.charAt(p) < '1' || s.charAt(p) > '9' ? 0 : (p >= s.length() - 1 ||
  //@       !isRfc6570Digit(s.charAt(p + 1)) ? 1 : (p >= s.length() - 2 || !isRfc6570Digit(s.charAt(p + 2)) ? 2
  //@       : (p >= s.length() - 3 || !isRfc6570Digit(s.charAt(p + 3)) ? 3 : 4)));
  //@ }

  //@ public normal_behavior
  //@   requires s != null && 0 <= p && 1 <= n && n <= 4 && p <= s.length() - n;
  //@   assignable \nothing;
  //@   ensures \result == ((s.charAt(p) - '0') * (n == 1 ? 1 : n == 2 ? 10 : n == 3 ? 100 : 1000) + (n >= 2 ?
  //@       (s.charAt(p + 1) - '0') * (n == 2 ? 1 : n == 3 ? 10 : 100) : 0) + (n >= 3 ? (s.charAt(p + 2) - '0')
  //@       * (n == 3 ? 1 : 10) : 0) + (n == 4 ? s.charAt(p + 3) - '0' : 0));
  //@ model public static pure int rfcMaxLengthValue(String s, int p, int n) {
  //@   return (s.charAt(p) - '0') * (n == 1 ? 1 : n == 2 ? 10 : n == 3 ? 100 : 1000) + (n >= 2 ? (s.charAt(p +
  //@       1) - '0') * (n == 2 ? 1 : n == 3 ? 10 : 100) : 0) + (n >= 3 ? (s.charAt(p + 2) - '0') * (n == 3 ? 1
  //@       : 10) : 0) + (n == 4 ? s.charAt(p + 3) - '0' : 0);
  //@ }

  // Valid UTF-8 is grouped; otherwise one syntactically valid octet is preserved (implementation policy).
  //@ public normal_behavior
  //@   requires s != null && isRfc6570PctAt(s,p);
  //@   assignable \nothing;
  //@   ensures \result == ((p <= s.length() - 12 && 0xF0 <= rfcPctByte(s,p) && rfcPctByte(s,p) <= 0xF4 &&
  //@       isRfc3629SecondByte(rfcPctByte(s,p), rfcPctByte(s,p+3)) && isRfc3629Continuation(rfcPctByte(s,p+6))
  //@       && isRfc3629Continuation(rfcPctByte(s,p+9))) ? 12 : (p <= s.length() - 9 && 0xE0 <= rfcPctByte(s,p)
  //@       && rfcPctByte(s,p) <= 0xEF && isRfc3629SecondByte(rfcPctByte(s,p), rfcPctByte(s,p+3)) &&
  //@       isRfc3629Continuation(rfcPctByte(s,p+6))) ? 9 : (p <= s.length() - 6 && 0xC2 <= rfcPctByte(s,p) &&
  //@       rfcPctByte(s,p) <= 0xDF && isRfc3629SecondByte(rfcPctByte(s,p), rfcPctByte(s,p+3))) ? 6 : 3);
  //@   ensures (\result == 3 || \result == 6 || \result == 9 || \result == 12) && \result <= s.length()-p;
  //@ model public static pure int rfcPctUnitWidth(String s, int p) {
  //@   return (p <= s.length() - 12 && 0xF0 <= rfcPctByte(s,p) && rfcPctByte(s,p) <= 0xF4 &&
  //@       isRfc3629SecondByte(rfcPctByte(s,p), rfcPctByte(s,p+3)) && isRfc3629Continuation(rfcPctByte(s,p+6))
  //@       && isRfc3629Continuation(rfcPctByte(s,p+9))) ? 12 : (p <= s.length() - 9 && 0xE0 <= rfcPctByte(s,p)
  //@       && rfcPctByte(s,p) <= 0xEF && isRfc3629SecondByte(rfcPctByte(s,p), rfcPctByte(s,p+3)) &&
  //@       isRfc3629Continuation(rfcPctByte(s,p+6))) ? 9 : (p <= s.length() - 6 && 0xC2 <= rfcPctByte(s,p) &&
  //@       rfcPctByte(s,p) <= 0xDF && isRfc3629SecondByte(rfcPctByte(s,p), rfcPctByte(s,p+3))) ? 6 : 3;
  //@ }

  // RFC 6570 §2.1: width of a literal token, or zero at a nonliteral.
  //@ public normal_behavior
  //@   requires s != null && 0 <= p && p <= s.length();
  //@   assignable \nothing;
  //@   ensures \result == (p == s.length() ? 0 : isRfc6570AsciiLiteral(s.charAt(p)) ? 1 : isRfc6570PctAt(s,p) ?
  //@       3 : (p < s.length()-1 && isRfc3629ValidPair(s.charAt(p),s.charAt(p+1)) && (isRfc6570Ucschar(0x10000
  //@       + (s.charAt(p)-0xD800)*1024 + s.charAt(p+1)-0xDC00) || isRfc6570Iprivate(0x10000 +
  //@       (s.charAt(p)-0xD800)*1024 + s.charAt(p+1)-0xDC00))) ? 2 : (isRfc6570Ucschar(s.charAt(p)) ||
  //@       isRfc6570Iprivate(s.charAt(p))) ? 1 : 0);
  //@   ensures 0 <= \result && \result <= 3 && \result <= s.length()-p;
  //@ model public static pure int rfcLiteralWidth(String s, int p) {
  //@   return p == s.length() ? 0 : isRfc6570AsciiLiteral(s.charAt(p)) ? 1 : isRfc6570PctAt(s,p) ? 3 : (p <
  //@       s.length()-1 && isRfc3629ValidPair(s.charAt(p),s.charAt(p+1)) && (isRfc6570Ucschar(0x10000 +
  //@       (s.charAt(p)-0xD800)*1024 + s.charAt(p+1)-0xDC00) || isRfc6570Iprivate(0x10000 +
  //@       (s.charAt(p)-0xD800)*1024 + s.charAt(p+1)-0xDC00))) ? 2 : (isRfc6570Ucschar(s.charAt(p)) ||
  //@       isRfc6570Iprivate(s.charAt(p))) ? 1 : 0;
  //@ }

  // RFC 6570 §2.3: varchar syntax, independent of UTF-8 decoding.
  //@ public normal_behavior
  //@   requires s != null && 0 <= p && p <= s.length();
  //@   assignable \nothing;
  //@   ensures \result == (p == s.length() ? 0 : (isRfc6570Alpha(s.charAt(p)) || isRfc6570Digit(s.charAt(p)) ||
  //@       s.charAt(p) == '_') ? 1 : isRfc6570PctAt(s,p) ? 3 : 0);
  //@   ensures 0 <= \result && \result <= 3 && \result <= s.length()-p;
  //@ model public static pure int rfcVarcharWidth(String s, int p) {
  //@   return p == s.length() ? 0 : (isRfc6570Alpha(s.charAt(p)) || isRfc6570Digit(s.charAt(p)) || s.charAt(p)
  //@       == '_') ? 1 : isRfc6570PctAt(s,p) ? 3 : 0;
  //@ }

  //@ public normal_behavior
  //@   requires 0 <= n && n <= 15;
  //@   assignable \nothing;
  //@   ensures \result == (((char)(n < 10 ? '0' + n : 'A' + n - 10)));
  //@ model public static pure char rfcUpperHexDigit(int n) {
  //@   return ((char)(n < 10 ? '0' + n : 'A' + n - 10));
  //@ }

  //@ public normal_behavior
  //@   requires 0 <= cp && cp <= 0x10FFFF && !(0xD800 <= cp && cp <= 0xDFFF);
  //@   assignable \nothing;
  //@   ensures \result == (cp <= 0x7F ? 1 : cp <= 0x7FF ? 2 : cp <= 0xFFFF ? 3 : 4);
  //@   ensures 1 <= \result && \result <= 4;
  //@ model public static pure int rfcUtf8Width(int cp) {
  //@   return cp <= 0x7F ? 1 : cp <= 0x7FF ? 2 : cp <= 0xFFFF ? 3 : 4;
  //@ }

  //@ public normal_behavior
  //@   requires 0 <= cp && cp <= 0x10FFFF && !(0xD800 <= cp && cp <= 0xDFFF) && 0 <= k && k < rfcUtf8Width(cp);
  //@   assignable \nothing;
  //@   ensures \result == (k == 0 ? (cp <= 0x7F ? cp : cp <= 0x7FF ? 0xC0 + cp/64 : cp <= 0xFFFF ? 0xE0 +
  //@       cp/4096 : 0xF0 + cp/262144) : 0x80 + (cp / (rfcUtf8Width(cp)-1-k == 2 ? 4096 : rfcUtf8Width(cp)-1-k
  //@       == 1 ? 64 : 1)) % 64);
  //@   ensures 0 <= \result && \result <= 255;
  //@ model public static pure int rfcUtf8ByteAt(int cp, int k) {
  //@   return k == 0 ? (cp <= 0x7F ? cp : cp <= 0x7FF ? 0xC0 + cp/64 : cp <= 0xFFFF ? 0xE0 + cp/4096 : 0xF0 +
  //@       cp/262144) : 0x80 + (cp / (rfcUtf8Width(cp)-1-k == 2 ? 4096 : rfcUtf8Width(cp)-1-k == 1 ? 64 : 1)) %
  //@       64;
  //@ }

  //@ public normal_behavior
  //@   requires isRfc3629ValidPair(hi,lo);
  //@   assignable \nothing;
  //@   ensures \result == (0x10000 + (hi - 0xD800) * 1024 + lo - 0xDC00);
  //@   ensures 0x10000 <= \result && \result <= 0x10FFFF;
  //@ model public static pure int rfcPairCodePoint(char hi, char lo) {
  //@   return 0x10000 + (hi - 0xD800) * 1024 + lo - 0xDC00;
  //@ }

  //@ public normal_behavior
  //@   requires s != null && isRfc6570PctAt(s,p) && rfcPctUnitWidth(s,p) >= 6;
  //@   assignable \nothing;
  //@   ensures \result == (rfcPctUnitWidth(s,p) == 6 ? (rfcPctByte(s,p)-0xC0)*64 + rfcPctByte(s,p+3)-0x80 :
  //@       rfcPctUnitWidth(s,p) == 9 ? (rfcPctByte(s,p)-0xE0)*4096 + (rfcPctByte(s,p+3)-0x80)*64 +
  //@       rfcPctByte(s,p+6)-0x80 : (rfcPctByte(s,p)-0xF0)*262144 + (rfcPctByte(s,p+3)-0x80)*4096 +
  //@       (rfcPctByte(s,p+6)-0x80)*64 + rfcPctByte(s,p+9)-0x80);
  //@   ensures 0 <= \result && \result <= 0x10FFFF && !(0xD800 <= \result && \result <= 0xDFFF);
  //@ model public static pure int rfcPctDecodedScalar(String s, int p) {
  //@   return rfcPctUnitWidth(s,p) == 6 ? (rfcPctByte(s,p)-0xC0)*64 + rfcPctByte(s,p+3)-0x80 :
  //@       rfcPctUnitWidth(s,p) == 9 ? (rfcPctByte(s,p)-0xE0)*4096 + (rfcPctByte(s,p+3)-0x80)*64 +
  //@       rfcPctByte(s,p+6)-0x80 : (rfcPctByte(s,p)-0xF0)*262144 + (rfcPctByte(s,p+3)-0x80)*4096 +
  //@       (rfcPctByte(s,p+6)-0x80)*64 + rfcPctByte(s,p+9)-0x80;
  //@ }

  // RFC 6570 §2.3: exact syntax of a nonempty variable name; percent triplets remain part of the name.
  //@ public normal_behavior
  //@   requires s != null && 0 <= p && p <= e && e <= s.length();
  //@   assignable \nothing;
  //@   ensures \result <==> (p < e && e <= s.length() && (\forall int j; p <= j && j < e;
  //@       isRfc6570Alpha(s.charAt(j)) || isRfc6570Digit(s.charAt(j)) || s.charAt(j) == '_' || (j <= e - 3 &&
  //@       isRfc6570PctAt(s,j)) || (s.charAt(j) == '.' && p < j && j < e - 1 && s.charAt(j-1) != '.' &&
  //@       rfcVarcharWidth(s,j+1) > 0)));
  //@ model public static pure boolean isRfc6570Varname(String s, int p, int e) {
  //@   return p < e && e <= s.length() && (\forall int j; p <= j && j < e; isRfc6570Alpha(s.charAt(j)) ||
  //@       isRfc6570Digit(s.charAt(j)) || s.charAt(j) == '_' || (j <= e - 3 && isRfc6570PctAt(s,j)) ||
  //@       (s.charAt(j) == '.' && p < j && j < e - 1 && s.charAt(j-1) != '.' && rfcVarcharWidth(s,j+1) > 0));
  //@ }

  interface CharSet {
    CharSet UNRESERVED = Parser::isUnreserved;
    CharSet LITERALS = ch -> Parser.isUnreserved(ch) || Parser.isReserved(ch);
    //@ normal_behavior
    //@   assignable \nothing;
    //@ pure
    boolean contains(char ch);
  }

  public abstract static class Term {

  }

  public abstract static class SOperator {

    //@ spec_public
    private final CharSet allowedSet;
    //@ spec_public
    private final String prefix;
    //@ spec_public
    private final String delimiter;
    //@ spec_public
    final char[] chars;

    //@ invariant allowedSet != null && prefix != null && delimiter != null && chars != null;

    //@ normal_behavior
    //@   requires allowedSet != null && prefix != null && delimiter != null && chars != null;
    //@   ensures this.allowedSet == allowedSet && this.prefix.equals(prefix) && this.delimiter.equals(delimiter) && this.chars == chars;
    //@ pure
    SOperator(CharSet allowedSet, String prefix, String delimiter, char... chars) {
      this.allowedSet = allowedSet;
      this.prefix = prefix;
      this.delimiter = delimiter;
      this.chars = chars;
    }

    // RFC 6570 §2.2 / §3: reserved future operators must fail with UnsupportedOperationException
    //@ exceptional_behavior
    //@   requires !(this instanceof Cat1) && !(this instanceof Cat2) && name != null && value != null;
    //@   assignable \nothing;
    //@   signals_only UnsupportedOperationException;
    String join(boolean entry, String name, String value) {
      throw new UnsupportedOperationException();
    }

    String encodeName(String s) {
      return encode(s, false);
    }

    String encodeValue(String s) {
      return encode(s, false);
    }

    String encode(String s, boolean allowPctEncoded) {
      StringBuilder sb = new StringBuilder();
      encodeString(s, allowedSet, allowPctEncoded, sb);
      return sb.toString();
    }
  }

  /**
   * Operator implementation issuing a {@code key=value} only for exploded maps, e.g
   */
  private static class Cat1 extends SOperator {

    public Cat1(CharSet allowedSet, String prefix, String delimiter, char... chars) {
      super(allowedSet, prefix, delimiter, chars);
    }

    // RFC 6570 §3.2.1–§3.2.6 (normative prose): for exploded maps on non-form operators
    // (not "?" or "&"), empty values MUST be emitted as "name" without "="
    //@ also normal_behavior
    //@   requires name != null && value != null;
    //@   ensures entry && !value.isEmpty() ==> \result.equals(name + "=" + value);
    //@   ensures entry && value.isEmpty() ==> \result.equals(name);
    //@   ensures !entry ==> \result.equals(value);
    //@ pure
    @Override
    String join(boolean entry, String name, String value) {
      return entry ? (value.isEmpty() ? name : name + "=" + value) : value;
    }
  }

  /**
   * Operator implementation always issuing as {@code key=value}, e.g form style query expansion
   */
  private static class Cat2 extends SOperator {

    public Cat2(CharSet allowedSet, String prefix, String delimiter, char... chars) {
      super(allowedSet, prefix, delimiter, chars);
    }

    // RFC 6570 §3.2.8–§3.2.9 (Cat2, excluding ";"): named=true, ifemp="=" (always name=value)
    //@ also normal_behavior
    //@   requires name != null && value != null
    //@     && (!(this instanceof PathStyleParameterExpansion) || !value.isEmpty());
    //@   ensures \result.equals(name + "=" + value);
    //@ pure
    @Override
    String join(boolean entry, String name, String value) {
      return name + "=" + value;
    }
  }

  // RFC 6570 §3.2.2: Simple String Expansion {var}: first="", sep=","
  private static class SimpleStringExpansion extends Cat1 {
    //@ public normal_behavior
    //@   ensures this.prefix.equals("") && this.delimiter.equals(",") && this.chars.length == 0;
    //@ pure
    public SimpleStringExpansion() {
      super(CharSet.UNRESERVED, "", ",");
    }
  }

  // RFC 6570 §3.2.3: Reserved Expansion {+var}: first="", sep=",", allow=U+R+pct for both name and value
  private static class ReservedExpansion extends Cat1 {
    //@ public normal_behavior
    //@   ensures this.prefix.equals("") && this.delimiter.equals(",") && this.chars.length == 1 && this.chars[0] == '+';
    //@ pure
    public ReservedExpansion() {
      super(cp -> Parser.isReserved(cp) || Parser.isUnreserved(cp), "", ",", '+');
    }

    @Override
    String encodeName(String s) {
      return super.encode(s, true);
    }

    @Override
    String encodeValue(String s) {
      return super.encode(s, true);
    }
  }

  // RFC 6570 §3.2.4: Fragment Expansion {#var}: first="#", sep=",", allow=U+R+pct for both name and value
  private static class FragmentExpansion extends Cat1 {
    //@ public normal_behavior
    //@   ensures this.prefix.equals("#") && this.delimiter.equals(",") && this.chars.length == 1 && this.chars[0] == '#';
    //@ pure
    public FragmentExpansion() {
      super(cp -> Parser.isReserved(cp) || Parser.isUnreserved(cp), "#", ",", '#');
    }

    @Override
    String encodeName(String s) {
      return super.encode(s, true);
    }

    @Override
    String encodeValue(String s) {
      return super.encode(s, true);
    }
  }

  // RFC 6570 §3.2.5: Label Expansion with Dot-Prefix {.var}: first=".", sep="."
  private static class LabelExpansionWithDotPrefix extends Cat1 {
    //@ public normal_behavior
    //@   ensures this.prefix.equals(".") && this.delimiter.equals(".") && this.chars.length == 1 && this.chars[0] == '.';
    //@ pure
    public LabelExpansionWithDotPrefix() {
      super(CharSet.UNRESERVED, ".", ".", '.');
    }
  }

  // RFC 6570 §3.2.6: Path Segment Expansion {/var}: first="/", sep="/"
  private static class PathSegmentExpansion extends Cat1 {
    //@ public normal_behavior
    //@   ensures this.prefix.equals("/") && this.delimiter.equals("/") && this.chars.length == 1 && this.chars[0] == '/';
    //@ pure
    public PathSegmentExpansion() {
      super(CharSet.UNRESERVED, "/", "/", '/');
    }
  }

  // RFC 6570 §3.2.7: Path-Style Parameter Expansion {;var}: first=";", sep=";", named=true, ifemp=""
  private static class PathStyleParameterExpansion extends Cat2 {
    //@ public normal_behavior
    //@   ensures this.prefix.equals(";") && this.delimiter.equals(";") && this.chars.length == 1 && this.chars[0] == ';';
    //@ pure
    public PathStyleParameterExpansion() {
      super(CharSet.UNRESERVED, ";", ";", ';');
    }

    //@ also normal_behavior
    //@   requires name != null && value != null;
    //@   ensures value.isEmpty() ==> \result.equals(name);
    //@   ensures !value.isEmpty() ==> \result.equals(name + "=" + value);
    //@ pure
    @Override
    String join(boolean entry, String name, String value) {
      if (value.isEmpty()) {
        return name;
      }
      return super.join(entry, name, value);
    }
  }

  // RFC 6570 §3.2.8: Form-Style Query Expansion {?var}: first="?", sep="&", named=true, ifemp="="
  private static class FormStyleQueryExpansion extends Cat2 {
    //@ public normal_behavior
    //@   ensures this.prefix.equals("?") && this.delimiter.equals("&") && this.chars.length == 1 && this.chars[0] == '?';
    //@ pure
    public FormStyleQueryExpansion() {
      super(CharSet.UNRESERVED, "?", "&", '?');
    }
  }

  // RFC 6570 §3.2.9: Form-Style Query Continuation {&var}: first="&", sep="&", named=true, ifemp="="
  private static class FormStyleQueryContinuation extends Cat2 {
    //@ public normal_behavior
    //@   ensures this.prefix.equals("&") && this.delimiter.equals("&") && this.chars.length == 1 && this.chars[0] == '&';
    //@ pure
    public FormStyleQueryContinuation() {
      super(CharSet.UNRESERVED, "&", "&", '&');
    }
  }

  // RFC 6570 §2.2: Reserved future operators (= , ! @ |)
  private static class Future extends SOperator {
    //@ public normal_behavior
    //@   ensures this.chars.length == 5 && this.chars[0] == '=' && this.chars[1] == ',' && this.chars[2] == '!' && this.chars[3] == '@' && this.chars[4] == '|';
    //@ pure
    public Future() {
      super(CharSet.UNRESERVED, "", "", '=', ',', '!', '@', '|');
    }
  }

  public enum Operator {

    SIMPLE_STRING_EXPANSION(new SimpleStringExpansion()),
    RESERVED_EXPANSION(new ReservedExpansion()),
    LABEL_EXPANSION_WITH_DOT_PREFIX(new LabelExpansionWithDotPrefix()),
    PATH_SEGMENT_EXPANSION(new PathSegmentExpansion()),
    PATH_STYLE_PARAMETER_EXPANSION(new PathStyleParameterExpansion()),
    FORM_STYLE_QUERY_EXPANSION(new FormStyleQueryExpansion()),
    FORM_STYLE_QUERY_CONTINUATION(new FormStyleQueryContinuation()) ,
    FRAGMENT_EXPANSION(new FragmentExpansion()),
    FUTURE(new Future())

    ;

    private final SOperator so;

    Operator(SOperator s) {
      this.so = s;
    }

    void expand(List<Varspec> variableList, Variables variables, boolean allowVariableMiss, StringBuilder sb) {
      List<String> l = new ArrayList<>();
      for (Varspec variable : variableList) {
        Object o = variables.get(variable.varname);
        List<String> values;
        if (o == null) {
          if (!allowVariableMiss) {
            throw new NoSuchElementException("Variable " + variable.varname + " is missing");
          }
          continue;
        } else if (o instanceof String) {
          String s = (String) o;
          if (variable.maxLength > 0) {
            s = truncateCodePoints(s, variable.maxLength);
          }
          values = Collections.singletonList(format(variable, s));
        } else if (o instanceof List) {
          if (variable.maxLength > 0) {
            throw new IllegalArgumentException();
          }
          List<String> list = (List<String>) o;
          if (list.isEmpty()) {
            continue;
          }
          values = format(variable, list);
        } else if (o instanceof Map) {
          if (variable.maxLength > 0) {
            throw new IllegalArgumentException();
          }
          Map<String, String> map = (Map<String, String>) o;
          if (map.isEmpty()) {
            continue;
          }
          values = format(variable, map);
        } else {
          throw new UnsupportedOperationException();
        }
        l.addAll(values);
      }
      if (l.size() > 0) {
        sb.append(format(l));
      }
    }

    String format(Varspec variable, String value) {
      return so.join(false, variable.varname, so.encodeValue(value));
    }

    List<String> format(Varspec variable, List<String> value) {
      if (variable.exploded) {
        List<String> out = new ArrayList<>(value.size());
        for (String v : value) {
          if (v != null) {
            out.add(format(variable, v));
          }
        }
        return out;
      } else {
        StringBuilder joined = new StringBuilder();
        int count = 0;
        for (String v : value) {
          if (v != null) {
            if (count > 0) {
              joined.append(',');
            }
            joined.append(so.encodeValue(v));
            count++;
          }
        }
        if (count == 0) {
          return Collections.emptyList();
        }
        return Collections.singletonList(so.join(false, variable.varname, joined.toString()));
      }
    }

    List<String> format(Varspec variable, Map<String, String> value) {
      if (variable.exploded) {
        List<String> out = new ArrayList<>(value.size());
        for (Map.Entry<String, String> entry : value.entrySet()) {
          String k = entry.getKey();
          String v = entry.getValue();
          if (k != null && v != null) {
            out.add(so.join(true, so.encodeName(k), so.encodeValue(v)));
          }
        }
        return out;
      } else {
        StringBuilder joined = new StringBuilder();
        int count = 0;
        for (Map.Entry<String, String> entry : value.entrySet()) {
          String k = entry.getKey();
          String v = entry.getValue();
          if (k != null && v != null) {
            if (count > 0) {
              joined.append(',');
            }
            joined.append(so.encodeValue(k));
            joined.append(',');
            joined.append(so.encodeValue(v));
            count++;
          }
        }
        if (count == 0) {
          return Collections.emptyList();
        }
        return Collections.singletonList(so.join(false, variable.varname, joined.toString()));
      }
    }

    String format(List<String> l) {
      StringBuilder out = new StringBuilder(so.prefix);
      //@ loop_invariant 0 <= i && i <= l.size();
      //@ loop_assigns i, out.objectState;
      //@ decreases l.size() - i;
      for (int i = 0; i < l.size(); i++) {
        if (i > 0) {
          out.append(so.delimiter);
        }
        out.append(l.get(i));
      }
      return out.toString();
    }
  }

  private static final CharObjectMap<Operator> mapping;

  static {
    CharObjectMap<Operator> m = new CharObjectHashMap<>();
    for (Operator op : Operator.values()) {
      for (char ch : op.so.chars) {
        m.put(ch, op);
      }
    }
    mapping = m;
  }

  public static final class Literals extends Term {
    private final String value;
    private Literals(String value) {
      this.value = value;
    }
  }

  public static final class Expression extends Term {
    private final Operator operator;
    private final List<Varspec> value;
    public Expression(Operator operator) {
      this(operator, Collections.emptyList());
    }
    public Expression(Operator operator, List<Varspec> value) {
      this.operator = operator;
      this.value = Collections.unmodifiableList(new ArrayList<>(value));
    }
  }

  public static final class Varspec {
    public final String varname;
    public final String decoded;
    public final int maxLength;
    public final boolean exploded;
    private Varspec(String varname, String decoded, int maxLength, boolean exploded) {
      this.varname = varname;
      this.decoded = decoded;
      this.maxLength = maxLength;
      this.exploded = exploded;
    }
  }

  public static class Parser {

    //@ spec_public
    private /*@ nullable @*/ UriTemplateImpl template;
    //@ spec_public
    private /*@ nullable @*/ List<Term> parsedTerms;
    private /*@ nullable @*/ List<Varspec> expressionVarspecs;

    // RFC 6570 §2 & Vert.x UriTemplate.of: reject null and invalid templates with IllegalArgumentException
    //@ public behavior
    //@   requires s != null;
    //@   assignable this.*;
    //@   ensures \result != null && \result == this.template;
    //@   signals_only IllegalArgumentException;
    //@ also public exceptional_behavior
    //@   requires s == null;
    //@   assignable \nothing;
    //@   signals_only IllegalArgumentException;
    public UriTemplateImpl parseURITemplate(/*@ nullable */ String s) {
      if (s == null) {
        throw new IllegalArgumentException("Template string must not be null");
      }
      parsedTerms = new ArrayList<>();
      if (parseURITemplate(s, 0) != s.length()) {
        throw new IllegalArgumentException();
      }
      for (Term term : parsedTerms) {
        if (term instanceof Expression && ((Expression) term).operator == Operator.FUTURE) {
          throw new IllegalArgumentException("Invalid reserved operator");
        }
      }
      template = new UriTemplateImpl(parsedTerms);
      return template;
    }

    //@ public behavior
    //@   requires s != null && 0 <= pos && pos <= s.length();
    //@   ensures pos <= \result && \result <= s.length();
    //@   signals_only IllegalArgumentException;
    public int parseURITemplate(String s, int pos) {
      if (parsedTerms == null) {
        parsedTerms = new ArrayList<>();
      }
      //@ loop_invariant \old(pos) <= pos && pos <= s.length();
      //@ loop_invariant parsedTerms != null;
      //@ decreases s.length() - pos;
      while (true) {
        int idx = parseLiterals(s, pos);
        if (idx > pos) {
          parsedTerms.add(new Literals(literals.toString()));
          pos = idx;
        } else {
          idx = parseExpression(s, pos);
          if (idx > pos) {
            pos = idx;
          } else {
            break;
          }
        }
      }
      return pos;
    }

    // RFC 6570 §2.2: expression = "{" [ operator ] variable-list "}" (non-empty; rejects {} and {+})
    //@ public behavior
    //@   requires s != null && 0 <= pos && pos <= s.length() && parsedTerms == null;
    //@   assignable this.*;
    //@   ensures pos <= \result && \result <= s.length();
    //@   ensures \result == pos || (\result - pos >= 3 && \result <= s.length()
    //@     && s.charAt(pos) == '{' && s.charAt(\result - 1) == '}');
    //@   ensures (pos == s.length() || s.charAt(pos) != '{') ==> \result == pos;
    //@   signals_only IllegalArgumentException;
    //@ also public behavior
    //@   requires s != null && 0 <= pos && pos <= s.length() && parsedTerms != null;
    //@   assignable this.*, parsedTerms.objectState;
    //@   ensures pos <= \result && \result <= s.length();
    //@   ensures \result == pos || (\result - pos >= 3 && \result <= s.length()
    //@     && s.charAt(pos) == '{' && s.charAt(\result - 1) == '}');
    //@   ensures (pos == s.length() || s.charAt(pos) != '{') ==> \result == pos;
    //@   signals_only IllegalArgumentException;
    public int parseExpression(String s, int pos) {
      if (pos < s.length() && s.charAt(pos) == '{') {
        int idx = pos + 1;
        Operator operator;
        if (idx < s.length() && isOperator(s.charAt(idx))) {
          operator = mapping.get(s.charAt(idx));
          if (operator == null) {
            throw new IllegalStateException();
          }
          idx++;
        } else {
          operator = Operator.SIMPLE_STRING_EXPANSION;
        }
        int listStart = idx;
        expressionVarspecs = new ArrayList<>();
        idx = parseVariableList(s, idx);
        if (idx > listStart && idx < s.length() && s.charAt(idx) == '}') {
          pos = idx + 1;
          if (parsedTerms != null) {
            parsedTerms.add(new Expression(operator, expressionVarspecs));
          }
        }
        expressionVarspecs = null;
      }
      return pos;
    }

    // RFC 6570 §2.3 / §1.5: ALPHA = %x41-5A / %x61-7A
    //@ private normal_behavior
    //@   ensures \result <==> isRfc6570Alpha(ch);
    //@ pure
    private static boolean isALPHA(char ch) {
      return ('A' <= ch && ch <= 'Z')
        || ('a'<= ch && ch <= 'z');
    }

    //@ spec_public
    private int digit;

    //@ public normal_behavior
    //@   requires s != null && 0 <= pos && pos <= s.length();
    //@   assignable this.digit;
    //@   ensures (pos < s.length() && isRfc6570Digit(s.charAt(pos))) ==> (\result == pos + 1 && this.digit == s.charAt(pos) - '0' && 0 <= this.digit && this.digit <= 9);
    //@   ensures !(pos < s.length() && isRfc6570Digit(s.charAt(pos))) ==> (\result == pos && this.digit == \old(this.digit));
    public int parseDIGIT(String s, int pos) {
      char c;
      if (pos < s.length() && isDIGIT(c = s.charAt(pos))) {
        digit = c - '0';
        pos++;
      }
      return pos;
    }

    // RFC 6570 §1.5: DIGIT = %x30-39
    //@ private normal_behavior
    //@   ensures \result <==> isRfc6570Digit(ch);
    //@ pure
    private static boolean isDIGIT(char ch) {
      return ('0' <= ch && ch <= '9');
    }

    // RFC 6570 §1.5: HEXDIG = DIGIT / "A".."F" / "a".."f"
    //@ normal_behavior
    //@   ensures \result <==> isRfc6570HexDig(ch);
    //@ pure
    static boolean isHEXDIG(char ch) {
      return isDIGIT(ch) || ('A' <= ch && ch <= 'F') || ('a' <= ch && ch <= 'f');
    }

    private char pctEncoded;
    private char pctEncodedSurrogate;

    //@ private normal_behavior
    //@   requires s != null && 0 <= pos && pos <= s.length();
    //@   assignable this.pctEncoded, this.pctEncodedSurrogate;
    //@   ensures \result == (isRfc6570PctAt(s,pos) ? pos + rfcPctUnitWidth(s,pos) : pos);
    //@   ensures \result == pos ==> pctEncoded == '\0' && pctEncodedSurrogate == '\0';
    //@   ensures \result - pos == 3 ==> pctEncoded == (char)rfcPctByte(s,pos) && pctEncodedSurrogate == '\0';
    //@   ensures (\result - pos == 6 || \result - pos == 9)
    //@     ==> pctEncoded == rfcPctDecodedScalar(s,pos);
    //@   ensures \result - pos == 12 ==> isRfc3629ValidPair(pctEncoded,pctEncodedSurrogate);
    //@   ensures \result - pos == 12
    //@     ==> rfcPairCodePoint(pctEncoded,pctEncodedSurrogate) == rfcPctDecodedScalar(s,pos);
    //@   ensures \result - pos != 12 ==> pctEncodedSurrogate == '\0';
    private int parsePctEncoded(String s, int pos) {
      pctEncoded = '\0';
      pctEncodedSurrogate = '\0';
      byte[] buffer = new byte[4];
      int count = 0;
      int startPos = pos;
      //@ loop_invariant 0 <= count && count <= 4;
      //@ loop_invariant startPos <= pos && pos <= s.length();
      //@ loop_assigns count, pos, buffer[*], this.pctEncoded, this.pctEncodedSurrogate;
      //@ decreases 4 - count;
      while (count < 4 && pos < s.length() - 2 && s.charAt(pos) == '%' && isHEXDIG(s.charAt(pos + 1)) && isHEXDIG(s.charAt(pos + 2))) {
        buffer[count++] = (byte) Integer.parseInt(s.substring(pos + 1, pos + 3), 16);
        pos += 3;
        ByteBuffer bb = ByteBuffer.wrap(buffer, 0, count);
        CharsetDecoder dec = StandardCharsets.UTF_8.newDecoder();
        CharBuffer chars = CharBuffer.allocate(2);
        CoderResult result = dec.decode(bb, chars, false);
        if (result.isUnderflow() && chars.position() > 0) {
          CoderResult finalResult = dec.decode(bb, chars, true);
          if (finalResult.isUnderflow()) {
            dec.flush(chars);
            chars.flip();
            if (chars.remaining() >= 1) {
              pctEncoded = chars.get();
              if (chars.remaining() >= 1) {
                pctEncodedSurrogate = chars.get();
              }
              return pos;
            }
          }
          break;
        } else if (result.isError()) {
          break;
        }
      }
      if (count > 0) {
        pctEncoded = (char) (buffer[0] & 0xFF);
        return startPos + 3;
      }
      return startPos;
    }

    // RFC 3986 §2.3: unreserved = ALPHA / DIGIT / "-" / "." / "_" / "~"
    //@ private normal_behavior
    //@   ensures \result <==> isRfc6570Unreserved(ch);
    //@ pure
    private static boolean isUnreserved(char ch) {
      return isALPHA(ch) || isDIGIT(ch) || ch == '-' || ch == '.' || ch == '_' || ch == '~';
    }

    // RFC 3986 §2.2: reserved = gen-delims / sub-delims
    //@ private normal_behavior
    //@   ensures \result <==> isRfc6570Reserved(ch);
    //@ pure
    private static boolean isReserved(char ch) {
      return isGenDelims(ch) || isSubDelims(ch);
    }

    // RFC 3986 §2.2: gen-delims = ":" / "/" / "?" / "#" / "[" / "]" / "@"
    //@ private normal_behavior
    //@   ensures \result <==> isRfc6570GenDelims(ch);
    //@ pure
    private static boolean isGenDelims(char ch) {
      return ch == ':' || ch == '/' || ch == '?' || ch == '#' || ch == '[' || ch == ']' || ch == '@';
    }

    // RFC 3986 §2.2: sub-delims = "!" / "$" / "&" / "'" / "(" / ")" / "*" / "+" / "," / ";" / "="
    //@ private normal_behavior
    //@   ensures \result <==> isRfc6570SubDelims(ch);
    //@ pure
    private static boolean isSubDelims(char ch) {
      return ch == '!' || ch == '$' || ch == '&' || ch == '\'' || ch == '(' || ch == ')' || ch == '*' || ch == '+' || ch == ',' || ch == ';' || ch == '=';
    }

    // RFC 6570 §2.1 / RFC 3987 §2.2: iprivate
    //@ private normal_behavior
    //@   ensures \result <==> isRfc6570Iprivate(cp);
    //@ pure
    private static boolean isIprivate(int cp) {
      return (0xE000 <= cp && cp <= 0xF8FF)
        || (0xF0000 <= cp && cp <= 0xFFFFD)
        || (0x100000 <= cp && cp <= 0x10FFFD);
    }

    // RFC 6570 §2.1 / RFC 3987 §2.2: ucschar (all 17 ranges)
    //@ private normal_behavior
    //@   ensures \result <==> isRfc6570Ucschar(cp);
    //@ pure
    private static boolean isUcschar(int cp) {
      return (0xA0 <= cp && cp <= 0xD7FF)
        || (0xF900 <= cp && cp <= 0xFDCF)
        || (0xFDF0 <= cp && cp <= 0xFFEF)
        || (0x10000 <= cp && cp <= 0x1FFFD)
        || (0x20000 <= cp && cp <= 0x2FFFD)
        || (0x30000 <= cp && cp <= 0x3FFFD)
        || (0x40000 <= cp && cp <= 0x4FFFD)
        || (0x50000 <= cp && cp <= 0x5FFFD)
        || (0x60000 <= cp && cp <= 0x6FFFD)
        || (0x70000 <= cp && cp <= 0x7FFFD)
        || (0x80000 <= cp && cp <= 0x8FFFD)
        || (0x90000 <= cp && cp <= 0x9FFFD)
        || (0xA0000 <= cp && cp <= 0xAFFFD)
        || (0xB0000 <= cp && cp <= 0xBFFFD)
        || (0xC0000 <= cp && cp <= 0xCFFFD)
        || (0xD0000 <= cp && cp <= 0xDFFFD)
        || (0xE1000 <= cp && cp <= 0xEFFFD);
    }

    public /*@ nullable @*/ StringBuilder literals;
    //@ private normal_behavior
    //@   ensures \result <==> isRfc6570AsciiLiteral(ch);
    //@ pure
    private static boolean isAsciiLiteral(char ch) {
        return ch == 0x21
            || (0x23 <= ch && ch <= 0x24)
            || (0x26 <= ch && ch <= 0x3B)
            || ch == 0x3D
            || (0x3F <= ch && ch <= 0x5B)
            || ch == 0x5D
            || ch == 0x5F
            || (0x61 <= ch && ch <= 0x7A)
            || ch == 0x7E;
    }
    // RFC 6570 §2.1, Verified Erratum ID 6937 (%x27), & RFC 3629 §4 (reject unpaired UTF-16 surrogates)
    //@ public behavior
    //@   requires s != null && 0 <= pos && pos <= s.length();
    //@   assignable this.literals;
    //@   ensures pos <= \result && \result <= s.length() && this.literals != null;
    //@   ensures (\result == pos) <==> (rfcLiteralWidth(s,pos) == 0);
    //@   ensures rfcLiteralWidth(s,\result) == 0;
    //@   ensures \result == pos ==> this.literals.length() == 0;
    //@   ensures \result > pos ==> this.literals.length() > 0;
    //@   signals_only IllegalArgumentException;
    public int parseLiterals(String s, int pos) {
      literals = new StringBuilder();
      //@ loop_invariant \old(pos) <= pos && pos <= s.length();
      //@ loop_invariant literals != null;
      //@ decreases s.length() - pos;
      while (pos < s.length()) {
        //@ ghost int tokenStart = pos;
        char ch = s.charAt(pos);
        if (isAsciiLiteral(ch)) {
          pos++;
          encodeChar(ch, CharSet.LITERALS, literals);
        } else if (Character.isSurrogate(ch)) {
          if (!Character.isHighSurrogate(ch) || pos >= s.length() - 1 || !Character.isLowSurrogate(s.charAt(pos + 1))) {
            throw new IllegalArgumentException("Invalid UTF-16 surrogate sequence in template");
          }
          int cp = Character.toCodePoint(ch, s.charAt(pos + 1));
          if (isUcschar(cp) || isIprivate(cp)) {
            pctEncode(s.substring(pos, pos + 2), literals);
            pos += 2;
          } else {
            break;
          }
        } else if (isUcschar(ch) || isIprivate(ch)) {
          pctEncode(s.substring(pos, pos + 1), literals);
          pos++;
        } else if (pos < s.length() - 2 && ch == '%' && isHEXDIG(s.charAt(pos + 1)) && isHEXDIG(s.charAt(pos + 2))) {
          literals.append(s, pos, pos + 3);
          pos += 3;
        } else {
          break;
        }
        //@ assert pos - tokenStart == rfcLiteralWidth(s,tokenStart);
      }
      return pos;
    }

    // RFC 6570 §2.2: operator = op-level2 / op-level3 / op-reserve
    //@ private normal_behavior
    //@   ensures \result <==> isRfc6570Operator(ch);
    //@ pure
    private static boolean isOperator(char ch) {
      return isOpLevel2(ch) || isOpLevel3(ch) || isOpReserve(ch);
    }

    // RFC 6570 §2.2: op-level2 = "+" / "#"
    //@ private normal_behavior
    //@   ensures \result <==> isRfc6570OpLevel2(ch);
    //@ pure
    private static boolean isOpLevel2(char ch) {
      return ch == '+' || ch == '#';
    }

    // RFC 6570 §2.2: op-level3 = "." / "/" / ";" / "?" / "&"
    //@ private normal_behavior
    //@   ensures \result <==> isRfc6570OpLevel3(ch);
    //@ pure
    private static boolean isOpLevel3(char ch) {
      return ch == '.' || ch == '/' || ch == ';' || ch == '?' || ch == '&';
    }

    // RFC 6570 §2.2: op-reserve = "=" / "," / "!" / "@" / "|"
    //@ private normal_behavior
    //@   ensures \result <==> isRfc6570OpReserve(ch);
    //@ pure
    private static boolean isOpReserve(char ch) {
      return ch == '=' || ch == ',' || ch == '!' || ch == '@' || ch == '|';
    }

    public int parseVariableList(String s, int pos) {
      int idx = parseVarspec(s, pos);
      if (idx > pos) {
        if (expressionVarspecs != null) {
          expressionVarspecs.add(varspec);
        }
        pos = idx;
        //@ loop_invariant \old(pos) <= pos && pos <= s.length();
        //@ decreases s.length() - pos;
        while (pos < s.length() && s.charAt(pos) == ',' && (idx = parseVarspec(s, pos + 1)) > pos + 1) {
          if (expressionVarspecs != null) {
            expressionVarspecs.add(varspec);
          }
          pos = idx;
        }
      }
      return pos;
    }

    public /*@ nullable @*/ Varspec varspec;

    //@ public normal_behavior
    //@   requires s != null && 0 <= pos && pos <= s.length();
    //@   ensures pos <= \result && \result <= s.length();
    //@   ensures (\result > pos) <==> (rfcVarcharWidth(s,pos) > 0);
    //@   ensures (\result == pos) <==> (varspec == null);
    //@   ensures \result > pos ==> varspec != null;
    //@   ensures \result > pos ==> (varspec.varname.length() > 0
    //@     && varspec.varname.length() <= \result-pos
    //@     && isRfc6570Varname(s,pos,pos+varspec.varname.length()));
    //@   ensures \result > pos ==> (\forall int j; 0 <= j && j < varspec.varname.length();
    //@     varspec.varname.charAt(j) == s.charAt(pos+j));
    //@   ensures \result > pos ==> (varspec.maxLength == -1 || (1 <= varspec.maxLength && varspec.maxLength <= 9999));
    //@   ensures \result > pos && varspec.exploded ==> (varspec.maxLength == -1
    //@     && \result-pos-varspec.varname.length() == 1 && s.charAt(\result-1) == '*');
    //@   ensures \result > pos && varspec.maxLength > 0 ==>
    //@     (\result-pos-varspec.varname.length() >= 2 && \result-pos-varspec.varname.length() <= 5
    //@      && s.charAt(pos+varspec.varname.length()) == ':'
    //@      && varspec.maxLength == rfcMaxLengthValue(s,pos+varspec.varname.length()+1,
    //@         \result-pos-varspec.varname.length()-1));
    //@   ensures \result > pos && !varspec.exploded && varspec.maxLength == -1
    //@     ==> \result-pos == varspec.varname.length();
    public int parseVarspec(String s, int pos) {
      varspec = null;
      int idx = parseVarname(s, pos);
      if (idx > pos) {
        String varname = s.substring(pos, idx);
        pos = parseModifierLevel4(s, idx);
        varspec = new Varspec(varname, sb.toString(), maxLength, exploded);
      }
      return pos;
    }

    private /*@ nullable @*/ StringBuilder sb;

    //@ public normal_behavior
    //@   requires s != null && 0 <= pos && pos <= s.length();
    //@   ensures pos <= \result && \result <= s.length();
    //@   ensures (\result > pos) <==> (rfcVarcharWidth(s,pos) > 0);
    //@   ensures \result > pos ==> isRfc6570Varname(s,pos,\result);
    //@   ensures rfcVarcharWidth(s,\result) == 0;
    //@   ensures \result > pos && \result < s.length() && s.charAt(\result) == '.'
    //@     ==> rfcVarcharWidth(s,\result + 1) == 0;
    public int parseVarname(String s, int pos) {
      sb = new StringBuilder();
      int idx = parseVarchar(s, pos);
      //@ loop_invariant \old(pos) <= pos && pos <= idx && idx <= s.length();
      //@ loop_invariant sb != null;
      //@ decreases (\bigint)s.length() - pos + (idx > pos ? 1 : 0);
      while (idx > pos) {
        pos = idx;
        if (pos < s.length() && s.charAt(pos) == '.') {
          int savedLen = sb.length();
          sb.append('.');
          int j = parseVarchar(s, pos + 1);
          if (j > pos + 1) {
            idx = j;
          } else {
            sb.setLength(savedLen);
          }
        } else {
          idx = parseVarchar(s, pos);
        }
      }
      return idx;
    }

    //@ private normal_behavior
    //@   requires s != null && 0 <= pos && pos <= s.length() && sb != null;
    //@   ensures \result == (isRfc6570PctAt(s,pos) ? pos + rfcPctUnitWidth(s,pos)
    //@     : pos + rfcVarcharWidth(s,pos));
    //@   ensures sb == \old(sb) && sb != null;
    //@   ensures sb.length() == \old(sb.length()) +
    //@     (\result == pos ? 0 : \result-pos == 12 ? 2 : 1);
    //@   ensures (\forall int j; 0 <= j && j < \old(sb.length()); sb.charAt(j) == \old(sb.charAt(j)));
    //@   ensures \result-pos == 1 ==> sb.charAt(\old(sb.length())) == s.charAt(pos);
    //@   ensures \result-pos == 3 ==> sb.charAt(\old(sb.length())) == (char)rfcPctByte(s,pos);
    //@   ensures (\result-pos == 6 || \result-pos == 9)
    //@     ==> sb.charAt(\old(sb.length())) == rfcPctDecodedScalar(s,pos);
    //@   ensures \result-pos == 12 ==> isRfc3629ValidPair(sb.charAt(\old(sb.length())),sb.charAt(\old(sb.length())+1));
    //@   ensures \result-pos == 12 ==> rfcPairCodePoint(sb.charAt(\old(sb.length())),sb.charAt(\old(sb.length())+1))
    //@     == rfcPctDecodedScalar(s,pos);
    private int parseVarchar(String s, int pos) {
      if (pos < s.length()) {
        char ch = s.charAt(pos);
        if (isALPHA(ch) || isDIGIT(ch) || ch == '_')  {
          sb.append(ch);
          pos++;
        } else {
          int idx = parsePctEncoded(s, pos);
          if (idx > pos) {
            sb.append(pctEncoded);
            if (pctEncodedSurrogate != '\0') {
              sb.append(pctEncodedSurrogate);
            }
            pos = idx;
          }
        }
      }
      return pos;
    }

    //@ spec_public
    private boolean exploded;

    // RFC 6570 §2.4: modifier-level4 = prefix / explode
    //@ public normal_behavior
    //@   requires s != null && 0 <= pos && pos <= s.length();
    //@   assignable this.exploded, this.maxLength, this.digit;
    //@   ensures pos <= \result && \result <= s.length();
    //@   ensures this.maxLength == -1 || (1 <= this.maxLength && this.maxLength <= 9999);
    //@   ensures this.exploded ==> this.maxLength == -1;
    //@   ensures this.exploded <==> (pos < s.length() && s.charAt(pos) == '*');
    //@   ensures \result == (this.exploded ? pos + 1
    //@     : (pos < s.length() && s.charAt(pos) == ':' && rfcMaxLengthWidth(s,pos+1) > 0
    //@         ? pos + 1 + rfcMaxLengthWidth(s,pos+1) : pos));
    //@   ensures this.maxLength == ((\result > pos && !this.exploded)
    //@       ? rfcMaxLengthValue(s,pos+1,\result-pos-1) : -1);
    public int parseModifierLevel4(String s, int pos) {
      exploded = false;
      maxLength = -1;
      int idx = parsePrefixModifier(s, pos);
      if (idx > pos) {
        pos = idx;
      } else if (pos < s.length() && isExplode(s.charAt(pos))) {
        exploded = true;
        pos++;
      }
      return pos;
    }

    // RFC 6570 §2.4.1: prefix = ":" max-length
    //@ public normal_behavior
    //@   requires s != null && 0 <= pos && pos <= s.length();
    //@   assignable this.maxLength, this.digit;
    //@   ensures pos <= \result && \result <= s.length();
    //@   ensures \result == ((pos < s.length() && s.charAt(pos) == ':'
    //@     && rfcMaxLengthWidth(s, pos + 1) > 0)
    //@       ? pos + 1 + rfcMaxLengthWidth(s, pos + 1) : pos);
    //@   ensures \result > pos ==> (1 <= this.maxLength && this.maxLength <= 9999
    //@     && this.maxLength == rfcMaxLengthValue(s, pos + 1, \result - pos - 1));
    //@   ensures \result == pos ==> this.maxLength == \old(this.maxLength);
    public int parsePrefixModifier(String s, int pos) {
      if (pos < s.length() && s.charAt(pos) == ':') {
        int idx = parseMaxLength(s, pos + 1);
        if (idx > pos + 1) {
          pos = idx;
        }
      }
      return pos;
    }

    //@ spec_public
    private int maxLength;

    // RFC 6570 §2.4.1: max-length = %x31-39 0*3DIGIT (strictly 1..9999; leading '0' rejected)
    //@ public normal_behavior
    //@   requires s != null && 0 <= pos && pos <= s.length();
    //@   assignable this.maxLength, this.digit;
    //@   ensures pos <= \result && \result <= s.length();
    //@   ensures \result == pos + rfcMaxLengthWidth(s, pos);
    //@   ensures \result > pos ==> (1 <= this.maxLength && this.maxLength <= 9999
    //@     && this.maxLength == rfcMaxLengthValue(s, pos, \result - pos));
    //@   ensures \result == pos ==> this.maxLength == \old(this.maxLength);
    public int parseMaxLength(String s, int pos) {
      if (pos < s.length()) {
        char ch = s.charAt(pos);
        if ('1' <= ch && ch <= '9') {
          pos++;
          maxLength = ch - '0';
          //@ loop_invariant 0 <= i && i <= 3;
          //@ loop_invariant \old(pos) < pos && pos <= s.length() && pos - \old(pos) <= 1 + i;
          //@ loop_invariant pos - \old(pos) <= rfcMaxLengthWidth(s, \old(pos));
          //@ loop_invariant maxLength == rfcMaxLengthValue(s, \old(pos), pos - \old(pos));
          //@ loop_invariant pos - \old(pos) == 1 + i || pos - \old(pos) == rfcMaxLengthWidth(s, \old(pos));
          //@ loop_invariant 1 <= maxLength;
          //@ loop_invariant (i == 0 ==> maxLength <= 9) && (i == 1 ==> maxLength <= 99) && (i == 2 ==> maxLength <= 999) && (i == 3 ==> maxLength <= 9999);
          //@ loop_assigns i, pos, maxLength, this.digit;
          //@ decreases 3 - i;
          for (int i = 0;i < 3;i++) {
            if (parseDIGIT(s, pos) > pos) {
              maxLength = maxLength * 10 + digit;
              pos++;
            }
          }
        }
      }
      return pos;
    }

    // RFC 6570 §2.4.2: explode = "*"
    //@ private normal_behavior
    //@   ensures \result <==> (ch == '*');
    //@ pure
    private static boolean isExplode(char ch) {
      return ch == '*';
    }
  }

  private final List<Term> terms;

  public UriTemplateImpl() {
    this.terms = Collections.emptyList();
  }

  public UriTemplateImpl(List<Term> terms) {
    this.terms = Collections.unmodifiableList(new ArrayList<>(terms));
  }

  //@ private normal_behavior
  //@   requires s != null && len == s.length() && 0 <= i;
  //@   assignable \nothing;
  //@   ensures \result <==> isRfc6570PctAt(s, i);
  //@ pure
  private static boolean isPctAt(String s, int i, int len) {
    return i < len - 2
      && s.charAt(i) == '%'
      && Parser.isHEXDIG(s.charAt(i + 1))
      && Parser.isHEXDIG(s.charAt(i + 2));
  }

  //@ private normal_behavior
  //@   requires isRfc6570HexDig(ch);
  //@   assignable \nothing;
  //@   ensures 0 <= \result && \result <= 15;
  //@   ensures \result == rfcHexValue(ch);
  //@ pure
  private static int hexDigitValue(char ch) {
    if (ch >= '0' && ch <= '9') {
      return ch - '0';
    } else if (ch >= 'A' && ch <= 'F') {
      return 10 + (ch - 'A');
    } else {
      return 10 + (ch - 'a');
    }
  }

  //@ private normal_behavior
  //@   requires s != null && len == s.length() && 0 <= i;
  //@   assignable \nothing;
  //@   ensures -1 <= \result && \result <= 255;
  //@   ensures \result == rfcPctByte(s,i);
  //@ pure
  private static int pctByteAt(String s, int i, int len) {
    if (!isPctAt(s, i, len)) {
      return -1;
    }
    return hexDigitValue(s.charAt(i + 1)) * 16 + hexDigitValue(s.charAt(i + 2));
  }

  //@ private normal_behavior
  //@   requires s != null && len == s.length() && 0 <= i;
  //@   assignable \nothing;
  //@   ensures \result <==> isRfc3629Continuation(rfcPctByte(s,i));
  //@ pure
  private static boolean isPctContAt(String s, int i, int len) {
    int b = pctByteAt(s, i, len);
    return 0x80 <= b && b <= 0xBF;
  }

  //@ private normal_behavior
  //@   requires s != null && len == s.length() && 0 <= i;
  //@   assignable \nothing;
  //@   ensures \result <==> isRfc3629SecondByte(lead,rfcPctByte(s,i));
  //@ pure
  private static boolean isPctSecondAt(String s, int i, int len, int lead) {
    int b = pctByteAt(s, i, len);
    return 0x80 <= b && b <= 0xBF
      && 0xC2 <= lead && lead <= 0xF4
      && (lead != 0xE0 || b >= 0xA0)
      && (lead != 0xED || b <= 0x9F)
      && (lead != 0xF0 || b >= 0x90)
      && (lead != 0xF4 || b <= 0x8F);
  }

  // RFC 6570 §2.4.1 & RFC 3629 §4: truncate by Unicode code points; never split surrogate pairs
  // or percent-encoded triplets (%HH); reject unpaired surrogates
  //@ private behavior
  //@   requires s != null && maxCodePoints >= 1;
  //@   assignable \nothing;
  //@   ensures \result != null && \result.length() <= s.length();
  //@   ensures (\forall int j; 0 <= j && j < \result.length(); \result.charAt(j) == s.charAt(j));
  //@   ensures s.length() > 0 ==> \result.length() > 0;
  //@   ensures \result.length() >= (maxCodePoints < s.length() ? maxCodePoints : s.length());
  //@   ensures \result.length() <= 12L * maxCodePoints;
  //@   ensures \result.length() > 0 ==> !isRfc3629HighSurrogate(\result.charAt(\result.length() - 1));
  //@   ensures \result.length() >= 1 ==> !(\result.length() < s.length() && isRfc6570PctAt(s,\result.length()-1));
  //@   ensures \result.length() >= 2 ==> !(\result.length() < s.length() && isRfc6570PctAt(s,\result.length()-2));
  //@   signals_only IllegalArgumentException;
  private static String truncateCodePoints(String s, int maxCodePoints) {
    int count = 0;
    int i = 0;
    int len = s.length();
    //@ loop_invariant 0 <= i && i <= len;
    //@ loop_invariant 0 <= count && count <= maxCodePoints;
    //@ loop_invariant count <= i && i <= 12L * count;
    //@ loop_invariant i == 0 || !isRfc3629HighSurrogate(s.charAt(i - 1));
    //@ loop_invariant i >= 1 && i < len ==> !isRfc6570PctAt(s,i-1);
    //@ loop_invariant i >= 2 && i < len ==> !isRfc6570PctAt(s,i-2);
    //@ loop_assigns i, count;
    //@ decreases len - i;
    while (i < len && count < maxCodePoints) {
      //@ ghost int tokenStart = i;
      char ch = s.charAt(i);
      if (ch >= '\uD800' && ch <= '\uDBFF') {
        if (i >= len - 1 || !(s.charAt(i + 1) >= '\uDC00' && s.charAt(i + 1) <= '\uDFFF')) {
          throw new IllegalArgumentException("Unpaired UTF-16 surrogate");
        }
        i += 2;
      } else if (ch >= '\uDC00' && ch <= '\uDFFF') {
        throw new IllegalArgumentException("Unpaired UTF-16 surrogate");
      } else if (isPctAt(s, i, len)) {
        int b0 = pctByteAt(s, i, len);
        if (0xC2 <= b0 && b0 <= 0xDF && i <= len - 6
          && isPctSecondAt(s, i + 3, len, b0)) {
          i += 6;
        } else if (0xE0 <= b0 && b0 <= 0xEF && i <= len - 9
          && isPctSecondAt(s, i + 3, len, b0)
          && isPctContAt(s, i + 6, len)) {
          i += 9;
        } else if (0xF0 <= b0 && b0 <= 0xF4 && i <= len - 12
          && isPctSecondAt(s, i + 3, len, b0)
          && isPctContAt(s, i + 6, len)
          && isPctContAt(s, i + 9, len)) {
          i += 12;
        } else {
          i += 3;
        }
        //@ assert i - tokenStart == rfcPctUnitWidth(s,tokenStart);
      } else {
        i++;
      }
      //@ assert 1 <= i - tokenStart && i - tokenStart <= 12;
      //@ assert isRfc3629HighSurrogate(ch) ==> i - tokenStart == 2;
      //@ assert !isRfc3629Surrogate(ch) && !isRfc6570PctAt(s,tokenStart) ==> i - tokenStart == 1;
      count++;
    }
    return i < len ? s.substring(0, i) : s;
  }

  @Override
  public String expandToString(Variables variables, ExpandOptions options) {
    return expandToString(variables, options.getAllowVariableMiss());
  }

  @Override
  public String expandToString(Variables variables) {
    return expandToString(variables, true);
  }

  private String expandToString(Variables variables, boolean allowVariableMiss) {
    StringBuilder sb = new StringBuilder();
    for (Term term : terms) {
      if (term instanceof Literals) {
        sb.append(((Literals)term).value);
      } else {
        Expression expression = (Expression) term;
        expression.operator.expand(expression.value, variables, allowVariableMiss, sb);
      }
    }
    return sb.toString();
  }

  // RFC 3629 §4 & RFC 6570 §3.1/§3.2.1: encode scalar values, preserve valid pct-encoded triplets when allowed, reject unpaired surrogates
  //@ private behavior
  //@   requires s != null && allowedSet != null && buff != null;
  //@   requires buff.length() <= Integer.MAX_VALUE - 9L * s.length();
  //@   assignable buff.objectState;
  //@   ensures buff.length() >= \old(buff.length());
  //@   ensures (\forall int j; 0 <= j && j < \old(buff.length()); buff.charAt(j) == \old(buff.charAt(j)));
  //@   ensures s.length() == 0 ==> buff.length() == \old(buff.length());
  //@   ensures s.length() > 0 ==> buff.length() > \old(buff.length());
  //@   ensures buff.length() - \old(buff.length()) <= 9L * s.length();
  //@   signals_only IllegalArgumentException;
  private static void encodeString(String s, CharSet allowedSet, boolean allowPctEncoded, StringBuilder buff) {
    int i = 0;
    int len = s.length();
    //@ loop_invariant 0 <= i && i <= len;
    //@ loop_invariant buff.length() >= \old(buff.length());
    //@ loop_invariant i == 0 ==> buff.length() == \old(buff.length());
    //@ loop_invariant i > 0 ==> buff.length() > \old(buff.length());
    //@ loop_invariant buff.length() - \old(buff.length()) <= 9L * i;
    //@ loop_invariant buff.length() <= Integer.MAX_VALUE - 9L * (len - i);
    //@ loop_invariant (\forall int j; 0 <= j && j < \old(buff.length()); buff.charAt(j) == \old(buff.charAt(j)));
    //@ loop_assigns i, buff.objectState;
    //@ decreases len - i;
    while (i < len) {
      char ch = s.charAt(i++);
      if (ch >= '\uD800' && ch <= '\uDFFF') {
        if (ch > '\uDBFF' || i >= len || !(s.charAt(i) >= '\uDC00' && s.charAt(i) <= '\uDFFF')) {
          throw new IllegalArgumentException("Unpaired UTF-16 surrogate");
        }
        PCT_ENCODER.encodeChars(ch, s.charAt(i++), buff);
      } else if (allowPctEncoded && ch == '%' && i < len - 1 && isHEXDIG(s.charAt(i)) && isHEXDIG(s.charAt(i + 1))) {
        buff.append(ch);
        buff.append(s.charAt(i));
        buff.append(s.charAt(i + 1));
        i += 2;
      } else {
        encodeChar(ch, allowedSet, buff);
      }
    }
  }

  // RFC 3629 §4 & RFC 6570 §3.1/§3.2.1: emit allowed char directly or UTF-8 pct-encode (1..3 bytes -> 3..9 chars)
  //@ private behavior
  //@   requires allowedSet != null && buff != null;
  //@   requires buff.length() <= Integer.MAX_VALUE - 9;
  //@   assignable buff.objectState;
  //@   ensures buff.length() >= \old(buff.length()) + 1;
  //@   ensures buff.length() <= \old(buff.length()) + 9;
  //@   ensures (\forall int j; 0 <= j && j < \old(buff.length()); buff.charAt(j) == \old(buff.charAt(j)));
  //@   signals_only IllegalArgumentException;
  private static void encodeChar(char ch, CharSet allowedSet, StringBuilder buff) {
    if (allowedSet.contains(ch)) {
      //@ ghost int oldLen = buff.length();
      buff.append(ch);
      //@ assert buff.length() == oldLen + 1;
      //@ assert (\forall int j; 0 <= j && j < oldLen; buff.charAt(j) == \old(buff.charAt(j)));
    } else {
      PCT_ENCODER.encodeChar(ch, buff);
    }
  }

  private static final PctEncoder PCT_ENCODER = new PctEncoder();

  private static class PctEncoder {

    // RFC 3629 §3 & §4: stateless UTF-8 percent-encoder (no mutable buffers or ThreadLocal state)
    //@ private normal_behavior
    //@   requires buff != null && 0 <= octet && octet <= 255;
    //@   requires buff.length() <= Integer.MAX_VALUE - 3;
    //@   assignable buff.objectState;
    //@   ensures buff.length() == \old(buff.length()) + 3;
    //@   ensures (\forall int j; 0 <= j && j < \old(buff.length()); buff.charAt(j) == \old(buff.charAt(j)));
    //@   ensures buff.charAt(\old(buff.length())) == '%';
    //@   ensures buff.charAt(\old(buff.length()) + 1) == rfcUpperHexDigit(octet / 16);
    //@   ensures buff.charAt(\old(buff.length()) + 2) == rfcUpperHexDigit(octet % 16);
    private static void pctEncodeOctet(int octet, StringBuilder buff) {
      int high = octet / 16;
      int low = octet % 16;
      buff.append('%');
      buff.append(high < 10 ? (char) ('0' + high) : (char) ('A' + high - 10));
      buff.append(low < 10 ? (char) ('0' + low) : (char) ('A' + low - 10));
    }

    //@ private normal_behavior
    //@   requires buff != null && 0 <= cp && cp <= 0x10FFFF;
    //@   requires !(0xD800 <= cp && cp <= 0xDFFF);
    //@   requires buff.length() <= Integer.MAX_VALUE - 3L * rfcUtf8Width(cp);
    //@   assignable buff.objectState;
    //@   ensures buff.length() == \old(buff.length()) + 3L * rfcUtf8Width(cp);
    //@   ensures (\forall int j; 0 <= j && j < \old(buff.length()); buff.charAt(j) == \old(buff.charAt(j)));
    //@   ensures cp <= 0x7F ==>
    //@     (buff.charAt(\old(buff.length())) == '%'
    //@      && buff.charAt(\old(buff.length()) + 1) == rfcUpperHexDigit(cp / 16)
    //@      && buff.charAt(\old(buff.length()) + 2) == rfcUpperHexDigit(cp % 16));
    //@   ensures (0x80 <= cp && cp <= 0x7FF) ==>
    //@     (buff.charAt(\old(buff.length())) == '%'
    //@      && buff.charAt(\old(buff.length()) + 1) == rfcUpperHexDigit((0xC0 + cp / 64) / 16)
    //@      && buff.charAt(\old(buff.length()) + 2) == rfcUpperHexDigit((0xC0 + cp / 64) % 16)
    //@      && buff.charAt(\old(buff.length()) + 3) == '%'
    //@      && buff.charAt(\old(buff.length()) + 4) == rfcUpperHexDigit((0x80 + cp % 64) / 16)
    //@      && buff.charAt(\old(buff.length()) + 5) == rfcUpperHexDigit((0x80 + cp % 64) % 16));
    //@   ensures (0x800 <= cp && cp <= 0xFFFF) ==>
    //@     (buff.charAt(\old(buff.length())) == '%'
    //@      && buff.charAt(\old(buff.length()) + 1) == rfcUpperHexDigit((0xE0 + cp / 4096) / 16)
    //@      && buff.charAt(\old(buff.length()) + 2) == rfcUpperHexDigit((0xE0 + cp / 4096) % 16)
    //@      && buff.charAt(\old(buff.length()) + 3) == '%'
    //@      && buff.charAt(\old(buff.length()) + 4) == rfcUpperHexDigit((0x80 + (cp / 64) % 64) / 16)
    //@      && buff.charAt(\old(buff.length()) + 5) == rfcUpperHexDigit((0x80 + (cp / 64) % 64) % 16)
    //@      && buff.charAt(\old(buff.length()) + 6) == '%'
    //@      && buff.charAt(\old(buff.length()) + 7) == rfcUpperHexDigit((0x80 + cp % 64) / 16)
    //@      && buff.charAt(\old(buff.length()) + 8) == rfcUpperHexDigit((0x80 + cp % 64) % 16));
    //@   ensures (0x10000 <= cp) ==>
    //@     (buff.charAt(\old(buff.length())) == '%'
    //@      && buff.charAt(\old(buff.length()) + 1) == rfcUpperHexDigit((0xF0 + cp / 262144) / 16)
    //@      && buff.charAt(\old(buff.length()) + 2) == rfcUpperHexDigit((0xF0 + cp / 262144) % 16)
    //@      && buff.charAt(\old(buff.length()) + 3) == '%'
    //@      && buff.charAt(\old(buff.length()) + 4) == rfcUpperHexDigit((0x80 + (cp / 4096) % 64) / 16)
    //@      && buff.charAt(\old(buff.length()) + 5) == rfcUpperHexDigit((0x80 + (cp / 4096) % 64) % 16)
    //@      && buff.charAt(\old(buff.length()) + 6) == '%'
    //@      && buff.charAt(\old(buff.length()) + 7) == rfcUpperHexDigit((0x80 + (cp / 64) % 64) / 16)
    //@      && buff.charAt(\old(buff.length()) + 8) == rfcUpperHexDigit((0x80 + (cp / 64) % 64) % 16)
    //@      && buff.charAt(\old(buff.length()) + 9) == '%'
    //@      && buff.charAt(\old(buff.length()) + 10) == rfcUpperHexDigit((0x80 + cp % 64) / 16)
    //@      && buff.charAt(\old(buff.length()) + 11) == rfcUpperHexDigit((0x80 + cp % 64) % 16));
    private static void encodeCodePoint(int cp, StringBuilder buff) {
      if (cp <= 0x7F) {
        pctEncodeOctet(cp, buff);
      } else if (cp <= 0x7FF) {
        pctEncodeOctet(0xC0 + cp / 64, buff);
        pctEncodeOctet(0x80 + cp % 64, buff);
      } else if (cp <= 0xFFFF) {
        pctEncodeOctet(0xE0 + cp / 4096, buff);
        pctEncodeOctet(0x80 + (cp / 64) % 64, buff);
        pctEncodeOctet(0x80 + cp % 64, buff);
      } else {
        pctEncodeOctet(0xF0 + cp / 262144, buff);
        pctEncodeOctet(0x80 + (cp / 4096) % 64, buff);
        pctEncodeOctet(0x80 + (cp / 64) % 64, buff);
        pctEncodeOctet(0x80 + cp % 64, buff);
      }
    }

    // RFC 3629 §4: lone UTF-16 surrogate MUST be rejected with IllegalArgumentException
    //@ exceptional_behavior
    //@   requires buff != null && isRfc3629Surrogate(ch);
    //@   assignable \nothing;
    //@   signals_only IllegalArgumentException;
    //@ also normal_behavior
    //@   requires buff != null && !isRfc3629Surrogate(ch);
    //@   requires buff.length() <= Integer.MAX_VALUE - 9;
    //@   assignable buff.objectState;
    //@   ensures buff.length() == \old(buff.length()) + 3L * rfcUtf8Width((int)ch);
    //@   ensures (\forall int j; 0 <= j && j < \old(buff.length()); buff.charAt(j) == \old(buff.charAt(j)));
    //@   ensures ((int)ch) <= 0x7F ==>
    //@     (buff.charAt(\old(buff.length())) == '%'
    //@      && buff.charAt(\old(buff.length()) + 1) == rfcUpperHexDigit(((int)ch) / 16)
    //@      && buff.charAt(\old(buff.length()) + 2) == rfcUpperHexDigit(((int)ch) % 16));
    //@   ensures (0x80 <= ((int)ch) && ((int)ch) <= 0x7FF) ==>
    //@     (buff.charAt(\old(buff.length())) == '%'
    //@      && buff.charAt(\old(buff.length()) + 1) == rfcUpperHexDigit((0xC0 + ((int)ch) / 64) / 16)
    //@      && buff.charAt(\old(buff.length()) + 2) == rfcUpperHexDigit((0xC0 + ((int)ch) / 64) % 16)
    //@      && buff.charAt(\old(buff.length()) + 3) == '%'
    //@      && buff.charAt(\old(buff.length()) + 4) == rfcUpperHexDigit((0x80 + ((int)ch) % 64) / 16)
    //@      && buff.charAt(\old(buff.length()) + 5) == rfcUpperHexDigit((0x80 + ((int)ch) % 64) % 16));
    //@   ensures (0x800 <= ((int)ch)) ==>
    //@     (buff.charAt(\old(buff.length())) == '%'
    //@      && buff.charAt(\old(buff.length()) + 1) == rfcUpperHexDigit((0xE0 + ((int)ch) / 4096) / 16)
    //@      && buff.charAt(\old(buff.length()) + 2) == rfcUpperHexDigit((0xE0 + ((int)ch) / 4096) % 16)
    //@      && buff.charAt(\old(buff.length()) + 3) == '%'
    //@      && buff.charAt(\old(buff.length()) + 4) == rfcUpperHexDigit((0x80 + (((int)ch) / 64) % 64) / 16)
    //@      && buff.charAt(\old(buff.length()) + 5) == rfcUpperHexDigit((0x80 + (((int)ch) / 64) % 64) % 16)
    //@      && buff.charAt(\old(buff.length()) + 6) == '%'
    //@      && buff.charAt(\old(buff.length()) + 7) == rfcUpperHexDigit((0x80 + ((int)ch) % 64) / 16)
    //@      && buff.charAt(\old(buff.length()) + 8) == rfcUpperHexDigit((0x80 + ((int)ch) % 64) % 16));
    void encodeChar(char ch, StringBuilder buff) {
      if (ch >= '\uD800' && ch <= '\uDFFF') {
        throw new IllegalArgumentException("Unpaired UTF-16 surrogate");
      }
      //@ assert 0 <= (int)ch && (int)ch <= 0xFFFF && rfcUtf8Width((int)ch) <= 3;
      encodeCodePoint(ch, buff);
    }

    // RFC 3629 §4: only valid (high, low) surrogate pairs may be encoded together
    //@ exceptional_behavior
    //@   requires buff != null && !isRfc3629ValidPair(ch1, ch2);
    //@   assignable \nothing;
    //@   signals_only IllegalArgumentException;
    //@ also normal_behavior
    //@   requires buff != null && isRfc3629ValidPair(ch1, ch2);
    //@   requires buff.length() <= Integer.MAX_VALUE - 12;
    //@   assignable buff.objectState;
    //@   ensures buff.length() == \old(buff.length()) + 3L * rfcUtf8Width(rfcPairCodePoint(ch1,ch2));
    //@   ensures (\forall int j; 0 <= j && j < \old(buff.length()); buff.charAt(j) == \old(buff.charAt(j)));
    //@   ensures buff.charAt(\old(buff.length())) == '%'
    //@     && buff.charAt(\old(buff.length()) + 1) == rfcUpperHexDigit((0xF0 + rfcPairCodePoint(ch1,ch2) / 262144) / 16)
    //@     && buff.charAt(\old(buff.length()) + 2) == rfcUpperHexDigit((0xF0 + rfcPairCodePoint(ch1,ch2) / 262144) % 16)
    //@     && buff.charAt(\old(buff.length()) + 3) == '%'
    //@     && buff.charAt(\old(buff.length()) + 4) == rfcUpperHexDigit((0x80 + (rfcPairCodePoint(ch1,ch2) / 4096) % 64) / 16)
    //@     && buff.charAt(\old(buff.length()) + 5) == rfcUpperHexDigit((0x80 + (rfcPairCodePoint(ch1,ch2) / 4096) % 64) % 16)
    //@     && buff.charAt(\old(buff.length()) + 6) == '%'
    //@     && buff.charAt(\old(buff.length()) + 7) == rfcUpperHexDigit((0x80 + (rfcPairCodePoint(ch1,ch2) / 64) % 64) / 16)
    //@     && buff.charAt(\old(buff.length()) + 8) == rfcUpperHexDigit((0x80 + (rfcPairCodePoint(ch1,ch2) / 64) % 64) % 16)
    //@     && buff.charAt(\old(buff.length()) + 9) == '%'
    //@     && buff.charAt(\old(buff.length()) + 10) == rfcUpperHexDigit((0x80 + rfcPairCodePoint(ch1,ch2) % 64) / 16)
    //@     && buff.charAt(\old(buff.length()) + 11) == rfcUpperHexDigit((0x80 + rfcPairCodePoint(ch1,ch2) % 64) % 16);
    void encodeChars(char ch1, char ch2, StringBuilder buff) {
      if (!(ch1 >= '\uD800' && ch1 <= '\uDBFF') || !(ch2 >= '\uDC00' && ch2 <= '\uDFFF')) {
        throw new IllegalArgumentException("Unpaired UTF-16 surrogate");
      }
      int cp = 0x10000 + (ch1 - 0xD800) * 1024 + (ch2 - 0xDC00);
      encodeCodePoint(cp, buff);
    }
  }

  // This does need to be fast, since it's used when building a template
  private static void pctEncode(String s, StringBuilder buff) {
    byte[] bytes = s.getBytes(StandardCharsets.UTF_8);
    //@ loop_invariant 0 <= \count && \count <= bytes.length;
    //@ loop_assigns buff.objectState;
    //@ decreases bytes.length - \count;
    for (byte b : bytes) {
      pctEncode(b, buff);
    }
  }

  // RFC 3629 §4 & RFC 6570 §3.1: emit uppercase percent-encoded UTF-8 octet (%HH)
  //@ private normal_behavior
  //@   requires buff != null;
  //@   requires buff.length() <= Integer.MAX_VALUE - 3;
  //@   assignable buff.objectState;
  //@   ensures buff.length() == \old(buff.length()) + 3;
  //@   ensures (\forall int j; 0 <= j && j < \old(buff.length());
  //@     buff.charAt(j) == \old(buff.charAt(j)));
  //@   ensures buff.charAt(\old(buff.length())) == '%';
  //@   ensures buff.charAt(\old(buff.length())+1) == rfcUpperHexDigit((b & 0xFF)/16);
  //@   ensures buff.charAt(\old(buff.length())+2) == rfcUpperHexDigit((b & 0xFF)%16);
  private static void pctEncode(byte b, StringBuilder buff) {
    int high = (b >>> 4) & 0x0F;
    int low = b & 0x0F;
    char hChar = (char) (high < 10 ? '0' + high : 'A' + (high - 10));
    char lChar = (char) (low < 10 ? '0' + low : 'A' + (low - 10));
    //@ assert 0 <= high && high <= 15 && isRfc6570UpperHex(hChar);
    //@ assert 0 <= low && low <= 15 && isRfc6570UpperHex(lChar);
    buff.append('%');
    buff.append(hChar);
    buff.append(lChar);
  }
}
