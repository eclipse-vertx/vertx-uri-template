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
import java.nio.charset.CharsetEncoder;
import java.nio.charset.CoderResult;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.NoSuchElementException;

import static io.vertx.uritemplate.impl.UriTemplateImpl.Parser.isHEXDIG;

public class UriTemplateImpl implements UriTemplate {

  /*@ // ===== Normative RFC 3629 §4, RFC 6570, & Erratum 6937 model predicates =====

      // RFC 3629 §4: UTF-16 surrogate ranges (forbidden as standalone UTF-8 scalar values)
      //@ model public static pure boolean isRfc3629HighSurrogate(char ch) { return 0xD800 <= ch && ch <= 0xDBFF; }
      //@ model public static pure boolean isRfc3629LowSurrogate(char ch)  { return 0xDC00 <= ch && ch <= 0xDFFF; }
      //@ model public static pure boolean isRfc3629Surrogate(char ch)    { return 0xD800 <= ch && ch <= 0xDFFF; }
      //@ model public static pure boolean isRfc3629ValidPair(char hi, char lo) {
      //@   return isRfc3629HighSurrogate(hi) && isRfc3629LowSurrogate(lo);
      //@ }

      // RFC 6570 §2.1 & Verified Erratum ID 6937: ASCII literal characters (%x26-3B includes single quote 0x27)
      //@ model public static pure boolean isRfc6570AsciiLiteral(char ch) {
      //@   return ch == 0x21
      //@     || (0x23 <= ch && ch <= 0x24)
      //@     || (0x26 <= ch && ch <= 0x3B)
      //@     || ch == 0x3D
      //@     || (0x3F <= ch && ch <= 0x5B)
      //@     || ch == 0x5D
      //@     || ch == 0x5F
      //@     || (0x61 <= ch && ch <= 0x7A)
      //@     || ch == 0x7E;
      //@ }

      // RFC 6570 §2.1 / RFC 3987 §2.2: iprivate (3 ranges)
      //@ model public static pure boolean isRfc6570Iprivate(int cp) {
      //@   return (0xE000 <= cp && cp <= 0xF8FF)
      //@     || (0xF0000 <= cp && cp <= 0xFFFFD)
      //@     || (0x100000 <= cp && cp <= 0x10FFFD);
      //@ }

      // RFC 6570 §2.1 / RFC 3987 §2.2: ucschar (all 17 ranges)
      //@ model public static pure boolean isRfc6570Ucschar(int cp) {
      //@   return (0xA0 <= cp && cp <= 0xD7FF)
      //@     || (0xF900 <= cp && cp <= 0xFDCF)
      //@     || (0xFDF0 <= cp && cp <= 0xFFEF)
      //@     || (0x10000 <= cp && cp <= 0x1FFFD)
      //@     || (0x20000 <= cp && cp <= 0x2FFFD)
      //@     || (0x30000 <= cp && cp <= 0x3FFFD)
      //@     || (0x40000 <= cp && cp <= 0x4FFFD)
      //@     || (0x50000 <= cp && cp <= 0x5FFFD)
      //@     || (0x60000 <= cp && cp <= 0x6FFFD)
      //@     || (0x70000 <= cp && cp <= 0x7FFFD)
      //@     || (0x80000 <= cp && cp <= 0x8FFFD)
      //@     || (0x90000 <= cp && cp <= 0x9FFFD)
      //@     || (0xA0000 <= cp && cp <= 0xAFFFD)
      //@     || (0xB0000 <= cp && cp <= 0xBFFFD)
      //@     || (0xC0000 <= cp && cp <= 0xCFFFD)
      //@     || (0xD0000 <= cp && cp <= 0xDFFFD)
      //@     || (0xE1000 <= cp && cp <= 0xEFFFD);
      //@ }

      // RFC 6570 §1.5: pct-encoded = "%" HEXDIG HEXDIG
      //@ model public static pure boolean isRfc6570HexDig(char ch) {
      //@   return ('0' <= ch && ch <= '9') || ('A' <= ch && ch <= 'F') || ('a' <= ch && ch <= 'f');
      //@ }
      //@ model public static pure boolean isRfc6570UpperHex(char ch) {
      //@   return ('0' <= ch && ch <= '9') || ('A' <= ch && ch <= 'F');
      //@ }
      //@ model public static pure boolean isRfc6570PctAt(String s, int i) {
      //@   return s != null && 0 <= i && i < s.length() - 2
      //@     && s.charAt(i) == '%' && isRfc6570HexDig(s.charAt(i + 1)) && isRfc6570HexDig(s.charAt(i + 2));
      //@ }

      // RFC 6570 §2.2: operators
      //@ model public static pure boolean isRfc6570OpLevel2(char ch)  { return ch == '+' || ch == '#'; }
      //@ model public static pure boolean isRfc6570OpLevel3(char ch)  { return ch == '.' || ch == '/' || ch == ';' || ch == '?' || ch == '&'; }
      //@ model public static pure boolean isRfc6570OpReserve(char ch) { return ch == '=' || ch == ',' || ch == '!' || ch == '@' || ch == '|'; }
      //@ model public static pure boolean isRfc6570Operator(char ch)  { return isRfc6570OpLevel2(ch) || isRfc6570OpLevel3(ch) || isRfc6570OpReserve(ch); }

      // RFC 6570 §1.5 / RFC 3986 §2.2–§2.3: unreserved and reserved
      //@ model public static pure boolean isRfc6570Alpha(char ch)      { return ('A' <= ch && ch <= 'Z') || ('a' <= ch && ch <= 'z'); }
      //@ model public static pure boolean isRfc6570Digit(char ch)      { return '0' <= ch && ch <= '9'; }
      //@ model public static pure boolean isRfc6570Unreserved(char ch) { return isRfc6570Alpha(ch) || isRfc6570Digit(ch) || ch == '-' || ch == '.' || ch == '_' || ch == '~'; }
      //@ model public static pure boolean isRfc6570GenDelims(char ch)  { return ch == ':' || ch == '/' || ch == '?' || ch == '#' || ch == '[' || ch == ']' || ch == '@'; }
      //@ model public static pure boolean isRfc6570SubDelims(char ch)  { return ch == '!' || ch == '$' || ch == '&' || ch == '\'' || ch == '(' || ch == ')' || ch == '*' || ch == '+' || ch == ',' || ch == ';' || ch == '='; }
      //@ model public static pure boolean isRfc6570Reserved(char ch)   { return isRfc6570GenDelims(ch) || isRfc6570SubDelims(ch); }
  @*/

  interface CharSet {
    CharSet UNRESERVED = Parser::isUnreserved;
    CharSet LITERALS = ch -> Parser.isUnreserved(ch) || Parser.isReserved(ch);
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
    //@   requires !(this instanceof PathStyleParameterExpansion) && name != null && value != null;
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

    private UriTemplateImpl template;
    private List<Term> parsedTerms;
    private List<Varspec> expressionVarspecs;

    // RFC 6570 §2 & Vert.x UriTemplate.of: reject null and invalid templates with IllegalArgumentException
    //@ public behavior
    //@   requires s != null;
    //@   assignable this.*;
    //@   ensures \result != null;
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
    //@   requires s != null && 0 <= pos && pos <= s.length();
    //@   assignable this.*;
    //@   ensures \result == pos || (\result >= pos + 3 && \result <= s.length() && s.charAt(pos) == '{' && s.charAt(\result - 1) == '}');
    //@   ensures (pos < s.length() && s.charAt(pos) != '{') ==> \result == pos;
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
    //@   ensures !(pos < s.length() && isRfc6570Digit(s.charAt(pos))) ==> \result == pos;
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
    //@   ensures \result <==> ('0' <= ch && ch <= '9');
    //@ pure
    private static boolean isDIGIT(char ch) {
      return ('0' <= ch && ch <= '9');
    }

    // RFC 6570 §1.5: HEXDIG = DIGIT / "A".."F" / "a".."f"
    //@ normal_behavior
    //@   ensures \result <==> (('0' <= ch && ch <= '9') || ('A' <= ch && ch <= 'F') || ('a' <= ch && ch <= 'f'));
    //@ pure
    static boolean isHEXDIG(char ch) {
      return isDIGIT(ch) || ('A' <= ch && ch <= 'F') || ('a' <= ch && ch <= 'f');
    }

    private char pctEncoded;
    private char pctEncodedSurrogate;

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
      while (count < 4 && pos + 2 < s.length() && s.charAt(pos) == '%' && isHEXDIG(s.charAt(pos + 1)) && isHEXDIG(s.charAt(pos + 2))) {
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

    public StringBuilder literals;

    // RFC 6570 §2.1, Verified Erratum ID 6937 (%x27), & RFC 3629 §4 (reject unpaired UTF-16 surrogates)
    //@ public behavior
    //@   requires s != null && 0 <= pos && pos <= s.length();
    //@   assignable this.literals;
    //@   ensures pos <= \result && \result <= s.length() && this.literals != null;
    //@   signals_only IllegalArgumentException;
    public int parseLiterals(String s, int pos) {
      literals = new StringBuilder();
      //@ loop_invariant \old(pos) <= pos && pos <= s.length();
      //@ loop_invariant literals != null;
      //@ decreases s.length() - pos;
      while (pos < s.length()) {
        char ch = s.charAt(pos);
        if (ch == 0x21
          || (0x23 <= ch && ch <= 0x24)
          || (0x26 <= ch && ch <= 0x3B)
          || ch == 0x3D
          || (0x3F <= ch && ch <= 0x5B)
          || ch == 0x5D
          || ch == 0x5F
          || (0x61 <= ch && ch <= 0x7A)
          || ch == 0x7E) {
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

    public Varspec varspec;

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

    private StringBuilder sb;

    public int parseVarname(String s, int pos) {
      sb = new StringBuilder();
      int idx = parseVarchar(s, pos);
      //@ loop_invariant \old(pos) <= pos && pos <= idx && idx <= s.length();
      //@ loop_invariant sb != null;
      //@ decreases s.length() - pos + (idx > pos ? 1 : 0);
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
    //@   ensures (pos < s.length() && s.charAt(pos) == '*' && \result == pos + 1) ==> this.exploded;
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
    //@   ensures \result > pos ==> (s.charAt(pos) == ':' && 1 <= this.maxLength && this.maxLength <= 9999 && \result <= pos + 5);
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
    //@   ensures \result > pos ==> ('1' <= s.charAt(pos) && s.charAt(pos) <= '9' && 1 <= this.maxLength && this.maxLength <= 9999 && \result <= pos + 4);
    //@   ensures \result == pos ==> this.maxLength == \old(this.maxLength);
    public int parseMaxLength(String s, int pos) {
      if (pos < s.length()) {
        char ch = s.charAt(pos);
        if ('1' <= ch && ch <= '9') {
          pos++;
          maxLength = ch - '0';
          //@ loop_invariant 0 <= i && i <= 3;
          //@ loop_invariant \old(pos) + 1 <= pos && pos <= \old(pos) + 1 + i && pos <= s.length();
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
  //@   ensures \result <==> (i < len - 2
  //@     && s.charAt(i) == '%'
  //@     && (('0' <= s.charAt(i + 1) && s.charAt(i + 1) <= '9') || ('A' <= s.charAt(i + 1) && s.charAt(i + 1) <= 'F') || ('a' <= s.charAt(i + 1) && s.charAt(i + 1) <= 'f'))
  //@     && (('0' <= s.charAt(i + 2) && s.charAt(i + 2) <= '9') || ('A' <= s.charAt(i + 2) && s.charAt(i + 2) <= 'F') || ('a' <= s.charAt(i + 2) && s.charAt(i + 2) <= 'f')));
  //@ pure
  private static boolean isPctAt(String s, int i, int len) {
    return i < len - 2
      && s.charAt(i) == '%'
      && Parser.isHEXDIG(s.charAt(i + 1))
      && Parser.isHEXDIG(s.charAt(i + 2));
  }

  //@ private normal_behavior
  //@   requires ('0' <= ch && ch <= '9') || ('A' <= ch && ch <= 'F') || ('a' <= ch && ch <= 'f');
  //@   assignable \nothing;
  //@   ensures 0 <= \result && \result <= 15;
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
  //@   ensures \result ==> i < len - 2 && s.charAt(i) == '%' && s.charAt(i + 1) != '%' && s.charAt(i + 2) != '%' && s.charAt(i + 2) < 0x80;
  //@ pure
  private static boolean isPctContAt(String s, int i, int len) {
    if (!isPctAt(s, i, len)) {
      return false;
    }
    int b = hexDigitValue(s.charAt(i + 1)) * 16 + hexDigitValue(s.charAt(i + 2));
    return 0x80 <= b && b <= 0xBF;
  }

  // RFC 6570 §2.4.1 & RFC 3629 §4: truncate by Unicode code points; never split surrogate pairs
  // or percent-encoded triplets (%HH); reject unpaired surrogates
  //@ private behavior
  //@   requires s != null && maxCodePoints >= 1;
  //@   assignable \nothing;
  //@   ensures \result != null && \result.length() <= s.length();
  //@   ensures \result.length() > 0 ==> !(0xD800 <= \result.charAt(\result.length() - 1) && \result.charAt(\result.length() - 1) <= 0xDBFF);
  //@   ensures \result.length() < s.length() && \result.length() >= 1 && \result.length() < s.length() - 1
  //@     ==> !(s.charAt(\result.length() - 1) == '%'
  //@           && (('0' <= s.charAt(\result.length()) && s.charAt(\result.length()) <= '9') || ('A' <= s.charAt(\result.length()) && s.charAt(\result.length()) <= 'F') || ('a' <= s.charAt(\result.length()) && s.charAt(\result.length()) <= 'f'))
  //@           && (('0' <= s.charAt(\result.length() + 1) && s.charAt(\result.length() + 1) <= '9') || ('A' <= s.charAt(\result.length() + 1) && s.charAt(\result.length() + 1) <= 'F') || ('a' <= s.charAt(\result.length() + 1) && s.charAt(\result.length() + 1) <= 'f')));
  //@   ensures \result.length() < s.length() && \result.length() >= 2
  //@     ==> !(s.charAt(\result.length() - 2) == '%'
  //@           && (('0' <= s.charAt(\result.length() - 1) && s.charAt(\result.length() - 1) <= '9') || ('A' <= s.charAt(\result.length() - 1) && s.charAt(\result.length() - 1) <= 'F') || ('a' <= s.charAt(\result.length() - 1) && s.charAt(\result.length() - 1) <= 'f'))
  //@           && (('0' <= s.charAt(\result.length()) && s.charAt(\result.length()) <= '9') || ('A' <= s.charAt(\result.length()) && s.charAt(\result.length()) <= 'F') || ('a' <= s.charAt(\result.length()) && s.charAt(\result.length()) <= 'f')));
  //@   signals_only IllegalArgumentException;
  private static String truncateCodePoints(String s, int maxCodePoints) {
    int count = 0;
    int i = 0;
    int len = s.length();
    //@ loop_invariant 0 <= i && i <= len;
    //@ loop_invariant 0 <= count && count <= maxCodePoints;
    //@ loop_invariant i == 0 || !(0xD800 <= s.charAt(i - 1) && s.charAt(i - 1) <= 0xDBFF);
    //@ loop_invariant (i >= 1 && i < len - 1)
    //@   ==> !(s.charAt(i - 1) == '%'
    //@         && (('0' <= s.charAt(i) && s.charAt(i) <= '9') || ('A' <= s.charAt(i) && s.charAt(i) <= 'F') || ('a' <= s.charAt(i) && s.charAt(i) <= 'f'))
    //@         && (('0' <= s.charAt(i + 1) && s.charAt(i + 1) <= '9') || ('A' <= s.charAt(i + 1) && s.charAt(i + 1) <= 'F') || ('a' <= s.charAt(i + 1) && s.charAt(i + 1) <= 'f')));
    //@ loop_invariant (i >= 2 && i < len)
    //@   ==> !(s.charAt(i - 2) == '%'
    //@         && (('0' <= s.charAt(i - 1) && s.charAt(i - 1) <= '9') || ('A' <= s.charAt(i - 1) && s.charAt(i - 1) <= 'F') || ('a' <= s.charAt(i - 1) && s.charAt(i - 1) <= 'f'))
    //@         && (('0' <= s.charAt(i) && s.charAt(i) <= '9') || ('A' <= s.charAt(i) && s.charAt(i) <= 'F') || ('a' <= s.charAt(i) && s.charAt(i) <= 'f')));
    //@ loop_assigns i, count;
    //@ decreases len - i;
    while (i < len && count < maxCodePoints) {
      char ch = s.charAt(i);
      if (ch >= '\uD800' && ch <= '\uDBFF') {
        if (i >= len - 1 || !(s.charAt(i + 1) >= '\uDC00' && s.charAt(i + 1) <= '\uDFFF')) {
          throw new IllegalArgumentException("Unpaired UTF-16 surrogate");
        }
        i += 2;
      } else if (ch >= '\uDC00' && ch <= '\uDFFF') {
        throw new IllegalArgumentException("Unpaired UTF-16 surrogate");
      } else if (isPctAt(s, i, len)) {
        int b0 = hexDigitValue(s.charAt(i + 1)) * 16 + hexDigitValue(s.charAt(i + 2));
        if (0xC2 <= b0 && b0 <= 0xDF && isPctContAt(s, i + 3, len)) {
          i += 6;
        } else if (0xE0 <= b0 && b0 <= 0xEF
          && isPctContAt(s, i + 3, len)
          && isPctContAt(s, i + 6, len)) {
          i += 9;
        } else if (0xF0 <= b0 && b0 <= 0xF4
          && isPctContAt(s, i + 3, len)
          && isPctContAt(s, i + 6, len)
          && isPctContAt(s, i + 9, len)) {
          i += 12;
        } else {
          i += 3;
        }
      } else {
        i++;
      }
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
  //@   assignable buff.objectState;
  //@   signals_only IllegalArgumentException;
  private static void encodeString(String s, CharSet allowedSet, boolean allowPctEncoded, StringBuilder buff) {
    int i = 0;
    int len = s.length();
    //@ loop_invariant 0 <= i && i <= len;
    //@ decreases len - i;
    while (i < len) {
      char ch = s.charAt(i++);
      if (Character.isSurrogate(ch)) {
        if (!Character.isHighSurrogate(ch) || i >= len || !Character.isLowSurrogate(s.charAt(i))) {
          throw new IllegalArgumentException("Unpaired UTF-16 surrogate");
        }
        PCT_ENCODER.get().encodeChars(ch, s.charAt(i++), buff);
      } else if (allowPctEncoded && ch == '%' && i < len - 1 && isHEXDIG(s.charAt(i)) && isHEXDIG(s.charAt(i + 1))) {
        buff.append(s, i - 1, i + 2);
        i += 2;
      } else {
        encodeChar(ch, allowedSet, buff);
      }
    }
  }

  private static void encodeChar(char ch, CharSet allowedSet, StringBuilder buff) {
    if (allowedSet.contains(ch)) {
      buff.append(ch);
    } else {
      PCT_ENCODER.get().encodeChar(ch, buff);
    }
  }

  private static final ThreadLocal<PctEncoder> PCT_ENCODER = ThreadLocal.withInitial(PctEncoder::new);

  private static class PctEncoder {

    //@ spec_public
    private final CharsetEncoder encoder = StandardCharsets.UTF_8.newEncoder();
    //@ spec_public
    private final ByteBuffer byteBuffer = ByteBuffer.allocate(6);
    //@ spec_public
    private final CharBuffer charBuffer = CharBuffer.allocate(2);

    // RFC 3629 §4: lone UTF-16 surrogate MUST be rejected with IllegalArgumentException
    //@ exceptional_behavior
    //@   requires buff != null && isRfc3629Surrogate(ch);
    //@   assignable \nothing;
    //@   signals_only IllegalArgumentException;
    //@ also normal_behavior
    //@   requires buff != null && !isRfc3629Surrogate(ch);
    //@   assignable buff.objectState, encoder.objectState, byteBuffer.*, charBuffer.*;
    void encodeChar(char ch, StringBuilder buff) {
      if (Character.isSurrogate(ch)) {
        throw new IllegalArgumentException("Unpaired UTF-16 surrogate");
      }
      try {
        charBuffer.put(ch);
        charBuffer.flip();
        encode(buff);
      } finally {
        encoder.reset();
        byteBuffer.clear();
        charBuffer.clear();
      }
    }

    // RFC 3629 §4: only valid (high, low) surrogate pairs may be encoded together
    //@ exceptional_behavior
    //@   requires buff != null && !isRfc3629ValidPair(ch1, ch2);
    //@   assignable \nothing;
    //@   signals_only IllegalArgumentException;
    //@ also normal_behavior
    //@   requires buff != null && isRfc3629ValidPair(ch1, ch2);
    //@   assignable buff.objectState, encoder.objectState, byteBuffer.*, charBuffer.*;
    void encodeChars(char ch1, char ch2, StringBuilder buff) {
      if (!Character.isHighSurrogate(ch1) || !Character.isLowSurrogate(ch2)) {
        throw new IllegalArgumentException("Unpaired UTF-16 surrogate");
      }
      try {
        charBuffer.put(ch1);
        charBuffer.put(ch2);
        charBuffer.flip();
        encode(buff);
      } finally {
        encoder.reset();
        byteBuffer.clear();
        charBuffer.clear();
      }
    }

    private void encode(StringBuilder buff) {
      CoderResult res = encoder.encode(charBuffer, byteBuffer, true);
      if (!res.isUnderflow()) {
        throw new IllegalArgumentException("UTF-8 encoding failed");
      }
      byteBuffer.flip();
      int limit = byteBuffer.limit();
      //@ loop_invariant 0 <= i && i <= limit && limit == byteBuffer.limit();
      //@ loop_assigns i, buff.objectState;
      //@ decreases limit - i;
      for (int i = 0; i < limit; i++) {
        byte b = byteBuffer.get(i);
        pctEncode(b, buff);
      }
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
  //@   assignable buff.objectState;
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
