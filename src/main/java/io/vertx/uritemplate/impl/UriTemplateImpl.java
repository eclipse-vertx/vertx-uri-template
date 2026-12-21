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

  interface CharSet {
    CharSet UNRESERVED = Parser::isUnreserved;
    CharSet LITERALS = ch -> Parser.isUnreserved(ch) || Parser.isReserved(ch);
    boolean contains(char ch);
  }

  public abstract static class Term {

  }

  public abstract static class SOperator {

    private final CharSet allowedSet;
    private final String prefix;
    private final String delimiter;
    final char[] chars;

    SOperator(CharSet allowedSet, String prefix, String delimiter, char... chars) {
      this.allowedSet = allowedSet;
      this.prefix = prefix;
      this.delimiter = delimiter;
      this.chars = chars;
    }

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

    @Override
    String join(boolean entry, String name, String value) {
      if (!entry) {
        return value;
      }
      return value.isEmpty() ? name : name + "=" + value;
    }
  }

  /**
   * Operator implementation always issuing as {@code key=value}, e.g form style query expansion
   */
  private static class Cat2 extends SOperator {

    public Cat2(CharSet allowedSet, String prefix, String delimiter, char... chars) {
      super(allowedSet, prefix, delimiter, chars);
    }

    @Override
    String join(boolean entry, String name, String value) {
      return name + "=" + value;
    }
  }

  private static class SimpleStringExpansion extends Cat1 {
    public SimpleStringExpansion() {
      super(CharSet.UNRESERVED, "", ",");
    }
  }

  private static class ReservedExpansion extends Cat1 {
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

  private static class FragmentExpansion extends Cat1 {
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

  private static class LabelExpansionWithDotPrefix extends Cat1 {
    public LabelExpansionWithDotPrefix() {
      super(CharSet.UNRESERVED, ".", ".", '.');
    }
  }

  private static class PathSegmentExpansion extends Cat1 {
    public PathSegmentExpansion() {
      super(CharSet.UNRESERVED, "/", "/", '/');
    }
  }

  private static class PathStyleParameterExpansion extends Cat2 {
    public PathStyleParameterExpansion() {
      super(CharSet.UNRESERVED, ";", ";", ';');
    }

    @Override
    String join(boolean entry, String name, String value) {
      if (value.isEmpty()) {
        return name;
      }
      return super.join(entry, name, value);
    }
  }

  private static class FormStyleQueryExpansion extends Cat2 {
    public FormStyleQueryExpansion() {
      super(CharSet.UNRESERVED, "?", "&", '?');
    }
  }

  private static class FormStyleQueryContinuation extends Cat2 {
    public FormStyleQueryContinuation() {
      super(CharSet.UNRESERVED, "&", "&", '&');
    }
  }

  private static class Future extends SOperator {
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

    public UriTemplateImpl parseURITemplate(String s) {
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

    private static boolean isALPHA(char ch) {
      return ('A' <= ch && ch <= 'Z')
        || ('a'<= ch && ch <= 'z');
    }

    private int digit;

    public int parseDIGIT(String s, int pos) {
      char c;
      if (pos < s.length() && isDIGIT(c = s.charAt(pos))) {
        digit = c - '0';
        pos++;
      }
      return pos;
    }

    private static boolean isDIGIT(char ch) {
      return ('0' <= ch && ch <= '9');
    }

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

    private static boolean isUnreserved(char ch) {
      return isALPHA(ch) || isDIGIT(ch) || ch == '-' || ch == '.' || ch == '_' || ch == '~';
    }

    private static boolean isReserved(char ch) {
      return isGenDelims(ch) || isSubDelims(ch);
    }

    private static boolean isGenDelims(char ch) {
      return ch == ':' || ch == '/' || ch == '?' || ch == '#' || ch == '[' || ch == ']' || ch == '@';
    }

    private static boolean isSubDelims(char ch) {
      return ch == '!' || ch == '$' || ch == '&' || ch == '\'' || ch == '(' || ch == ')' || ch == '*' || ch == '+' || ch == ',' || ch == ';' || ch == '=';
    }

    private static boolean isIprivate(int cp) {
      return (0xE000 <= cp && cp <= 0xF8FF)
        || (0xF0000 <= cp && cp <= 0xFFFFD)
        || (0x100000 <= cp && cp <= 0x10FFFD);
    }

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

    public int parseLiterals(String s, int pos) {
      literals = new StringBuilder();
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

    private static boolean isOperator(char ch) {
      return isOpLevel2(ch) || isOpLevel3(ch) || isOpReserve(ch);
    }

    private static boolean isOpLevel2(char ch) {
      return ch == '+' || ch == '#';
    }

    private static boolean isOpLevel3(char ch) {
      return ch == '.' || ch == '/' || ch == ';' || ch == '?' || ch == '&';
    }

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

    private boolean exploded;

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

    public int parsePrefixModifier(String s, int pos) {
      if (pos < s.length() && s.charAt(pos) == ':') {
        int idx = parseMaxLength(s, pos + 1);
        if (idx > pos + 1) {
          pos = idx;
        }
      }
      return pos;
    }

    private int maxLength;

    public int parseMaxLength(String s, int pos) {
      if (pos < s.length()) {
        char ch = s.charAt(pos);
        if ('1' <= ch && ch <= '9') {
          pos++;
          maxLength = ch - '0';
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

  private static String truncateCodePoints(String s, int maxCodePoints) {
    int count = 0;
    int i = 0;
    int len = s.length();
    Parser parser = null;
    while (i < len && count < maxCodePoints) {
      char ch = s.charAt(i);
      if (ch == '%') {
        // Count one encoded code point while preserving the original spelling for expansion.
        if (parser == null) {
          parser = new Parser();
        }
        int next = parser.parsePctEncoded(s, i);
        i = next > i ? next : i + 1;
      } else if (Character.isHighSurrogate(ch)) {
        if (i + 1 >= len || !Character.isLowSurrogate(s.charAt(i + 1))) {
          throw new IllegalArgumentException("Unpaired UTF-16 surrogate");
        }
        i += 2;
      } else if (Character.isLowSurrogate(ch)) {
        throw new IllegalArgumentException("Unpaired UTF-16 surrogate");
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

  private static void encodeString(String s, CharSet allowedSet, boolean allowPctEncoded, StringBuilder buff) {
    int i = 0;
    int len = s.length();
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

    private final CharsetEncoder encoder = StandardCharsets.UTF_8.newEncoder();
    private final ByteBuffer byteBuffer = ByteBuffer.allocate(6);
    private final CharBuffer charBuffer = CharBuffer.allocate(2);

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
      for (int i = 0; i < limit; i++) {
        byte b = byteBuffer.get(i);
        pctEncode(b, buff);
      }
    }
  }

  // This does need to be fast, since it's used when building a template
  private static void pctEncode(String s, StringBuilder buff) {
    byte[] bytes = s.getBytes(StandardCharsets.UTF_8);
    for (byte b : bytes) {
      pctEncode(b, buff);
    }
  }

  private static void pctEncode(byte b, StringBuilder buff) {
    int high = (b >>> 4) & 0x0F;
    int low = b & 0x0F;
    buff.append('%');
    buff.append((char) (high < 10 ? '0' + high : 'A' + (high - 10)));
    buff.append((char) (low < 10 ? '0' + low : 'A' + (low - 10)));
  }
}
